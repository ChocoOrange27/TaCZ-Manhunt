package dev.verification;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.electronwill.nightconfig.toml.TomlParser;
import com.google.gson.Gson;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IGun;
import dev.manhunt.Setting;
import dev.manhunt.View;
import dev.manhunt.Wire;
import io.netty.buffer.Unpooled;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.lwjgl.glfw.GLFW;

import static dev.manhunt.Setting.*;

/** The local operator uses the real panel. The second player observes the server's outgoing packets. */
final class Settings extends PanelScenario {
    private static final Gson JSON = new Gson();
    private static final Path CONFIG = Path.of("config", "taczmanhunt-server.toml");
    final List<Integer> expected = new ArrayList<>(Setting.preset(Preset.STANDARD));
    volatile View reply;
    private volatile View runnerState;
    private View hunterState, hunterError;
    private long originalRevision, savedRevision;
    private float hit;
    private AABB deathSite;

    Settings(MinecraftServer server, SimulatedHunter bot) {
        super(server, bot);
        NeoForge.EVENT_BUS.addListener(this::recordImpact);
        bot.onPayload = this::observeHunter;
        lobby();
        edits();
        commit();
        live();
        respawns();
        switchTargets();
        after(4, "Prepare uniform loadouts", () -> new Pistols(this, ally).glock());
    }

    private void observeHunter(ClientboundCustomPayloadPacket packet) {
        if (!packet.payload().type().id().toString().equals("taczmanhunt:state")) return;
        // EmbeddedChannel delivers objects. Exercise the actual play codec before inspecting the JSON.
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess(), ConnectionType.NEOFORGE);
        try {
            ClientboundCustomPayloadPacket.GAMEPLAY_STREAM_CODEC.encode(buf, packet);
            buf.readResourceLocation();
            hunterState = JSON.fromJson(buf.readUtf(32767), View.class);
            if (hunterState.saveStatus().equals("error")) hunterError = hunterState;
        } finally {
            buf.release();
        }
    }

    private void lobby() {
        after(1, "One operator and one regular player", () -> {
            check(view(runner).admin() && !view(hunter).admin(), "Expected distinct roles");
            check(view(runner).settings().equals(Setting.preset(Preset.STANDARD)), "Unexpected defaults");
            originalRevision = view(runner).revision();
            command(hunter, "join hunter");
        });
        after(8, "Hunter selects AK-47", () -> command(hunter, "kit support"));
        after(8, "Hunter ready", () -> command(hunter, "ready"));
        ui("B opens lobby", () -> {
            var receiver = Wire.receiver;
            Wire.receiver = state -> {
                receiver.accept(state);
                runnerState = state;
                if (!state.saveStatus().isEmpty()) reply = state;
            };
            open();
        });
        click("runner");
        click("ready");
        screenshot("11-ready");
        after(4, "Non-OP submits a valid change through the update codec", () -> {
            check(view(hunter).ready() && view(runner).ready(), "Expected both ready");
            var changes = new ArrayList<>(view(hunter).settings());
            changes.set(HEALTH.ordinal(), 270);
            var packet = new Wire.Update(originalRevision, changes);
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess(), ConnectionType.NEOFORGE);
            try {
                Wire.Update.CODEC.encode(buf, packet);
                var decoded = Wire.Update.CODEC.decode(buf);
                check(decoded.equals(packet) && !buf.isReadable(), "Settings packet round-trip");
                bot.send(decoded);
            } finally {
                buf.release();
            }
        });
        after(14, "Permission denied without unreadying anyone", () -> {
            check(hunterError != null && !hunterError.admin(), "Missing non-OP rejection");
            log("Non-OP: " + hunterError.message());
            unchanged(originalRevision, Setting.preset(Preset.STANDARD));
            check(view(hunter).ready() && view(runner).ready(), "Unexpected ready reset");
        });
        click("settings");
        settingsShot("12-rules");
        click("settings.presets");
        settingsShot("13-presets");
        click("settings.preset.blitz");
        ui("Preset only edits draft", () ->
                check(box(DURATION).getValue().equals("480"), "Blitz did not replace draft"));
        click("settings.discard");
        ui("Discard returns to saved values", () ->
                check(box(DURATION).getValue().equals("1200"), "Discard failed"));
    }

    private void edits() {
        edit(DURATION, 90);
        edit(HEALTH, 140);
        edit(LEAD, 5);
        settingsShot("14-match");
        click("settings.group.respawn");
        edit(HUNTER_LIVES, 1);
        click("settings.group.combat");
        edit(DAMAGE, 150);
        edit(HEADSHOT, 0);
        click("rule." + FRIENDLY.key);
        expected.set(FRIENDLY.ordinal(), 1);
        settingsShot("15-combat");
        click("settings.group.tracking");
        edit(PING, 6);
        ui("Signal interval equal to delay disables saving", () -> {
            check(!canSave(), "Invalid interval accepted by panel");
            capture("16-invalid");
        });
        edit(DELAY, 2);
        click("settings.group.economy");
        edit(START, 120);
        edit(CAP, 150);
        edit(MOB, 11);
        settingsShot("17-economy");
        edit(PASSIVE, 0);
        click("settings.group.supply");
        edit(AMMO, 90);
        edit(COST, 150);
        settingsShot("18-supply");
        after(2, "All edits remain local before save", () -> {
            unchanged(originalRevision, Setting.preset(Preset.STANDARD));
            check(view(hunter).ready() && view(runner).ready(), "Draft reset readiness");
        });
    }

    private void commit() {
        click("settings.save");
        after(16, "Both clients receive saved settings and ready reset", () -> {
            check(reply != null && reply.saveStatus().equals("saved"), "Missing save confirmation: " + reply);
            savedRevision = reply.revision();
            check(savedRevision != originalRevision && reply.settings().equals(expected), "Bad saved snapshot");
            unchanged(savedRevision, expected);
            check(hunterState != null && hunterState.revision() == savedRevision && hunterState.settings().equals(expected)
                    && !hunterState.admin() && !hunterState.ready(), "Hunter did not receive broadcast");
            check(!view(runner).ready() && !view(hunter).ready() && !reply.ready(), "Ready flags not cleared");
            checkFile();
        });
        settingsShot("19-saved");
        click("settings.back");
        screenshot("20-unready");
        denied("Stale revision", true, HEALTH, 200);
        denied("Health below minimum", false, HEALTH, 19);
        denied("Invalid signal interval", false, DELAY, 6);
        denied("Starting CP above wallet", false, START, 200);
        after(5, "Hunter confirms new rules", () -> command(hunter, "ready"));
        click("ready");
        click("start");
        until("Start on edited rules", () -> phase("headstart"));
        after(4, "140 HP, 120 CP, 90 loose rounds, 5s lead, 90s hunt", () -> {
            for (ServerPlayer player : List.of(runner, hunter)) {
                check(player.getMaxHealth() == 140 && player.getHealth() == 140, "Unexpected health");
                check(view(player).cp() == 120, "Unexpected starting balance");
                int ammo = loose(player);
                check(ammo == 90, "Unexpected loose ammo: " + ammo);
            }
            check(view(runner).lead() == 5 && view(runner).duration() == 90, "Timers");
            savedRevision = view(runner).revision();
        });
    }

    private void live() {
        until("90s countdown begins", () -> phase("live") && view(runner).seconds() == 90);
        after(2, "Buy bread at 150 percent price", () -> command(runner, "buy bread"));
        after(6, "Bread costs 12 CP", () -> {
            check(view(runner).cp() == 108 && runner.getInventory().countItem(Items.BREAD) == 4, "Price");
        });
        ui("140 HP client HUD", () -> {
            check(mc.screen == null && mc.player.getMaxHealth() == 140, "Client health mismatch");
            capture("21-health");
        });
        ui("B opens shop", this::open);
        click("settings");
        ui("No inputs or save button while playing", () -> {
            check(onSettings() && !canSave() && mc.screen.children().stream().noneMatch(EditBox.class::isInstance),
                    "Live match must be read-only");
            capture("22-locked");
        });
        click("settings.back");
        ui("Close shop", () -> mc.screen.onClose());
        denied("Current revision during live match", false, HEALTH, 200);
        until("Spawn protection over", () -> view(hunter).protection() == 0);
        after(1, "Draw hunter AK-47 three blocks from runner", () -> {
            hunter.teleportTo(runner.serverLevel(), runner.getX(), runner.getY(), runner.getZ() + 3, 180, -2);
            var operator = IGunOperator.fromLivingEntity(hunter);
            operator.draw(hunter::getMainHandItem);
            operator.aim(true);
        });
        after(40, "Fire at head with 150 percent damage and no headshot bonus", () -> {
            var result = IGunOperator.fromLivingEntity(hunter).shoot(() -> -2f, () -> 180f);
            check(result == ShootResult.SUCCESS, "TaCZ returned " + result);
        });
        after(8, "Headshot impact 9 x 1.5 = 13.5", () -> {
            log("Headshot impact=" + hit + " remaining HP=" + runner.getHealth());
            check(Math.abs(hit - 13.5f) < 0.001f && runner.getHealth() < 140, "Damage settings not applied");
            hunter.hurt(hunter.damageSources().playerAttack(runner), 500);
        });
        until("Single hunter life: runner wins", () -> phase("end") && view(runner).winner().equals("runner"));
        after(5, "Lobby HP and saved file after round", () -> {
            check(runner.getMaxHealth() == 20 && hunter.getMaxHealth() == 20, "Health restore");
            checkFile();
        });
        ui("Open results if needed", this::open);
        screenshot("23-outcome");
    }

    private void respawns() {
        after(4, "Prepare compass-only round with two runner lives", () -> {
            savedRevision = view(runner).revision();
            try {
                Files.copy(Path.of("verified-settings.toml"), Path.of("first-round.toml"));
            } catch (IOException e) { throw new UncheckedIOException(e); }
            expected.clear();
            expected.addAll(Setting.preset(Preset.STANDARD));
            expected.set(COMPASS.ordinal(), 1);
            expected.set(SIGNALS.ordinal(), 0);
            expected.set(COMPASS_INTERVAL.ordinal(), 1);
            expected.set(LEAD.ordinal(), 1);
            expected.set(HUNTER_LIVES.ordinal(), 0);
            expected.set(RESPAWN.ordinal(), 2);
            expected.set(SHIELD.ordinal(), 1);
            expected.set(RUNNER_LIVES.ordinal(), 2);
            expected.set(RUNNER_RESPAWN.ordinal(), 2);
            expected.set(RUNNER_SHIELD.ordinal(), 1);
            expected.set(RUNNER_DROP.ordinal(), 1);
            expected.set(HUNTER_DROP.ordinal(), 0);
            expected.set(REISSUE.ordinal(), 1);
        });
        click("settings");
        ui("Keep an unsaved draft open", () -> {
            box(DURATION).setValue("300");
            check(canSave(), "Draft missing");
        });
        ui("Submit a different rule set through the same operator connection", () -> {
            reply = null;
            Wire.saveSettings(savedRevision, List.copyOf(expected));
        });
        after(16, "Confirm second save in results", () -> {
            check(reply != null && reply.saveStatus().equals("saved") && reply.revision() != savedRevision,
                    "Second save failed: " + reply);
            savedRevision = reply.revision();
            unchanged(savedRevision, expected);
            checkFile();
        });
        ui("Conflicting snapshot blocks save", () -> {
            check(onSettings() && !canSave(), "Conflict must block stale edits");
            capture("23b-conflict");
        });
        click("settings.reload");
        ui("Explicit reload adopts newest saved values", () ->
                check(box(DURATION).getValue().equals("1200"), "Conflict reload failed"));
        click("settings.group.respawn");
        settingsShot("24-respawn");
        ui("Open item drop page", () -> mc.screen.keyPressed(GLFW.GLFW_KEY_PAGE_DOWN, 0, 0));
        settingsShot("24b-drops");
        click("settings.group.tracking");
        settingsShot("25-tracking");
        click("settings.back");
        after(4, "Hunter accepts next round", () -> command(hunter, "ready"));
        click("ready");
        click("start");
        until("Second hunt", () -> phase("live") && view(hunter).protection() == 0);
        after(2, "Runner moves away from spawn", () ->
                runner.teleportTo(runner.getX() + 24, runner.getY(), runner.getZ()));
        after(30, "Offhand compass points to runner without HUD signal", () -> {
            checkCompass();
            hunter.getInventory().setItem(28, new ItemStack(Items.SLIME_BALL, 7));
            pickUp(28, Items.SLIME_BALL);
            hunter.hurt(hunter.damageSources().playerAttack(runner), 500);
        });
        after(3, "Hunter waits with unlimited lives", () ->
                check(phase("live") && view(hunter).deaths() == 1 && view(hunter).respawn() > 0, "Hunter timer"));
        until("Hunter respawns", () -> !hunter.isSpectator() && view(hunter).respawn() == 0);
        after(3, "No-drop hunter retains cursor items and original ammunition", () -> {
            check(hunter.getInventory().countItem(Items.SLIME_BALL) == 7 && loose(hunter) == 60
                    && hunter.inventoryMenu.getCarried().isEmpty() && hunter.getMainHandItem().getItem() instanceof IGun,
                    "Hunter inventory changed");
        });
        until("Hunter protection ends", () -> view(hunter).protection() == 0);
        after(25, "Recheck compass and down runner", () -> {
            checkCompass();
            runner.getInventory().setItem(28, new ItemStack(Items.EMERALD, 3));
            runner.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.CLOCK));
            runner.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            deathSite = runner.getBoundingBox().inflate(6);
            runner.hurt(runner.damageSources().playerAttack(hunter), 500);
        });
        after(3, "Drops include backpack, armor, offhand and gun", () -> {
            check(view(runner).respawn() > 0 && view(runner).deaths() == 1 && phase("live"), "Runner not waiting");
            check(dropped(Items.EMERALD) == 3 && dropped(Items.IRON_HELMET) == 1 && dropped(Items.CLOCK) == 1,
                    "Missing inventory drops");
            check(runner.serverLevel().getEntitiesOfClass(ItemEntity.class, deathSite)
                    .stream().anyMatch(e -> e.getItem().getItem() instanceof IGun), "No dropped gun");
            check(runner.getInventory().countItem(Items.EMERALD) == 0, "Duplicated drops");
        });
        ui("Runner waiting HUD shows one death and pending respawn", () -> {
            capture("26-down");
            check(runnerState.deaths() == 1 && runnerState.respawn() > 0, "Stale runner HUD");
        });
        until("Runner returns on last life", () -> view(runner).respawn() == 0 && !runner.isSpectator());
        after(1, "Only basic gun, 30 spare rounds and two steaks are reissued", () -> {
            check(runner.getHealth() == 100 && view(runner).protection() > 0, "Respawn health or protection");
            check(runner.getMainHandItem().getItem() instanceof IGun && loose(runner) == 30
                    && runner.getInventory().countItem(Items.COOKED_BEEF) == 2
                    && runner.getInventory().items.stream().filter(s -> !s.isEmpty()).count() == 3,
                    "Reissue inventory: " + runner.getInventory().items);
            runner.hurt(runner.damageSources().playerAttack(hunter), 500);
            check(runner.getHealth() == 100 && phase("live"), "Respawn protection failed");
        });
        ui("Runner reissue HUD", () -> capture("27-respawn"));
        until("Runner shield wears off", () -> view(runner).protection() == 0);
        after(15, "Compass reacquires respawned runner, leave future spawn clear", () -> {
            checkCompass();
            // The same map persists between rounds. Keep real drops away from the next hunter's respawn.
            runner.teleportTo(runner.getX() + 48, runner.getY(), runner.getZ() - 30);
        });
        after(6, "Final life consumed away from spawn", () -> {
            log("Second-round final drop site=" + runner.blockPosition());
            runner.hurt(runner.damageSources().playerAttack(hunter), 500);
        });
        until("Hunter wins on second down", () -> phase("end") && view(runner).winner().equals("hunter"));
        after(5, "Both return to lobby with correct stats and no compass", () -> {
            check(view(runner).deaths() == 2 && view(hunter).deaths() == 1, "Round deaths");
            check(runner.getMaxHealth() == 20 && hunter.getInventory().countItem(Items.COMPASS) == 0,
                    "Round inventory leaked");
            checkFile();
        });
        ui("Open final results if needed", this::open);
        screenshot("28-last-life");
    }

    private void checkCompass() { checkCompass(location(runner)); }

    private final SimulatedHunter partner = new SimulatedHunter("CheckPartner");
    private ServerPlayer ally, first, second;
    private GlobalPos oldFirst, oldSecond;

    @Override
    public String tick() {
        partner.tick();
        return super.tick();
    }

    private void switchTargets() {
        after(4, "Join a second runner and configure zero lead, no reissue, hunter drops", () -> {
            try {
                Files.copy(Path.of("verified-settings.toml"), Path.of("second-round.toml"));
            } catch (IOException e) { throw new UncheckedIOException(e); }
            ally = partner.join(server);
            savedRevision = view(runner).revision();
            expected.set(LEAD.ordinal(), 0);
            expected.set(EXTRA_LEAD.ordinal(), 0);
            expected.set(COMPASS_INTERVAL.ordinal(), 6);
            expected.set(RUNNER_LIVES.ordinal(), 1);
            expected.set(RUNNER_DROP.ordinal(), 0);
            expected.set(HUNTER_DROP.ordinal(), 1);
            expected.set(REISSUE.ordinal(), 0);
        });
        ui("Apply third rule set", () -> {
            reply = null;
            Wire.saveSettings(savedRevision, List.copyOf(expected));
        });
        after(16, "Third save acknowledged", () -> {
            check(reply != null && reply.saveStatus().equals("saved"), "Third save failed: " + reply);
            unchanged(reply.revision(), expected);
            checkFile();
            command(ally, "join runner");
        });
        after(8, "Both simulated players ready", () -> {
            command(ally, "ready");
            command(hunter, "ready");
        });
        click("ready");
        screenshot("29-three");
        click("start");
        after(3, "Zero lead starts immediately with three active players", () -> {
            check(phase("live") && view(runner).lead() == 0 && view(runner).members().size() == 3
                    && !hunter.isSpectator() && !ally.isSpectator(), "Unexpected phase or roster");
            runner.teleportTo(runner.getX() + 16, runner.getY(), runner.getZ());
            ally.teleportTo(ally.getX(), ally.getY(), ally.getZ() + 24);
            // Keep drops away from both lobby spawn and the previous round's items.
            hunter.teleportTo(hunter.getX() - 20, hunter.getY(), hunter.getZ());
        });
        after(6, "Try dropping offhand compass from cursor outside inventory", () -> {
            deathSite = hunter.getBoundingBox().inflate(6);
            pickUp(Inventory.SLOT_OFFHAND, Items.COMPASS);
            hunter.inventoryMenu.clicked(AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, 0, ClickType.PICKUP, hunter);
        });
        after(3, "Exactly one compass returned, none left on cursor or ground", () -> {
            check(hunter.inventoryMenu.getCarried().isEmpty() && hunter.getOffhandItem().is(Items.COMPASS)
                    && hunter.getInventory().countItem(Items.COMPASS) == 1 && dropped(Items.COMPASS) == 0,
                    "Cursor toss lost or duplicated compass");
        });
        until("Six-second compass sample", () -> view(runner).seconds() == view(runner).duration() - 6);
        after(2, "Both runners move between samples", () -> {
            first = location(runner).equals(compassFix()) ? runner : ally;
            second = first == runner ? ally : runner;
            oldFirst = location(first);
            oldSecond = location(second);
            checkCompass(oldFirst);
            runner.teleportTo(runner.getX() + 9, runner.getY(), runner.getZ());
            ally.teleportTo(ally.getX(), ally.getY(), ally.getZ() + 9);
        });
        after(8, "Right-click changes target but only reveals cached position", () -> {
            check(!location(second).equals(oldSecond), "Runner did not move");
            cycle();
            checkCompass(oldSecond);
            cycle();
            checkCompass(oldSecond);
        });
        after(8, "Switch back after cooldown, still cached", () -> {
            check(!location(first).equals(oldFirst), "Runner did not move");
            cycle();
            checkCompass(oldFirst);
            first.hurt(first.damageSources().playerAttack(hunter), 500);
        });
        after(23, "Eliminated target replaced automatically without refreshing position", () -> {
            check(view(first).deaths() == 1 && phase("live"), "One runner should survive");
            checkCompass(oldSecond);
            cycle();
            checkCompass(oldSecond);
        });
        until("Next scheduled position update", () -> view(runner).seconds() == view(runner).duration() - 12);
        after(3, "Fresh position now visible and hunter downed", () -> {
            checkCompass(location(second));
            deathSite = hunter.getBoundingBox().inflate(6);
            hunter.getInventory().setItem(28, new ItemStack(Items.REDSTONE, 5));
            hunter.hurt(hunter.damageSources().playerAttack(second), 500);
        });
        after(3, "Hunter drops supplies but no bound compass", () -> {
            check(view(hunter).respawn() > 0 && dropped(Items.REDSTONE) == 5 && dropped(Items.COMPASS) == 0,
                    "Hunter drops mismatch");
        });
        until("Hunter respawns with tracker", () -> view(hunter).respawn() == 0 && !hunter.isSpectator());
        after(3, "Reissue disabled: tracker only", () -> {
            check(hunter.getInventory().items.stream().allMatch(ItemStack::isEmpty)
                    && hunter.getOffhandItem().is(Items.COMPASS), "Unexpected reissue: "
                    + hunter.getInventory().items.stream().filter(stack -> !stack.isEmpty())
                    .map(stack -> stack + " " + stack.getComponents()).toList() + ", offhand=" + hunter.getOffhandItem());
            checkCompass(location(second));
        });
        until("Hunter active", () -> view(hunter).protection() == 0);
        after(3, "Last runner falls", () -> second.hurt(second.damageSources().playerAttack(hunter), 500));
        until("Three-player hunter win", () -> phase("end") && view(runner).winner().equals("hunter"));
        after(6, "All three restored after settlement", () -> {
            check(!first.isSpectator() && !second.isSpectator() && hunter.getInventory().countItem(Items.COMPASS) == 0,
                    "Leaked spectator or tracker state");
            checkFile();
        });
        ui("Open three-player results", this::open);
        screenshot("30-three-end");
    }

    private void pickUp(int inventorySlot, Item item) {
        var menu = hunter.inventoryMenu;
        check(hunter.containerMenu == menu && menu.getCarried().isEmpty(), "Unexpected initial cursor");
        int index = menu.findSlot(hunter.getInventory(), inventorySlot).orElseThrow();
        menu.clicked(index, 0, ClickType.PICKUP, hunter);
        check(menu.getCarried().is(item) && hunter.getInventory().getItem(inventorySlot).isEmpty(),
                "Pickup failed for " + item);
    }

    private void cycle() {
        var result = hunter.gameMode.useItem(hunter, hunter.serverLevel(), hunter.getOffhandItem(), InteractionHand.OFF_HAND);
        check(result.consumesAction(), "Right-click did not consume action: " + result);
    }

    private static GlobalPos location(ServerPlayer player) {
        // The compass deliberately hides the runner's altitude.
        return GlobalPos.of(player.level().dimension(), new BlockPos(player.getBlockX(), 64, player.getBlockZ()));
    }

    private GlobalPos compassFix() {
        ItemStack compass = hunter.getOffhandItem();
        var tracker = compass.get(DataComponents.LODESTONE_TRACKER);
        check(compass.is(Items.COMPASS) && tracker != null, "Missing bound compass");
        return tracker.target().orElse(null);
    }

    private void checkCompass(GlobalPos target) {
        GlobalPos actual = compassFix();
        check(target.equals(actual), "Expected " + target + " got " + actual);
        check(view(hunter).target().isEmpty(), "Signal displayed with signal tracking disabled");
        log("Compass target=" + target);
    }

    private int dropped(Item item) {
        return runner.serverLevel().getEntitiesOfClass(ItemEntity.class, deathSite).stream()
                .map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private static int loose(ServerPlayer player) {
        return player.getInventory().items.stream().filter(stack -> stack.getItem() instanceof IAmmo)
                .mapToInt(ItemStack::getCount).sum();
    }

    private void recordImpact(EntityHurtByGunEvent.Post event) {
        if (event.getHurtEntity() == runner && event.getAttacker() == hunter && event.isHeadShot())
            hit = event.getBaseAmount();
    }

    private void denied(String name, boolean stale, Setting field, int value) {
        ui(name + " submitted", () -> {
            var values = new ArrayList<>(expected);
            values.set(field.ordinal(), value);
            reply = null;
            Wire.saveSettings(stale ? originalRevision : savedRevision, values);
        });
        after(16, name + " rejected", () -> {
            check(reply != null && reply.saveStatus().equals("error"), "No error reply for " + name);
            log(name + ": " + reply.message());
            unchanged(savedRevision, expected);
        });
    }

    private void unchanged(long revision, List<Integer> values) {
        View current = view(runner);
        check(current.revision() == revision && current.settings().equals(values), "Unexpected server settings");
    }

    private boolean canSave() {
        String label = I18n.get("taczmanhunt.ui.settings.save");
        return mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .anyMatch(b -> b.active && b.getMessage().getString().startsWith(label));
    }

    private boolean onSettings() {
        return mc.screen != null && mc.screen.getClass().getSimpleName().equals("SettingsScreen");
    }

    void settingsShot(String name) {
        ui("Capture " + name, () -> {
            check(onSettings(), "Expected settings panel");
            capture(name);
        });
    }

    private EditBox box(Setting rule) {
        String label = I18n.get("taczmanhunt.ui.rule." + rule.key);
        check(onSettings(), "Expected settings panel");
        for (int page = 0; page < 4; page++) {
            for (var widget : mc.screen.children())
                if (widget instanceof EditBox box && box.getMessage().getString().equals(label)) return box;
            if (!mc.screen.keyPressed(GLFW.GLFW_KEY_PAGE_DOWN, 0, 0)) break;
        }
        throw new AssertionError("Missing field " + label);
    }

    void edit(Setting rule, int value) {
        expected.set(rule.ordinal(), value);
        ui("Edit " + rule.key + " = " + value, () -> {
            var input = box(rule);
            input.setValue(Integer.toString(value));
            check(input.getValue().equals(Integer.toString(value)), "Input rejected " + value);
        });
    }

    void checkFile() {
        // Read the saved file independently of ModConfigSpec's cache.
        try (var reader = Files.newBufferedReader(CONFIG)) {
            var values = new TomlParser().parse(reader);
            for (Setting rule : Setting.values()) {
                int value = rule.get(expected);
                Object stored = values.get(rule.key);
                Object encoded = switch (rule) {
                    case DAMAGE, COST -> value / 100.0;
                    default -> rule.unit == Unit.TOGGLE ? value != 0 : value;
                };
                check(encoded.equals(stored), rule.key + " expected " + encoded + " on disk, got " + stored);
            }
            Files.writeString(Path.of("verified-settings.toml"), Files.readString(CONFIG));
            log("Checked " + Setting.values().length + " values in " + CONFIG);
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
}
