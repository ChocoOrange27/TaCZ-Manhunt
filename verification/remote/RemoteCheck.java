package dev.verification;

import com.mojang.blaze3d.platform.InputConstants;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.item.IGun;
import dev.manhunt.Setting;
import dev.manhunt.View;
import dev.manhunt.Wire;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.function.BooleanSupplier;

/** Client-only fixture for two separate game processes on a disposable loopback server. */
@Mod(value = "manhunt_check", dist = Dist.CLIENT)
public final class RemoteCheck {
    private record Step(String name, int delay, BooleanSupplier done) {}

    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private final Path sync = Path.of(System.getProperty("manhunt.sync", ""));
    private Minecraft mc;
    private View view;
    private String role, peer, address;
    private boolean runner, finished;
    private int ticks, wait, beforeClay, beforeBread, cp, rounds, x, z, joinedAt;
    private float originalMax;

    public RemoteCheck() {
        if ("Remote".equals(System.getProperty("manhunt.check")) && sync.isAbsolute() && Files.isDirectory(sync)) {
            NeoForge.EVENT_BUS.addListener(this::tick);
        }
    }

    private void tick(ClientTickEvent.Post event) {
        if (finished) return;
        ticks++;
        try {
            if (mc == null) {
                mc = Minecraft.getInstance();
                String user = mc.getUser().getName();
                runner = user.equals("CheckRunner");
                check(runner || user.equals("CheckHunter"), "Unexpected test identity");
                role = runner ? "runner" : "hunter";
                peer = runner ? "hunter" : "runner";
                var production = Wire.receiver;
                Wire.receiver = next -> { view = next; production.accept(next); };
                log("Remote test " + user);
                lobby();
                shop();
                reconnect();
                battle();
            }
            if (mc.screen instanceof DisconnectedScreen disconnected) {
                throw new AssertionError("Disconnected: " + disconnected.getNarrationMessage().getString());
            }
            if (seen("failed")) throw new AssertionError("Other client failed");
            Step step = steps.getFirst();
            if (++wait < step.delay()) return;
            check(wait < 2000, "Timeout");
            if (!step.done().getAsBoolean()) return;
            log("OK " + step.name());
            steps.removeFirst();
            wait = 0;
            if (steps.isEmpty()) finish(true, "PASS - dedicated loopback " + role);
        } catch (Throwable error) {
            error.printStackTrace();
            String problem = "FAIL " + (steps.isEmpty() ? "init" : steps.getFirst().name()) + ": " + error;
            log(problem);
            if (view != null) log("state " + view.phase() + " / " + view.role() + " CP " + view.cp()
                    + " members " + view.members() + " message " + view.message());
            if (mc.screen != null) log("screen " + mc.screen.getClass().getSimpleName()
                    + " " + mc.screen.getNarrationMessage().getString());
            if (mc.player != null) log("health " + mc.player.getHealth() + "/" + mc.player.getMaxHealth()
                    + " position " + mc.player.position() + " item " + mc.player.getMainHandItem());
            finish(false, problem);
        }
    }

    private void lobby() {
        connected();
        open();
        until("Lobby snapshot over TCP", () -> view != null && view.phase().equals("lobby"));
        after(3, "Permissions and initial inventory", () -> {
            check(view.admin() == runner, "Wrong OP permissions");
            beforeClay = clay();
            originalMax = mc.player.getMaxHealth();
        });
        barrier("joined");
        if (runner) after(3, "Give each client three pre-game markers", () -> command("give @a clay_ball 3"));
        until("Original items received", () -> clay() == beforeClay + 3);
        click(role);
        until("Role " + role, () -> view.role().equals(role));
        until("Both clients visible", () -> view.members().size() == 2);
        if (Boolean.getBoolean("manhunt.lobbyCheck")) {
            barrier("lobby");
            if (!runner) {
                leave();
                until("Host saw departure", () -> seen("removed"));
                rejoin();
                open();
                until("Clean lobby role", () -> view != null && view.role().equals("none"));
                click(role);
                until("Hunter rejoined", () -> view.role().equals(role));
            } else {
                until("Hunter removed without host input", () -> view.members().size() == 1 &&
                        view.members().getFirst().name().equals("CheckRunner"));
                after(1, "Confirm departure", () -> mark("removed"));
            }
            until("Lobby restored", () -> view.members().size() == 2);
        }
        barrier("configured-lobby");
        if (!runner) {
            after(3, "Non-OP requests a rule change", () -> changeDuration(720));
            until("Server rejected non-OP rule update", () -> view.saveStatus().equals("error")
                    && view.duration() == 600);
        }
        barrier("denied");
        if (runner) after(3, "OP updates duration", () -> changeDuration(660));
        until("Both clients see the new duration", () -> view.duration() == 660
                && Setting.DURATION.get(view.settings()) == 660 && (!runner || view.saveStatus().equals("saved")));
        barrier("settings");
        click("ready");
        until("Both ready on this client", () -> view.ready() && view.members().size() == 2
                && view.members().stream().allMatch(m -> m.ready() && m.online()));
        shot("01-lobby");
        if (!runner) {
            after(5, "Non-OP requests start", () -> Wire.send("start"));
            until("Server denied unauthorized start", () -> view.phase().equals("lobby")
                    && (view.message().equals("Admin only") || view.message().equals("仅管理员可操作")));
        }
        barrier("checked");
        if (runner) click("start");
        until("Both deployed at 80 CP", () -> view.phase().equals("headstart")
                && mc.player.getMaxHealth() == 100 && clay() == 0 && view.cp() == 80
                && mc.player.isSpectator() != runner);
    }

    private void changeDuration(int seconds) {
        var values = new ArrayList<>(view.settings());
        values.set(Setting.DURATION.ordinal(), seconds);
        Wire.saveSettings(view.revision(), values);
    }

    private void shop() {
        until("Hunter released, 100 HP, full rifle", () -> view.phase().equals("live")
                && !mc.player.isSpectator() && mc.player.getHealth() == 100 && loaded() == 30);
        if (!runner) until("Runner signal received", () -> view.target().equals("CheckRunner") && view.age() > 0);
        shot("02-live");
        open();
        click("gear");
        click("shop.group.survival");
        after(6, "Buy bread via panel", () -> {
            beforeBread = bread();
            cp = view.cp();
            press(mc.getLanguageManager().getSelected().startsWith("zh") ? "面包  x" : "Bread  x");
        });
        until("Four bread delivered and eight CP debited", () -> bread() == beforeBread + 4 && view.cp() == cp - 8);
        shot("03-trade");
        after(4, "Close shop", () -> mc.screen.onClose());
        barrier("traded");
    }

    private void reconnect() {
        if (runner) {
            until("Hunter offline in the live roster", () -> hunter(false));
            after(1, "Confirm offline", () -> mark("offline"));
            until("Hunter back in the same match", () -> hunter(true));
        } else {
            leave();
            until("Runner acknowledged disconnection", () -> seen("offline"));
            rejoin();
            open();
            until("Hunter role, HP, inventory, CP and full rifle survived reconnection", () ->
                    view != null && view.phase().equals("live") && view.role().equals("hunter")
                    && !view.eliminated() && !mc.player.isSpectator() && mc.player.getMaxHealth() == 100
                    && bread() == beforeBread + 4 && loaded() == 30 && view.cp() == cp - 8);
            shot("04-rejoined");
            after(3, "Back in game", () -> mc.screen.onClose());
            until("Vanilla login protection elapsed", () -> view.elapsed() >= joinedAt + 4);
        }
        barrier("returned");
    }

    private void battle() {
        // On a fresh test world make a short range in clear air, above the loaded spawn area.
        if (runner) {
            after(4, "Temporary glass range", () -> {
                x = mc.player.getBlockX();
                z = mc.player.getBlockZ();
                command(range() + "glass replace air");
            });
            after(7, "Place runner", () -> command("tp CheckRunner " + x + " 304 " + z + " 0 0"));
            after(7, "Place hunter", () -> command("tp CheckHunter " + x + " 304 " + (z + 3) + " 180 10"));
        }
        until("Firing positions synchronized", () -> mc.player.getBlockY() == 304 && mc.player.onGround()
                && mc.level.players().stream().anyMatch(p -> p != mc.player && Math.abs(p.distanceTo(mc.player) - 3) < 0.1));
        barrier("in-position");
        if (runner) {
            after(1, "Server-side rifle before shot", () -> command("data get entity CheckHunter SelectedItem"));
            until("Remote gun impact", () -> {
                if (wait % 60 == 0) command("data get entity CheckHunter SelectedItem");
                check(wait < 315, "No impact from remote rifle");
                return mc.player.getHealth() < 100 && mc.player.getHealth() > 50;
            });
            after(1, "Log impact", () -> log("Runner health after shot " + mc.player.getHealth()));
            after(1, "Server-side rifle after shot", () -> command("data get entity CheckHunter SelectedItem"));
        } else {
            after(24, "Aim", () -> IClientPlayerGunOperator.fromLocalPlayer(mc.player).aim(true));
            after(22, "Fire a TaCZ round", () -> {
                rounds = loaded();
                fire();
            });
            until("One round consumed", () -> {
                if (wait % 20 == 0) log("After " + wait + " ticks, loaded=" + loaded());
                check(wait < 90, "First shot after reconnect was not accepted");
                if (loaded() != rounds - 1) return false;
                log("Rifle ammunition " + rounds + " -> " + loaded());
                return true;
            });
            after(4, "Release aim", () -> IClientPlayerGunOperator.fromLocalPlayer(mc.player).aim(false));
        }
        shot("05-impact");
        barrier("hit");
        if (runner) after(8, "Knock out hunter using player-attributed command damage",
                () -> command("damage CheckHunter 500 minecraft:player_attack by CheckRunner"));
        until("Hunter knockout registered", () -> view.members().stream().anyMatch(m -> m.role().equals("hunter")
                && m.deaths() == 1) && (runner ? view.kills() == 1 : view.respawn() > 0 && mc.player.isSpectator()));
        if (!runner) {
            until("Hunter respawned with protection", () -> view.respawn() == 0 && view.protection() > 0
                    && !mc.player.isSpectator() && mc.player.getHealth() == 100);
            until("Protection expired", () -> view.protection() == 0);
        }
        barrier("respawned");
        if (runner) after(6, "Hunter credited with command damage",
                () -> command("damage CheckRunner 500 minecraft:player_attack by CheckHunter"));
        until("Hunter victory and synchronized scoreboard", () -> view.phase().equals("end")
                && view.winner().equals("hunter") && view.kills() == 1 && view.deaths() == 1);
        until("Original inventory and HP restored", () -> mc.player.getMaxHealth() == originalMax
                && !mc.player.isSpectator() && clay() == beforeClay + 3 && loaded() < 0);
        open();
        shot("06-results");
        barrier("settled");
        if (runner) {
            after(6, "Remove temporary glass", () -> command(range() + "air replace glass"));
            after(5, "Remove marker items", () -> command("clear @a clay_ball 3"));
        }
        until("Original marker count", () -> clay() == beforeClay);
        barrier("done");
    }

    private void fire() {
        mc.player.setYRot(180);
        mc.player.setXRot(10);
        var item = mc.player.getMainHandItem();
        var gun = (IGun) item.getItem();
        var operator = IClientPlayerGunOperator.fromLocalPlayer(mc.player);
        log("Shooting " + gun.getGunId(item) + " loaded=" + loaded() + " position=" + mc.player.position()
                + " aim=" + operator.isAim() + " cooldown=" + operator.getClientShootCoolDown());
        var result = operator.shoot();
        check(result == ShootResult.SUCCESS, "TaCZ shoot: " + result);
    }

    private String range() {
        return "fill " + (x - 2) + " 303 " + (z - 2) + " " + (x + 2) + " 303 " + (z + 6) + " ";
    }
    private boolean hunter(boolean online) {
        return view.members().stream().anyMatch(m -> m.name().equals("CheckHunter") && m.online() == online);
    }
    private int clay() { return mc.player.getInventory().countItem(Items.CLAY_BALL); }
    private int bread() { return mc.player.getInventory().countItem(Items.BREAD); }
    private int loaded() {
        var stack = mc.player.getMainHandItem();
        if (!(stack.getItem() instanceof IGun gun)) return -1;
        return gun.getCurrentAmmoCount(stack) + (gun.hasBulletInBarrel(stack) ? 1 : 0);
    }

    private void connected() {
        until("Joined dedicated server", () -> mc.getConnection() != null && mc.level != null && mc.player != null
                && mc.screen == null && mc.getOverlay() == null);
        after(4, "Loopback only", () -> {
            var remote = (InetSocketAddress) mc.getConnection().getConnection().getRemoteAddress();
            check(!mc.isLocalServer() && remote.getAddress().isLoopbackAddress(), "Expected TCP loopback");
            address = "127.0.0.1:" + remote.getPort();
            joinedAt = view == null ? 0 : view.elapsed();
        });
    }
    private void leave() {
        after(4, "Hunter disconnects", () -> {
            mc.level.disconnect();
            mc.disconnect();
            mc.setScreen(new TitleScreen());
            view = null;
        });
    }
    private void rejoin() {
        after(15, "Reconnect on the same socket address", () -> {
            var data = new ServerData("Local test", address, ServerData.Type.OTHER);
            ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address), data, false, null);
        });
        connected();
    }
    private void open() {
        until("B panel visible", () -> {
            if (mc.screen == null && mc.getOverlay() == null && wait % 10 == 0) {
                KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_B));
            }
            return mc.screen != null && mc.screen.getClass().getSimpleName().equals("FieldScreen");
        });
    }
    private void click(String key) { after(7, "Click " + key, () -> press(I18n.get("taczmanhunt.ui." + key))); }
    private void press(String prefix) {
        mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.active && b.getMessage().getString().startsWith(prefix)).findFirst()
                .orElseThrow(() -> new AssertionError("No active button " + prefix)).onPress();
    }
    private void command(String command) {
        check(runner && view.admin(), "Unexpected operator");
        mc.getConnection().sendCommand(command);
    }
    private void barrier(String name) {
        after(1, "Ready for " + name, () -> mark(name));
        until("Both clients reached " + name, () -> seen(name));
    }
    private void mark(String name) {
        try { Files.createFile(sync.resolve(role + "-" + name)); }
        catch (IOException e) { throw new UncheckedIOException(e); }
    }
    private boolean seen(String name) { return Files.exists(sync.resolve(peer + "-" + name)); }
    private void until(String name, BooleanSupplier condition) { steps.add(new Step(name, 1, condition)); }
    private void after(int delay, String name, Runnable action) {
        steps.add(new Step(name, delay, () -> { action.run(); return true; }));
    }
    private void shot(String name) {
        after(6, "Capture " + name, () -> {
            try (var shot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                shot.writeToFile(Path.of(name + ".png"));
            } catch (IOException e) { throw new UncheckedIOException(e); }
        });
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private void log(String line) {
        try {
            Files.writeString(Path.of("steps.txt"), ticks + " " + line + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    private void finish(boolean pass, String message) {
        finished = true;
        try {
            if (!pass) mark("failed");
            Files.writeString(Path.of(pass ? "PASS.txt" : "FAIL.txt"), message + "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            if (mc.level != null) mc.level.disconnect();
            mc.disconnect();
            mc.stop();
        }
    }
}
