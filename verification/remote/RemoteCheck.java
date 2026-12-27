package dev.verification;

import com.mojang.blaze3d.platform.InputConstants;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.item.IGun;
import dev.manhunt.Arsenal;
import dev.manhunt.ArmsMarket;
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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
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
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Client-only checks on a disposable loopback server. No access to its process or world state. */
@Mod(value = "manhunt_check", dist = Dist.CLIENT)
public final class RemoteCheck {
    private record Step(String name, int delay, BooleanSupplier done) {}

    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private final Path sync = Path.of(System.getProperty("manhunt.sync", ""));
    private final boolean bots = "Bots".equals(System.getProperty("manhunt.check"));
    private Minecraft mc;
    private View view;
    private String role, peer, address;
    private boolean runner, finished;
    private int ticks, wait, beforeClay, beforeBread, cp, rounds, x, z, joinedAt;
    private float originalMax;

    public RemoteCheck() {
        if ((bots || "Remote".equals(System.getProperty("manhunt.check"))) && sync.isAbsolute() && Files.isDirectory(sync)) {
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
                if (bots) {
                    botLobby();
                    botHunter();
                    botRunner();
                } else {
                    lobby();
                    shop();
                    reconnect();
                    battle();
                    if (Boolean.getBoolean("manhunt.lobbyCheck") &&
                            Arrays.stream(Setting.values()).anyMatch(s -> s.key.equals("botsEnabled"))) mixedLobby();
                }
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
            if (steps.isEmpty()) finish(true, "PASS - dedicated loopback " + (bots ? "bots" : role));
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
            if (bots && mc.level != null && bot() != null) log("Bot position " + bot().position()
                    + " health " + bot().getHealth() + " ammo " + loaded(bot()));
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
        if (hasIntel() && Boolean.getBoolean("manhunt.lobbyCheck")) {
            barrier("first-fix");
            if (runner) {
                after(2, "Install a temporary glass signal test lane", () -> {
                    x = mc.player.getBlockX();
                    z = mc.player.getBlockZ();
                    command(range() + "glass replace air");
                });
                after(5, "Face hunter south", () -> command("tp CheckHunter " + x + " 304 " + z + " 0 0"));
                after(5, "Move tracked runner 48 blocks east", () ->
                        command("tp CheckRunner " + (x + 48) + " 304 " + z + " 90 0"));
            }
            until("Arrived on the signal lane", () -> mc.player.getBlockY() == 304 && mc.player.onGround());
            if (!runner) {
                until("Delayed signal renewed at shifted grid center with a fresh timer", () -> {
                    int n = Setting.GRID.get(view.settings());
                    return view.target().equals("CheckRunner") && view.age() >= Setting.DELAY.get(view.settings())
                            && view.nextPing() > 0 && view.x() == Math.floorDiv(mc.player.getBlockX() + 48, n) * n + n / 2
                            && view.z() == Math.floorDiv(mc.player.getBlockZ(), n) * n + n / 2;
                });
                shot("02-side");
                after(2, "Turn toward the last published fix", () -> mc.player.setYRot((float) Math.toDegrees(
                        Math.atan2(mc.player.getX() - view.x(), view.z() - mc.player.getZ()))));
                shot("02-ahead");
            }
            barrier("verified-turn");
        }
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
                if (!hasIntel() || !Boolean.getBoolean("manhunt.lobbyCheck")) {
                    x = mc.player.getBlockX();
                    z = mc.player.getBlockZ();
                }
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

    // Resolve added rules only for versions with bot support. Remote also compiles against protocol 5.
    private static final class BotRules {
        static final Setting BOTS = Setting.valueOf("BOTS");
        static final Setting HUNTERS = Setting.valueOf("BOT_HUNTERS");
        static final Setting RUNNERS = Setting.valueOf("BOT_RUNNERS");
        static final Setting MINING = Setting.valueOf("BOT_MINING");
        static final Setting SKILL = Setting.valueOf("BOT_SKILL");
    }

    private List<Integer> regularRules;

    private boolean trackedTeammate(String team) {
        var partner = view.members().stream().filter(m -> m.role().equals(team) && m.name().startsWith("[BOT] "))
                .findFirst().orElse(null);
        if (partner == null) return false;
        for (var entity : mc.level.entitiesForRendering()) {
            if (entity instanceof LivingEntity living && living.isAlive()
                    && BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals("taczmanhunt:bot")
                    && living.getCustomName() != null && living.getCustomName().getString().equals(partner.name()))
                return true;
        }
        return false;
    }

    /** Run only after the original dual-client scenario and all its inventory checks have passed. */
    private void mixedLobby() {
        if (runner) after(6, "OP enables one teammate per side", () -> {
            regularRules = List.copyOf(view.settings());
            var values = new ArrayList<>(regularRules);
            values.set(BotRules.BOTS.ordinal(), 1);
            values.set(BotRules.HUNTERS.ordinal(), 1);
            values.set(BotRules.RUNNERS.ordinal(), 1);
            values.set(BotRules.MINING.ordinal(), 0);
            values.set(Setting.DAMAGE.ordinal(), 10);
            Wire.saveSettings(view.revision(), values);
        });
        until("Two humans and two ready bots on this client", () -> view.members().size() == 4 && !view.ready()
                && List.of("runner", "hunter").stream().allMatch(team -> view.members().stream()
                .anyMatch(m -> m.online() && m.ready() && m.role().equals(team) && m.name().startsWith("[BOT] ")))
                && view.members().stream().filter(m -> m.online() && m.name().startsWith("Check")).count() == 2);
        barrier("mixed-roster");
        click("ready");
        until("Four participants ready", () -> view.members().size() == 4
                && view.members().stream().allMatch(View.Member::ready));
        shot("07-mixed-lobby");
        barrier("mixed-ready");
        if (runner) click("start");
        until("Both clients see only the runner bot during the head start", () -> view.phase().equals("headstart")
                && mc.player.isSpectator() != runner && trackedTeammate("runner") && !trackedTeammate("hunter"));
        until("Both bot teammates physically present in the live match", () -> view.phase().equals("live")
                && !mc.player.isSpectator() && trackedTeammate("runner") && trackedTeammate("hunter"));
        open();
        click("team");
        shot("08-mixed-team");
        barrier("mixed-live");
        if (runner) after(5, "OP stops mixed round", () -> Wire.send("stop"));
        until("Draw, real player restore and both bot entities removed", () -> view.phase().equals("end")
                && view.winner().equals("draw") && bot() == null && !mc.player.isSpectator()
                && mc.player.getMaxHealth() == originalMax && clay() == beforeClay && loaded() < 0);
        barrier("mixed-settled");
        if (runner) after(5, "OP restores pre-bot rules", () -> Wire.saveSettings(view.revision(), regularRules));
        until("Only two human seats after disabling bots", () -> view.members().size() == 2
                && view.members().stream().allMatch(m -> m.name().startsWith("Check"))
                && BotRules.BOTS.get(view.settings()) == 0 && (!runner || view.settings().equals(regularRules)));
        barrier("mixed-finished");
        if (hasIntel()) counterLobby();
    }

    private boolean hasIntel() {
        return Arrays.stream(Setting.values()).anyMatch(s -> s.key.equals("counterHunt"));
    }

    // Keep the earlier test modes compilable with pre-intel client packages.
    private int intel(String key) {
        try { return (int) View.class.getMethod(key).invoke(view); }
        catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private void counterLobby() {
        // The preceding restore was also a settings write. Respect the 10-server-tick debounce.
        if (runner) after(24, "OP flips pursuit, only runners get both tracking channels", () -> {
            var values = new ArrayList<>(regularRules);
            values.set(Setting.valueOf("COUNTER").ordinal(), 1);
            values.set(Setting.HUNTER_LIVES.ordinal(), 1);
            values.set(Setting.valueOf("REVERSE_TRACK").ordinal(), 3);
            values.set(Setting.valueOf("ALERT").ordinal(), 2);
            values.set(Setting.valueOf("ALERT_RADIUS").ordinal(), 100);
            values.set(Setting.SIGNALS.ordinal(), 0);
            values.set(Setting.COMPASS.ordinal(), 0);
            Wire.saveSettings(view.revision(), values);
        });
        until("Counter-hunt rules synchronized", () -> {
            check(!runner || !"error".equals(view.saveStatus()), "Counter-hunt rejected: " + view.message());
            return Setting.valueOf("COUNTER").get(view.settings()) == 1
                    && Setting.valueOf("ALERT").get(view.settings()) == 2
                    && Setting.valueOf("ALERT_RADIUS").get(view.settings()) == 100;
        });
        open();
        barrier("counter-lobby");
        click("ready");
        until("Both ready for counter-hunt", () -> view.members().size() == 2
                && view.members().stream().allMatch(View.Member::ready));
        barrier("counter-ready");
        if (runner) click("start");
        until("Only hunter released, no coordinates or proximity leak", () -> view.phase().equals("headstart")
                && mc.player.isSpectator() == runner && view.target().isEmpty() && intel("alertTier") == 0);
        until("Both released for reverse tracking", () -> view.phase().equals("live") && !mc.player.isSpectator());
        if (runner) {
            after(3, "Place temporary glass above spawn", () -> command(range(103) + "glass replace air"));
            after(6, "Position runner", () -> command("tp CheckRunner " + x + " 304 " + z + " 0 0"));
            after(6, "Position hunter twenty blocks east", () ->
                    command("tp CheckHunter " + (x + 20) + " 304 " + z + " 90 0"));
        }
        barrier("counter-position");
        if (runner) {
            until("Next delayed X/Z matches east grid, east proximity alert and compass", () -> {
                int width = Setting.GRID.get(view.settings());
                int expected = Math.floorDiv(mc.player.getBlockX() + 20, width) * width + width / 2;
                return view.target().equals("CheckHunter") && view.age() >= Setting.DELAY.get(view.settings())
                        && view.x() == expected && view.z() == Math.floorDiv(mc.player.getBlockZ(), width) * width + width / 2
                        && intel("alertTier") > 0 && intel("alertBearing") == 2 && mc.player.getOffhandItem().is(Items.COMPASS);
            });
        }
        barrier("counter-ping");
        if (!runner) after(2, "No tracking data or compass for hunter", () -> check(view.target().isEmpty()
                && view.x() == 0 && view.z() == 0 && intel("alertTier") == 0
                && !mc.player.getOffhandItem().is(Items.COMPASS), "Reverse tracking leaked"));
        shot("09-counter");
        if (!runner) after(1, "Record lane origin from the 20 m mark", () -> {
            x = mc.player.getBlockX() - 20;
            z = mc.player.getBlockZ();
        });
        barrier("counter-shot");
        alertBoundary(101, "alert-baseline", null);
        alertBoundary(100, "alert-in", "10-alert-in");
        alertBoundary(101, "alert-out", "11-alert-out");
        if (runner) after(4, "Player-attributed knockout of last hunter", () ->
                command("damage CheckHunter 500 minecraft:player_attack by @s"));
        until("Runner victory and inventory restoration", () -> view.phase().equals("end")
                && view.winner().equals("runner") && mc.player.getMaxHealth() == originalMax
                && !mc.player.isSpectator() && !mc.player.getOffhandItem().is(Items.COMPASS));
        barrier("counter-end");
        if (runner) {
            after(3, "Remove counter-hunt lane", () -> command(range(103) + "air replace glass"));
            after(6, "OP restores previous settings", () -> Wire.saveSettings(view.revision(), regularRules));
        }
        until("Counter-hunt disabled again", () -> Setting.valueOf("COUNTER").get(view.settings()) == 0);
        barrier("counter-finished");
        if (ArmsMarket.ATTACHMENTS.size() > 6) bedLobby();
    }

    private BlockPos bedOrigin, bedFoot;

    private String bedPlatform() {
        return "fill " + xyz(bedFoot.offset(-3, -1, -3)) + " " + xyz(bedFoot.offset(3, -1, 4)) + " ";
    }

    /** Exercise the vanilla binding path through a client interaction, then invalidate the bed mid-countdown. */
    private void bedLobby() {
        if (runner) after(24, "OP gives the runner four lives in a timed round", () -> {
            var values = new ArrayList<>(regularRules);
            values.set(Setting.RUNNER_LIVES.ordinal(), 4);
            values.set(Setting.RUNNER_RESPAWN.ordinal(), 15);
            values.set(Setting.RUNNER_SHIELD.ordinal(), 0);
            Wire.saveSettings(view.revision(), values);
        });
        until("Bed round rules synchronized", () -> view.duration() > 0
                && Setting.valueOf("COUNTER").get(view.settings()) == 0
                && Setting.RUNNER_LIVES.get(view.settings()) == 4
                && Setting.RUNNER_RESPAWN.get(view.settings()) == 15);
        open();
        barrier("bed-lobby");
        click("ready");
        until("Two humans ready", () -> view.members().size() == 2 && view.members().stream().allMatch(View.Member::ready));
        barrier("bed-ready");
        if (runner) click("start");
        until("Bed round underway", () -> view.phase().equals("live") && view.role().equals(role)
                && !mc.player.isSpectator() && mc.player.onGround() && mc.player.getHealth() == 100);
        barrier("bed-live");
        if (runner) {
            after(3, "Build a raised bed platform away from spawn", () -> {
                bedOrigin = mc.player.blockPosition();
                bedFoot = new BlockPos(bedOrigin.getX() + 24, 304, bedOrigin.getZ());
                command(bedPlatform() + "stone replace air");
            });
            after(4, "Place bed foot", () -> command("setblock " + xyz(bedFoot) + " red_bed[facing=south,part=foot]"));
            after(4, "Place bed head", () -> command("setblock " + xyz(bedFoot.south()) + " red_bed[facing=south,part=head]"));
            after(4, "Night for sleeping", () -> command("time set midnight"));
            after(4, "Stand next to bed", () -> command("tp @s " + xyz(bedFoot.north()) + " 0 45"));
            until("Both halves present and within reach", () -> mc.player.blockPosition().equals(bedFoot.north())
                    && mc.player.onGround() && mc.level.getBlockState(bedFoot).is(Blocks.RED_BED)
                    && mc.level.getBlockState(bedFoot.south()).is(Blocks.RED_BED));
            after(3, "Use bed with a tool in hand", () -> {
                var inventory = mc.player.getInventory();
                int slot = inventory.findSlotMatchingItem(Items.STONE_PICKAXE.getDefaultInstance());
                check(slot >= 0 && slot < 9, "No pickaxe on hotbar");
                inventory.selected = slot;
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(bedFoot).add(0, .0625, 0), Direction.UP, bedFoot, false));
            });
            until("Runner actually sleeping in this bed", () -> mc.player.isSleeping()
                    && mc.player.getSleepingPos().filter(bedFoot.south()::equals).isPresent());
            after(4, "Leave bed", () -> mc.getConnection().send(new ServerboundPlayerCommandPacket(
                    mc.player, ServerboundPlayerCommandPacket.Action.STOP_SLEEPING)));
            until("Awake", () -> !mc.player.isSleeping() && mc.screen == null);
            after(3, "Restore daylight", () -> command("time set day"));
            after(3, "Return to round origin before knockout", () -> command("tp @s " + xyz(bedOrigin)));
            until("Runner away from bed", () -> mc.player.blockPosition().equals(bedOrigin) && mc.player.onGround());
        }
        runnerKnockout(1);
        if (runner) {
            leave();
            until("Hunter saw runner leave", () -> seen("bed-offline"));
            rejoin();
            until("Runner rejoined during the same respawn countdown", () -> view != null
                    && view.phase().equals("live") && view.role().equals("runner") && !view.eliminated()
                    && view.deaths() == 1 && view.respawn() > 0 && mc.player.isSpectator() && hunter(true));
            until("First respawn beside the bound bed after reconnect", () -> runnerBack(1)
                    && mc.player.getBlockY() == 304 && mc.player.blockPosition().closerThan(bedFoot, 4));
            after(45, "Bed position persists across later server updates", () ->
                    check(runnerBack(1) && mc.player.blockPosition().closerThan(bedFoot, 4), "Unexpected teleport"));
        } else {
            until("Hunter sees first knockout and runner offline", () -> view.phase().equals("live")
                    && view.kills() == 1 && view.members().stream().anyMatch(m -> m.name().equals("CheckRunner")
                    && !m.online() && m.deaths() == 1 && !m.eliminated()));
            after(1, "Acknowledge runner disconnect", () -> mark("bed-offline"));
            until("Hunter sees runner online again", () -> view.members().stream()
                    .anyMatch(m -> m.name().equals("CheckRunner") && m.online() && !m.eliminated()));
        }
        barrier("bed-returned");
        runnerKnockout(2);
        if (runner) {
            after(3, "Block all exits while leaving the bed intact", () -> command(bedRoof() + "stone replace air"));
            until("Bed present under solid roof", () -> view.respawn() > 0
                    && mc.level.getBlockState(bedFoot).is(Blocks.RED_BED)
                    && mc.level.getBlockState(bedFoot.above()).is(Blocks.STONE));
            until("Obstructed bed falls back to the round origin", () -> runnerBack(2)
                    && mc.player.blockPosition().closerThan(bedOrigin, 5));
            after(3, "Clear the obstruction", () -> command(bedRoof() + "air replace stone"));
            until("Bed accessible again", () -> mc.level.getBlockState(bedFoot).is(Blocks.RED_BED)
                    && mc.level.isEmptyBlock(bedFoot.above()));
        }
        barrier("bed-obstructed");
        runnerKnockout(3);
        if (runner) {
            after(3, "Remove the bed during the third countdown", () ->
                    command("fill " + xyz(bedFoot) + " " + xyz(bedFoot.south()) + " air replace red_bed"));
            until("Both halves gone before respawn", () -> view.respawn() > 0 && mc.level.hasChunkAt(bedFoot)
                    && mc.level.isEmptyBlock(bedFoot) && mc.level.isEmptyBlock(bedFoot.south()));
            until("Missing bed falls back to the round origin", () -> runnerBack(3)
                    && mc.player.blockPosition().closerThan(bedOrigin, 5));
            after(3, "Remove temporary bed platform", () -> command(bedPlatform() + "air replace stone"));
        }
        barrier("bed-fallback");
        runnerKnockout(4);
        until("Fourth death ends the match and restores both players", () -> view.phase().equals("end")
                && view.winner().equals("hunter") && (runner ? view.deaths() : view.kills()) == 4
                && mc.player.getMaxHealth() == originalMax && !mc.player.isSpectator() && clay() == beforeClay);
        barrier("bed-settled");
        if (runner) after(6, "Restore settings after bed test", () -> Wire.saveSettings(view.revision(), regularRules));
        until("Original runner lives restored", () -> Setting.RUNNER_LIVES.get(view.settings()) == 1
                && (!runner || view.settings().equals(regularRules)));
        barrier("bed-finished");
    }

    private String bedRoof() {
        return "fill " + xyz(bedFoot.offset(-3, 1, -3)) + " " + xyz(bedFoot.offset(3, 2, 4)) + " ";
    }

    private void runnerKnockout(int number) {
        if (!runner) return;
        after(8, "Knock out runner " + number, () ->
                command("damage CheckRunner 500 minecraft:player_attack by CheckHunter"));
        if (number < 4) until("Runner waiting for respawn " + number, () -> view.phase().equals("live")
                && view.deaths() == number && view.respawn() > 0 && !view.eliminated() && mc.player.isSpectator());
    }

    private boolean runnerBack(int deaths) {
        return view.phase().equals("live") && view.deaths() == deaths && view.respawn() == 0
                && !view.eliminated() && !mc.player.isSpectator() && mc.player.onGround() && mc.player.getHealth() == 100;
    }

    private int positionedAt;

    private void alertBoundary(int meters, String stage, String screenshot) {
        if (runner) after(2, "Move hunter " + meters + " m east", () ->
                command("tp CheckHunter " + (x + meters) + " 304 " + z + " 90 0"));
        // Each client checks its own coordinates. At 100 m the other player may be outside render distance.
        until("Standing on the " + stage + " mark", () -> mc.player.onGround()
                && mc.player.distanceToSqr(x + (runner ? 0 : meters) + .5, 304, z + .5) < 1e-6);
        barrier(stage + "-position");
        after(1, "Discard pre-teleport snapshots", () -> positionedAt = view.elapsed());
        until("Fresh " + role + " proximity snapshot at " + meters + " m", () -> {
            if (view.elapsed() <= positionedAt) return false;
            boolean alerted = runner && meters == 100;
            int tier = intel("alertTier"), bearing = intel("alertBearing");
            log(stage + " " + mc.player.position() + " tier=" + tier + " bearing=" + bearing);
            check(tier == (alerted ? 1 : 0) && bearing == (alerted ? 2 : -1), "Unexpected proximity alert");
            return true;
        });
        if (screenshot != null) shot(screenshot);
        barrier(stage + "-checked");
    }

    // Bots mode has one real client. Observe the tracked entity, never the server's AI internals.
    private static final String BOT = "@e[type=taczmanhunt:bot,limit=1]";
    private Vec3 firstPosition;
    private BlockPos pen, wall;
    private int coveredAmmo;
    private int hunterId, previousAmmo;

    private LivingEntity bot() {
        for (var entity : mc.level.entitiesForRendering()) {
            if (entity instanceof LivingEntity living && !living.isRemoved()
                    && BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals("taczmanhunt:bot"))
                return living;
        }
        return null;
    }

    private boolean roster(String team) {
        return view.members().size() == 2 && view.members().stream().anyMatch(m ->
                m.role().equals(team) && m.name().startsWith("[BOT] ") && m.ready() && m.online());
    }

    private void botLobby() {
        connected();
        open();
        until("OP in a solo lobby with bots off by default", () -> view != null && view.admin()
                && view.phase().equals("lobby") && BotRules.BOTS.get(view.settings()) == 0 && view.members().isEmpty());
        after(1, "Save original player state", () -> {
            beforeClay = clay();
            originalMax = mc.player.getMaxHealth();
            command("give @s clay_ball 3");
        });
        until("Marker items delivered", () -> clay() == beforeClay + 3);
        after(240, "Wait for first-login and recipe notifications to expire", () -> {});
        click("runner");
        click("settings");
        click("settings.group.bots");
        click("rule." + BotRules.BOTS.key);
        click("rule." + BotRules.SKILL.key);
        shot("01-bot-settings");
        click("settings.save");
        until("Hunter bot auto-joined on hard", () -> roster("hunter") && view.saveStatus().equals("saved")
                && BotRules.BOTS.get(view.settings()) == 1 && BotRules.SKILL.get(view.settings()) == 2
                && BotRules.MINING.get(view.settings()) == 1);
        click("settings.back");
        after(16, "Configure timed simultaneous start and M4A1 on both teams", () -> botRules(true));
        until("Rules applied and ready bot retained", () -> view.duration() == 660 && roster("hunter")
                && !view.ready() && Setting.LEAD.get(view.settings()) == 0);
        click("ready");
        until("Solo player and bot are ready", () -> view.ready() && roster("hunter"));
        shot("02-bot-lobby");
        click("start");
    }

    private void botRules(boolean hunterBot) {
        var values = new ArrayList<>(view.settings());
        values.set(Setting.DURATION.ordinal(), 660);
        values.set(Setting.LEAD.ordinal(), hunterBot ? 0 : 20);
        values.set(Setting.GRID.ordinal(), 4);
        values.set(Setting.LOADOUT.ordinal(), hunterBot ? 3 : 1);
        values.set(BotRules.HUNTERS.ordinal(), hunterBot ? 1 : 0);
        values.set(BotRules.RUNNERS.ordinal(), hunterBot ? 0 : 1);
        if (hasIntel()) {
            values.set(Setting.valueOf("BOT_SHOP").ordinal(), 0);
            values.set(Setting.valueOf("ALERT").ordinal(), hunterBot ? 1 : 0);
        }
        // Leave enough time to inspect damage packets before the test client is knocked out.
        values.set(Setting.DAMAGE.ordinal(), 30);
        values.set(Setting.REGEN.ordinal(), 0);
        Wire.saveSettings(view.revision(), values);
    }

    private void botHunter() {
        until("Physical 100 HP rifle bot and player deployed", () -> view.phase().equals("live")
                && bot() != null && bot().getHealth() == 100 && loaded(bot()) > 0 && loaded() == 30
                && Arsenal.heldGun(bot().getMainHandItem()).equals("m4a1") && clay() == 0
                && mc.player.getMaxHealth() == 100 && !mc.player.isSpectator());
        after(1, "Record bot starting position", () -> {
            hunterId = bot().getId();
            firstPosition = bot().position();
            log("Hunter position " + firstPosition);
            wall = bot().blockPosition().north(6);
            check(mc.level.getBlockState(wall.below()).is(Blocks.GRASS_BLOCK), "Unexpected floor");
            command("fill " + xyz(wall.west(2)) + " " + xyz(wall.east(2).above(2)) + " stone replace air");
        });
        until("Solid wall blocks line of sight", () -> mc.level.getBlockState(wall).is(Blocks.STONE)
                && !bot().hasLineOfSight(mc.player));
        after(3, "Record magazine while covered", () -> coveredAmmo = loaded(bot()));
        after(12, "No shots fired through opaque cover", () -> {
            check(!bot().hasLineOfSight(mc.player) && loaded(bot()) == coveredAmmo, "Shot through cover");
        });
        until("Hunter navigated past the three-high wall", () -> {
            check(wait < 360, "Bot did not route around cover");
            return bot() != null && bot().getZ() < wall.getZ() - 0.35
                    && bot().hasLineOfSight(mc.player) && mc.level.getBlockState(wall).is(Blocks.STONE);
        });
        until("Hunter closed more than 1.5 blocks without a teleport", () -> {
            check(wait < 200, "Hunter did not pursue");
            if (bot() == null || bot().distanceTo(mc.player) + 1.5 >= firstPosition.distanceTo(mc.player.position()))
                return false;
            log("Hunter pursued to " + bot().position());
            return true;
        });
        if (hasIntel()) until("Tier-only alert has no bearing or reverse coordinates", () ->
                intel("alertTier") > 0 && intel("alertBearing") == -1 && view.target().isEmpty());
        shot("03-bot-pursuit");
        after(1, "Remove test wall", () -> command("fill " + xyz(wall.west(2))
                + " " + xyz(wall.east(2).above(2)) + " air replace stone"));
        after(1, "Stop lateral movement for a reproducible shot", () -> command("effect give " + BOT + " slowness 15 10 true"));
        after(4, "Position the target at three blocks", () -> command("tp " + BOT + " ~ ~ ~3 180 0"));
        until("Synchronized firing positions", () -> bot() != null && Math.abs(bot().distanceTo(mc.player) - 3) < 0.15);
        after(5, "Aim at the hunter", () -> {
            mc.player.setYRot(0);
            mc.player.setXRot(10);
            IClientPlayerGunOperator.fromLocalPlayer(mc.player).aim(true);
        });
        after(22, "Fire one real TaCZ round", () -> {
            rounds = loaded();
            fire();
        });
        until("One round consumed and bot took gun damage", () -> {
            check(wait < 100, "No bot impact");
            if (loaded() != rounds - 1 || bot() == null || bot().getHealth() >= 100) return false;
            log("Player ammunition " + rounds + " -> " + loaded() + ", hunter HP " + bot().getHealth());
            return true;
        });
        after(2, "Release aim", () -> IClientPlayerGunOperator.fromLocalPlayer(mc.player).aim(false));
        until("Hunter fired and damaged the player before any command damage", () -> {
            check(wait < 200, "No incoming bot shot");
            if (mc.player.getHealth() >= 100 || mc.player.getHealth() <= 0 || bot() == null) return false;
            log("Player HP " + mc.player.getHealth() + ", hunter ammunition " + loaded(bot()));
            return true;
        });
        shot("04-bot-impact");
        after(1, "Knock out hunter with credited damage", () ->
                command("damage " + BOT + " 500 minecraft:player_attack by @s"));
        until("Bot knockout recorded on scoreboard", () -> view.kills() == 1 && view.members().stream()
                .anyMatch(m -> m.role().equals("hunter") && m.deaths() == 1));
        until("New hunter body at full HP after respawn delay", () -> bot() != null
                && bot().getId() != hunterId && bot().getHealth() == 100 && loaded(bot()) > 0);
        after(1, "Record the remaining magazine after respawn", () -> previousAmmo = loaded(bot()));
        until("Observed an actual bot magazine refill", () -> {
            if (bot() == null) throw new AssertionError("Bot disappeared before reload");
            int ammo = loaded(bot());
            boolean refilled = previousAmmo >= 0 && ammo > previousAmmo;
            if (refilled) log("Bot ammunition " + previousAmmo + " -> " + ammo);
            previousAmmo = ammo;
            return refilled;
        });
        until("Hunter bot won with one elimination", () -> view.phase().equals("end")
                && view.winner().equals("hunter") && view.deaths() == 1 && view.members().stream()
                .anyMatch(m -> m.role().equals("hunter") && m.kills() == 1));
        restored();
        open();
        shot("05-bot-victory");
    }

    private void restored() {
        until("Restored inventory, attributes and no tracked bot entity", () -> bot() == null
                && mc.player.getMaxHealth() == originalMax && !mc.player.isSpectator() && clay() == beforeClay + 3);
    }

    private static String xyz(BlockPos pos) { return pos.getX() + " " + pos.getY() + " " + pos.getZ(); }
    private String enclosure(int radius) {
        return "fill " + xyz(pen.offset(-radius, 0, -radius)) + " " + xyz(pen.offset(radius, radius, radius)) + " ";
    }

    private void botRunner() {
        click("hunter");
        until("Player switched teams", () -> view.role().equals("hunter"));
        after(6, "Swap bot team and start both sides with pistols", () -> botRules(false));
        until("One runner bot ready", () -> roster("runner") && !view.ready() && Setting.LEAD.get(view.settings()) == 20);
        click("ready");
        until("Human hunter ready", () -> view.ready());
        click("start");
        until("Runner released while human hunter waits", () -> view.phase().equals("headstart")
                && mc.player.isSpectator() && clay() == 0 && bot() != null
                && Arsenal.heldGun(bot().getMainHandItem()).equals("glock_17"));
        // The three-by-three interior limits wandering without obstructing sight to the ore.
        after(5, "Temporary glass enclosure on superflat ground", () -> {
            mc.player.setYRot(0);
            mc.player.setXRot(8);
            pen = mc.player.blockPosition().south(5);
            if (mc.level.getBlockState(pen.below()).isAir()) pen = pen.below();
            check(mc.level.getBlockState(pen.below()).is(Blocks.GRASS_BLOCK), "Expected superflat grass");
            command(enclosure(2) + "glass replace air");
        });
        after(2, "Clear interior", () -> command(enclosure(1) + "air replace glass"));
        after(2, "Protect blocks from mobs", () -> command("gamerule mobGriefing false"));
        after(2, "Place one exposed ore block", () -> command("setblock " + xyz(pen.east()) + " coal_ore"));
        until("Coal ore placement received", () -> mc.level.getBlockState(pen.east()).is(Blocks.COAL_ORE));
        after(2, "Position bot next to ore", () -> command("tp " + BOT + " " + xyz(pen) + " -90 25"));
        until("Runner inside enclosure", () -> bot() != null && bot().blockPosition().closerThan(pen, 2));
        after(100, "Coal preserved while mobGriefing is off", () -> {
            check(mc.level.getBlockState(pen.east()).is(Blocks.COAL_ORE), "Protected coal was removed");
            command("gamerule mobGriefing true");
        });
        until("Visible stone pickaxe while mining", () -> bot() != null && bot().getOffhandItem().is(Items.STONE_PICKAXE));
        shot("06-bot-mining");
        until("Server removed coal ore during autonomous mining", () -> {
            check(view.phase().equals("headstart"), "No mining before hunter release");
            return mc.level.getBlockState(pen.east()).isAir();
        });
        shot("07-bot-mined");
        after(2, "Remove temporary enclosure", () -> command(enclosure(2) + "air replace glass"));
        until("Glass removed", () -> mc.level.getBlockState(pen.north(2)).isAir());
        until("Live runner signal received and hunter deployed with Glock", () -> view.phase().equals("live")
                && !mc.player.isSpectator() && view.target().startsWith("[BOT] ") && view.age() > 0
                && Arsenal.heldGun(mc.player.getMainHandItem()).equals("glock_17"));
        shot("08-bot-tracking");
        after(2, "Knock out runner with player attribution", () ->
                command("damage " + BOT + " 500 minecraft:player_attack by @s"));
        until("Human hunter won by eliminating the only bot runner", () -> view.phase().equals("end")
                && view.winner().equals("hunter") && view.kills() == 1);
        restored();
        open();
        shot("09-bot-results");
        after(5, "Disable bots", () -> {
            var values = new ArrayList<>(view.settings());
            values.set(BotRules.BOTS.ordinal(), 0);
            Wire.saveSettings(view.revision(), values);
        });
        until("Bot seats removed after disabling", () -> BotRules.BOTS.get(view.settings()) == 0
                && view.members().size() == 1 && view.members().getFirst().name().equals("CheckRunner"));
        after(2, "Remove markers", () -> command("clear @s clay_ball 3"));
        until("Original marker count", () -> clay() == beforeClay);
    }

    private void fire() {
        mc.player.setYRot(bots ? 0 : 180);
        mc.player.setXRot(10);
        var item = mc.player.getMainHandItem();
        var gun = (IGun) item.getItem();
        var operator = IClientPlayerGunOperator.fromLocalPlayer(mc.player);
        log("Shooting " + gun.getGunId(item) + " loaded=" + loaded() + " position=" + mc.player.position()
                + " aim=" + operator.isAim() + " cooldown=" + operator.getClientShootCoolDown());
        var result = operator.shoot();
        check(result == ShootResult.SUCCESS, "TaCZ shoot: " + result);
    }

    private String range() { return range(50); }
    private String range(int east) {
        return "fill " + (x - 2) + " 303 " + (z - 2) + " " + (x + east) + " 303 " + (z + 6) + " ";
    }
    private boolean hunter(boolean online) {
        return view.members().stream().anyMatch(m -> m.name().equals("CheckHunter") && m.online() == online);
    }
    private int clay() { return mc.player.getInventory().countItem(Items.CLAY_BALL); }
    private int bread() { return mc.player.getInventory().countItem(Items.BREAD); }
    private int loaded() { return loaded(mc.player); }
    private int loaded(LivingEntity shooter) {
        var stack = shooter.getMainHandItem();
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
        after(4, role + " disconnects", () -> {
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
