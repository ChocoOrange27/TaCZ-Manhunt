package dev.verification;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

import com.mojang.blaze3d.platform.InputConstants;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IGun;
import dev.manhunt.Arsenal;
import dev.manhunt.HuntServer;
import dev.manhunt.View;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Runs on the integrated server thread. All real client interactions are queued on its render thread. */
final class Match implements LocalCheck.Scenario {
    private final MinecraftServer server;
    private final SimulatedHunter bot;
    private final ServerPlayer runner;
    private ServerPlayer hunter;
    private final Minecraft mc = Minecraft.getInstance();
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private CompletableFuture<Void> render;
    private int wait, cp, bread, bullets;
    private float hp;
    private boolean headshot;
    private float hit;
    private final SimulatedHunter visitor = new SimulatedHunter("CheckVisitor");
    private ServerPlayer observer;
    private int decoyX;
    private double walkingSpeed;
    private List<ItemStack> beforeFull;
    private record Step(int delay, String description, BooleanSupplier done) {}

    Match(MinecraftServer server, SimulatedHunter bot) {
        this.server = server;
        this.bot = bot;
        runner = server.getPlayerList().getPlayerByName("CheckRunner");
        hunter = server.getPlayerList().getPlayerByName("CheckHunter");
        NeoForge.EVENT_BUS.addListener(this::recordImpact);
        lobby();
        if ("Signals".equals(System.getProperty("manhunt.check"))) {
            signals();
        } else {
            trade();
            combat();
            finish();
        }
    }

    private void lobby() {
        after(1, "Non-OP joins hunter side", () -> {
            check(runner != null && hunter != null && server.getPlayerCount() == 2, "Both online");
            check(view(runner).admin() && !view(hunter).admin(), "Distinct operator permissions");
            runner.getInventory().setItem(25, new ItemStack(Items.POISONOUS_POTATO, 7));
            runner.getEnderChestInventory().setItem(3, new ItemStack(Items.COPPER_INGOT, 11));
            runner.giveExperienceLevels(5);
            command(hunter, "join hunter");
        });
        after(8, "Select support", () -> command(hunter, "kit support"));
        after(8, "Hunter ready", () -> command(hunter, "ready"));
        ui("B opens lobby", this::open);
        click("runner");
        click("kit.assault");
        click("ready");
        screenshot("01-lobby");
        after(4, "Prepared lobby", () -> {
            check(view(hunter).ready() && view(runner).ready(), "Both ready");
            check(view(runner).role().equals("runner") && view(hunter).role().equals("hunter"), "Roles");
            command(hunter, "start");
        });
        after(8, "Non-OP cannot start", () -> check(phase("lobby"), "Unauthorized start"));
        click("start");
        until("Head start", () -> phase("headstart"));
        after(4, "Starter kit and hunter lock", () -> {
            check(runner.getMaxHealth() == 100 && runner.getHealth() == 100, "Expected 100 HP");
            check(view(runner).cp() == 80 && view(hunter).cp() == 80, "Opening CP");
            verifyGun(runner, "m4a1");
            check(runner.getInventory().countItem(Items.POISONOUS_POTATO) == 0
                    && runner.getEnderChestInventory().isEmpty() && runner.experienceLevel == 0, "Lobby isolation");
            runner.getInventory().add(new ItemStack(Items.IRON_INGOT, 3));
            command(hunter, "buy bread");
        });
        ui("HUD deployed", () -> {
            check(mc.screen == null && mc.player.getMaxHealth() == 100, "Client did not enter match");
            capture("02-hud");
        });
    }

    private void trade() {
        after(1, "Hunter cannot buy before release", () -> {
            check(view(hunter).cp() == 80, "Locked hunter purchase");
            bread = runner.getInventory().countItem(Items.BREAD);
        });
        ui("B opens supplies", this::open);
        screenshot("03-ammo");
        click("gear");
        screenshot("04-gear");
        ui("Buy bread", () -> clickOffer("面包", "Bread"));
        after(6, "Delivery and cost", () -> {
            check(runner.getInventory().countItem(Items.BREAD) == bread + 4, "Bread delivery");
            check(view(runner).cp() == 72, "Bread price");
        });
        click("sell");
        screenshot("05-sell");
        ui("Sell iron", () -> clickOffer("铁锭", "Iron ingot"));
        after(6, "Stock and payout", () -> {
            check(runner.getInventory().countItem(Items.IRON_INGOT) == 0, "Iron removal");
            check(view(runner).cp() == 102, "Iron price");
            command(runner, "sell iron");
        });
        after(8, "Empty sale cannot pay twice", () -> {
            check(view(runner).cp() == 102, "Double payout");
            command(runner, "buy sight_t2");
        });
        after(8, "TaCZ attachment available", () -> check(view(runner).cp() == 70, "T2 sale"));
        ui("Close supplies", () -> mc.screen.onClose());
        after(6, "Only plain iron may be sold, within the 120 CP limit", () -> {
            ItemStack protectedIron = new ItemStack(Items.IRON_INGOT, 2);
            protectedIron.set(DataComponents.CUSTOM_NAME, Component.literal("Keep"));
            runner.getInventory().setItem(16, protectedIron);
            runner.getInventory().setItem(17, new ItemStack(Items.IRON_INGOT, 13));
            command(runner, "sell iron");
        });
        after(6, "Three original plus nine more sold, excess retained", () -> {
            check(view(runner).cp() == 160 && runner.getInventory().getItem(16).getCount() == 2
                    && runner.getInventory().getItem(17).getCount() == 4, "Wrong sale cap or sold renamed item");
            command(runner, "sell iron");
        });
        after(6, "No sale above the minute cap", () -> {
            check(view(runner).cp() == 160 && runner.getInventory().countItem(Items.IRON_INGOT) == 6, "Sale limit");
            command(runner, "buy mk14");
        });
        after(6, "Purchased TaCZ rifle", () -> {
            check(view(runner).cp() == 5 && runner.getInventory().items.stream()
                    .anyMatch(s -> Arsenal.heldGun(s).equals("mk14")), "MK14 delivery");
            command(runner, "buy bread");
        });
        after(6, "Insufficient CP cannot purchase", () -> check(view(runner).cp() == 5
                && runner.getInventory().countItem(Items.BREAD) == bread + 4, "Purchase despite insufficient CP"));
    }

    private void combat() {
        until("Hunter released", () -> phase("live") && view(hunter).protection() == 0);
        after(1, "Separate players after stationary start", () ->
                hunter.teleportTo(runner.serverLevel(), runner.getX() + 1, runner.getY(), runner.getZ() + 7, 180, 0));
        ui("HUD in active pursuit", () -> capture("05b-hud"));
        ui("Open field supplies during pursuit", this::open);
        screenshot("05c-shop");
        ui("Return to field", () -> mc.screen.onClose());
        after(5, "Set up full inventory with only one mergeable slot", () -> {
            var inventory = hunter.getInventory();
            beforeFull = inventory.items.stream().map(ItemStack::copy).toList();
            inventory.items.replaceAll(s -> s.isEmpty() ? new ItemStack(Items.DIRT, 64) : s);
            inventory.setItem(35, new ItemStack(Items.BREAD, 63));
            cp = view(hunter).cp();
            command(hunter, "buy bread");
        });
        after(6, "Insufficient space changes neither CP nor items", () -> {
            check(view(hunter).cp() == cp && hunter.getInventory().countItem(Items.BREAD) == 63,
                    "Partial delivery or charge");
            for (int i = 0; i < beforeFull.size(); i++) hunter.getInventory().setItem(i, beforeFull.get(i));
            command(hunter, "stop");
        });
        after(4, "Loaded weapon and real TaCZ draw", () -> {
            check(phase("live"), "Unauthorized stop");
            verifyGun(hunter, "ak47");
            hunter.teleportTo(runner.serverLevel(), runner.getX(), runner.getY(), runner.getZ() + 3, 180, 10);
            var operator = IGunOperator.fromLivingEntity(hunter);
            operator.draw(hunter::getMainHandItem);
            operator.aim(true);
        });
        after(40, "TaCZ AK-47 shot at 3 m", () -> {
            hp = runner.getHealth();
            bullets = rounds(hunter);
            shoot(10);
        });
        after(8, "Shot consumes a round and hurts without killing", () -> {
            float damage = hp - runner.getHealth();
            log("AK-47 hit: " + damage + " HP, loaded " + bullets + " -> " + rounds(hunter));
            check(rounds(hunter) == bullets - 1 && damage > 0 && damage < 50 && !headshot && hit == 9, "TaCZ damage");
        });
        after(8, "Aim at head", () -> {
            hunter.teleportTo(runner.serverLevel(), runner.getX(), runner.getY(), runner.getZ() + 3, 180, -2);
            hp = runner.getHealth();
            shoot(-2);
        });
        after(5, "Headshot multiplier", () -> {
            log("TaCZ headshot=" + headshot + " impact=" + hit + " HP, health change=" + (hp - runner.getHealth()));
            check(headshot && hit == 13.5f && rounds(hunter) == bullets - 2, "Expected 1.5x headshot");
            cp = view(hunter).cp();
            bot.leave(server);
        });
        after(20, "Same profile reconnects during grace", () -> hunter = bot.join(server));
        after(10, "No duplicated kit or lost role", () -> {
            check(view(hunter).role().equals("hunter") && view(hunter).cp() == cp, "Rejoin account");
            check(hunter.getInventory().items.stream().filter(s -> s.getItem() instanceof IGun).count() == 1,
                    "Duplicate weapons");
            check(rounds(hunter) == bullets - 2, "Free refill on reconnect");
            IGunOperator.fromLivingEntity(hunter).draw(hunter::getMainHandItem);
            command(hunter, "rescue");
        });
        after(8, "No emergency ammo while loaded", () -> {
            check(view(hunter).rescue() == 0, "Unexpected supply");
            ItemStack held = hunter.getMainHandItem();
            IGun gun = (IGun) held.getItem();
            gun.setCurrentAmmoCount(held, 0);
            gun.setBulletInBarrel(held, false);
            hunter.getInventory().items.stream().filter(s -> s.getItem() instanceof IAmmo).forEach(s -> s.setCount(0));
            command(hunter, "rescue");
        });
        after(8, "Emergency ammo and cooldown", () -> {
            check(loose(hunter) == 15 && view(hunter).rescue() > 0, "Emergency supply");
            command(hunter, "rescue");
        });
        after(8, "No repeated supply", () -> {
            check(loose(hunter) == 15, "Duplicate emergency ammo");
            cp = view(runner).cp();
            Zombie mob = new Zombie(runner.serverLevel());
            mob.setNoAi(true);
            mob.setPos(runner.position().add(2, 0, 0));
            check(runner.serverLevel().addFreshEntity(mob), "Spawn zombie");
            mob.hurt(runner.damageSources().playerAttack(runner), 500);
        });
        after(8, "Hostile mob pays CP", () -> check(view(runner).mobs() == 1 && view(runner).cp() >= cp + 5,
                "Mob bounty"));
        after(10, "Reload emergency ammo through TaCZ", () -> IGunOperator.fromLivingEntity(hunter).reload());
        until("All emergency rounds loaded", () -> rounds(hunter) == 15 && loose(hunter) == 0);
        until("First delayed signal", () -> !view(hunter).target().isEmpty() && view(hunter).age() > 0);
        after(25, "Runner downs hunter", () -> {
            cp = view(runner).cp();
            hunter.hurt(hunter.damageSources().playerAttack(runner), 500);
        });
        after(5, "Hunter waiting, PvP credit", () -> {
            check(view(hunter).respawn() > 0 && view(hunter).deaths() == 1, "Hunter timer");
            check(view(runner).kills() == 1 && view(runner).cp() >= cp + 35, "PvP bounty");
        });
        until("Hunter respawns", () -> view(hunter).respawn() == 0 && view(hunter).protection() > 0);
        after(1, "Protection prevents spawn kill", () -> {
            hp = hunter.getHealth();
            hunter.hurt(hunter.damageSources().playerAttack(runner), 500);
            check(hp == 100 && hunter.getHealth() == hp && view(hunter).deaths() == 1, "Shield failed");
        });
        until("Spawn protection ends", () -> view(hunter).protection() == 0);
        after(10, "Repeat kill during bounty cooldown", () -> {
            cp = view(runner).cp();
            hunter.hurt(hunter.damageSources().playerAttack(runner), 500);
        });
        after(4, "No repeat payout apart from scheduled income", () -> {
            int earned = view(runner).cp() - cp;
            check(view(hunter).deaths() == 2 && (earned == 0 || earned == 6), "Repeated bounty payout");
        });
        until("Hunter returns again", () -> view(hunter).respawn() == 0 && view(hunter).protection() == 0);
    }

    private void signals() {
        after(2, "Arm decoy at origin", () -> {
            decoyX = Math.floorDiv(runner.getBlockX(), 16) * 16 + 8;
            command(runner, "buy decoy");
        });
        after(5, "Runner paid 45 CP; sell three ingots", () -> {
            check(view(runner).decoy() && view(runner).cp() == 35, "Decoy delivery");
            command(runner, "sell iron");
        });
        after(5, "Duplicate decoy cannot charge", () -> command(runner, "buy decoy"));
        after(4, "Leave the decoy 192 blocks behind", () -> {
            check(view(runner).cp() == 65, "Duplicate decoy cost");
            runner.teleportTo(runner.getX() + 192, runner.getY(), runner.getZ());
        });
        after(15, "Third player joins mid-round", () -> observer = visitor.join(server));
        after(5, "Late joiner is restricted to spectator", () -> {
            check(observer.isSpectator() && view(observer).role().equals("none"), "Missing spectator mode");
            command(observer, "join runner");
        });
        after(5, "Spectator cannot join active teams", () -> {
            check(view(observer).role().equals("none") && view(runner).members().size() == 2, "Roster changed");
            command(observer, "buy bread");
        });
        until("Head start ends", () -> phase("live"));
        after(3, "First signal consumed decoy, no pursuit boost", () -> {
            check(!view(runner).decoy() && view(hunter).x() == decoyX && !view(hunter).target().isEmpty(),
                    "First signal did not use origin");
            check(view(hunter).age() >= 2 && !view(hunter).sprint(), "Signal delay or speed");
            check(observer.getInventory().countItem(Items.BREAD) == 0 && view(observer).target().isEmpty(),
                    "Observer can trade or see target");
            walkingSpeed = hunter.getAttributeValue(Attributes.MOVEMENT_SPEED);
            command(runner, "buy decoy");
            command(hunter, "buy decoy");
        });
        after(5, "Cooldown and side restriction", () -> {
            check(!view(runner).decoy() && view(runner).cp() == 65, "Cooldown charged");
            check(!view(hunter).decoy() && view(hunter).cp() == 80, "Hunter obtained decoy");
        });
        ui("Clean runner HUD", () -> capture("07-pursuit"));
        ui("Open shop during live round", this::open);
        click("gear");
        screenshot("08-live-gear");
        ui("Return to game", () -> mc.screen.onClose());
        until("Next signal exposes actual chunk and accelerates distant hunter",
                () -> view(hunter).x() == decoyX + 192 && view(hunter).sprint());
        after(1, "Pursuit applies 18 percent and cancels immediately on damage", () -> {
            double fast = hunter.getAttributeValue(Attributes.MOVEMENT_SPEED);
            check(Math.abs(fast / walkingSpeed - 1.18) < 0.001 && !view(runner).sprint(), "Speed multiplier");
            hunter.hurt(hunter.damageSources().generic(), 1);
            check(!view(hunter).sprint(), "Combat should end pursuit speed");
        });
        after(160, "Still in combat cooldown after eight seconds", () ->
                check(!view(hunter).sprint(), "Speed returned too soon"));
        until("Speed returns after combat timeout", () -> view(hunter).sprint());
        after(1, "Close the gap", () ->
                hunter.teleportTo(runner.serverLevel(), runner.getX() + 1, runner.getY(), runner.getZ() + 7, 180, 0));
        after(26, "No speed boost near signal", () -> {
            check(!view(hunter).sprint(), "Near speed");
            check(Math.abs(hunter.getAttributeValue(Attributes.MOVEMENT_SPEED) - walkingSpeed) < 0.001,
                    "Leaked speed modifier");
        });
        ui("HUD with nearby opponent", () -> capture("09-contact"));
        until("Time expires and runner wins", () -> phase("end") && view(runner).winner().equals("runner"));
        after(5, "Original game mode and stats restored", () -> {
            restored();
            check(!observer.isSpectator(), "Observer not restored");
        });
        screenshot("10-runner-win");
    }

    private void finish() {
        after(10, "Prepare final hit on wounded runner", () -> {
            hunter.teleportTo(runner.serverLevel(), runner.getX(), runner.getY(), runner.getZ() + 3, 180, 10);
            var operator = IGunOperator.fromLivingEntity(hunter);
            operator.draw(hunter::getMainHandItem);
            operator.aim(true);
        });
        after(40, "Hunter downs runner with a TaCZ bullet", () -> {
            runner.setHealth(4);
            shoot(10);
        });
        until("Hunter victory", () -> phase("end") && view(runner).winner().equals("hunter"));
        after(4, "Lobby inventory, ender chest, XP and max health restored", this::restored);
        ui("Open results if needed", this::open);
        screenshot("06-results");
        after(10, "Hunter readies again", () -> command(hunter, "ready"));
        click("kit.scout");
        click("ready");
        click("start");
        until("Second round", () -> phase("headstart"));
        after(4, "Clean counters and balances", () -> {
            verifyGun(runner, "hk_mp5a5");
            check(view(runner).deaths() == 0 && view(hunter).kills() == 0 && view(runner).cp() == 80,
                    "Round reset");
            command(runner, "stop");
        });
        until("Administrative stop", () -> phase("end") && view(runner).winner().equals("draw"));
        after(4, "Administrative stop restores lobby state", this::restored);
    }

    private void restored() {
        check(runner.getInventory().countItem(Items.POISONOUS_POTATO) == 7
                && runner.getInventory().items.stream().noneMatch(s -> s.getItem() instanceof IGun)
                && runner.getEnderChestInventory().countItem(Items.COPPER_INGOT) == 11
                && runner.experienceLevel == 5 && runner.getMaxHealth() == 20, "Failed to restore pre-round state");
    }

    private void recordImpact(EntityHurtByGunEvent.Post event) {
        if (event.getHurtEntity() != runner || event.getAttacker() != hunter) return;
        headshot = event.isHeadShot();
        hit = event.getBaseAmount();
    }
    private void shoot(float pitch) {
        hit = 0;
        headshot = false;
        var result = IGunOperator.fromLivingEntity(hunter).shoot(() -> pitch, () -> 180f);
        check(result == ShootResult.SUCCESS, "TaCZ returned " + result);
    }

    private boolean phase(String phase) { return view(runner).phase().equals(phase); }
    private View view(ServerPlayer player) { return HuntServer.get(server).view(player, false); }
    private void command(ServerPlayer player, String action) {
        server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "mh " + action);
    }
    private static int rounds(ServerPlayer player) {
        var held = player.getMainHandItem();
        var gun = (IGun) held.getItem();
        return gun.getCurrentAmmoCount(held) + (gun.hasBulletInBarrel(held) ? 1 : 0);
    }
    private static int loose(ServerPlayer player) {
        return player.getInventory().items.stream().filter(s -> s.getItem() instanceof IAmmo)
                .mapToInt(ItemStack::getCount).sum();
    }
    private static void verifyGun(ServerPlayer player, String id) {
        check(Arsenal.heldGun(player.getMainHandItem()).equals(id), "Missing " + id);
        check(rounds(player) == 30 && loose(player) >= 30, "Starting ammunition");
    }
    private void open() {
        if (mc.screen == null) KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_B));
    }
    private void click(String key) { ui("Click " + key, () -> press(I18n.get("taczmanhunt.ui." + key))); }
    private void clickOffer(String zh, String en) {
        press((mc.getLanguageManager().getSelected().startsWith("zh") ? zh : en) + "  x");
    }
    private void press(String prefix) {
        check(mc.screen != null, "Missing screen for " + prefix);
        var button = mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.active && b.getMessage().getString().startsWith(prefix))
                .findFirst().orElseThrow(() -> new AssertionError("No active button for " + prefix));
        button.onPress();
    }
    private void screenshot(String name) {
        ui("Capture " + name, () -> {
            check(mc.screen != null && mc.screen.getClass().getSimpleName().equals("FieldScreen"), "Expected panel");
            capture(name);
        });
    }
    private void capture(String name) {
        try (var shot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            shot.writeToFile(Path.of(name + ".png"));
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    private void ui(String name, Runnable action) {
        steps.add(new Step(8, name, () -> {
            if (render == null) render = CompletableFuture.runAsync(action, mc);
            if (!render.isDone()) return false;
            render.join();
            render = null;
            return true;
        }));
    }
    private void after(int delay, String name, Runnable action) {
        steps.add(new Step(delay, name, () -> { action.run(); return true; }));
    }
    private void until(String name, BooleanSupplier condition) { steps.add(new Step(1, name, condition)); }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private static void log(String line) {
        try {
            Files.writeString(Path.of("steps.txt"), line + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    @Override
    public String tick() {
        visitor.tick();
        Step step = steps.getFirst();
        if (++wait < step.delay()) return null;
        try {
            check(wait <= 1000, "Timeout");
            if (!step.done().getAsBoolean()) return null;
            log(server.getTickCount() + " OK " + step.description());
            wait = 0;
            steps.removeFirst();
            return steps.isEmpty() ? "PASS - integrated two-player scenario. See steps.txt and *.png." : null;
        } catch (Throwable failure) {
            log("FAIL " + step.description() + " " + failure);
            if (runner != null) log("Runner: " + view(runner));
            if (hunter != null) log("Hunter: " + view(hunter));
            throw failure;
        }
    }
}
