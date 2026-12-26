package dev.verification;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import dev.manhunt.Arsenal;
import dev.manhunt.HuntBot;
import dev.manhunt.Setting;
import dev.manhunt.View;
import dev.manhunt.Wire;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static dev.manhunt.Setting.*;

/** Real B-panel edits, then a controlled two-position tracking and economy drill on disposable flat terrain. */
final class SoloTactics extends PanelScenario {
    private static final Path PLANS = Path.of("config", "taczmanhunt-plans.json");
    private static final String NAME = "反猎演练 01";
    private volatile View received;
    private long baseline;
    private List<Integer> saved;
    private HuntBot actor;
    private Vec3 first;
    private BlockPos far, near;

    SoloTactics(MinecraftServer server, SimulatedHunter unused) {
        super(server, unused);
        after(1, "Single player, no cheats or second connection", () -> {
            check(unused == null && server.getPlayerCount() == 1 && !server.isPublished()
                    && !server.getWorldData().isAllowCommands() && view(runner).admin(), "Expected solo owner");
            check(Files.notExists(PLANS), "Expected a clean game directory");
            baseline = view(runner).revision();
        });
        ui("Open B and observe incoming snapshots", () -> {
            var forward = Wire.receiver;
            Wire.receiver = snapshot -> { forward.accept(snapshot); received = snapshot; };
            open();
        });
        click("runner");
        click("settings");
        configure();
        localPlan();
        tracking();
        upgrade();
        settlement();
    }

    private static String label(String key) { return I18n.get("taczmanhunt.ui." + key); }

    private EditBox input(String key) {
        return mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                .filter(box -> box.getMessage().getString().equals(label(key))).findFirst().orElseThrow();
    }

    private void reveal(Setting rule) {
        String name = label("rule." + rule.key);
        while (mc.screen.keyPressed(GLFW.GLFW_KEY_PAGE_UP, 0, 0)) { }
        do {
            if (mc.screen.children().stream().anyMatch(w -> w instanceof EditBox e && e.getMessage().getString().equals(name)
                    || w instanceof Button b && b.getMessage().getString().equals(name))) return;
        } while (mc.screen.keyPressed(GLFW.GLFW_KEY_PAGE_DOWN, 0, 0));
        throw new AssertionError("Missing option " + name);
    }

    private void edit(Setting rule, int value) {
        ui("Set " + rule.key + " = " + value, () -> {
            reveal(rule);
            input("rule." + rule.key).setValue(Integer.toString(value));
        });
    }

    private void change(Setting rule) {
        ui("Toggle or cycle " + rule.key, () -> {
            reveal(rule);
            press(label("rule." + rule.key));
        });
    }

    private void expect(Setting rule, int value) {
        ui("Draft " + rule.key + " = " + value, () -> {
            reveal(rule);
            check(input("rule." + rule.key).getValue().equals(Integer.toString(value)), "Unexpected " + rule.key);
        });
    }

    private void quickAlert(int expected) {
        click("settings.alert.quick");
        ui("100 m shortcut sets mode " + expected, () -> {
            check(input("rule." + ALERT_RADIUS.key).getValue().equals("100"), "Wrong shortcut radius");
            // The cycle button's accessible label is the rule name. Its tooltip names the next mode.
            var cycle = mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(b -> b.getMessage().getString().equals(label("rule." + ALERT.key))).findFirst().orElseThrow();
            StringBuilder next = new StringBuilder();
            for (var line : cycle.getTooltip().toCharSequence(mc))
                line.accept((i, style, code) -> { next.appendCodePoint(code); return true; });
            check(next.toString().equals(I18n.get("taczmanhunt.ui.settings.next",
                    label("settings.alert." + (expected + 1)))), "Unexpected next alert mode " + next);
        });
    }

    private void configure() {
        click("settings.unlimited");
        expect(DURATION, 0);
        change(COUNTER);
        expect(DURATION, 1200);
        edit(LEAD, 14);
        ui("Capture counter defaults", () -> capture("01-counter"));
        click("settings.group.respawn");
        expect(HUNTER_LIVES, 1);
        click("settings.group.combat");
        edit(DAMAGE, 10);
        edit(REGEN, 0);
        click("settings.group.intel");
        change(REVERSE_TRACK); // Counter-hunt enables delayed tracking by default.
        change(REVERSE_TRACK);
        edit(ALERT_RADIUS, 48); // Old radius, alerts still disabled.
        expect(ALERT_RADIUS, 48);
        quickAlert(1);
        ui("Capture quick proximity alert", () -> capture("02-quick"));
        quickAlert(0);
        quickAlert(1);
        change(ALERT); // Proximity -> bearing for the existing 48 m tracking drill.
        edit(ALERT_RADIUS, 48);
        ui("Capture reverse tracking and alert settings", () -> capture("02-intel"));
        click("settings.group.economy");
        edit(START, 350);
        edit(PASSIVE, 0);
        click("settings.group.supply");
        change(LOADOUT);
        edit(PISTOL_TIME, 12);
        click("settings.group.bots");
        change(BOTS);
        for (var rule : List.of(BOT_MINING, BOT_DIG, BOT_BRIDGE)) if (rule.def != 0) change(rule);
    }

    private static JsonObject plans() {
        try {
            return JsonParser.parseString(Files.readString(PLANS)).getAsJsonObject().getAsJsonObject("plans");
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private void checkLocalOnly() {
        View v = view(runner);
        check(v.revision() == baseline && !v.counter() && v.members().size() == 1
                && BOTS.get(v.settings()) == 0 && START.get(v.settings()) == 80, "Local edit reached server");
    }

    private void localPlan() {
        click("settings.plans");
        ui("Name the plan", () -> input("settings.plans.name").setValue(NAME));
        click("settings.plans.save");
        after(1, "Full local snapshot persisted with stable keys, server unchanged", () -> {
            JsonObject row = plans().getAsJsonObject(NAME);
            saved = List.of(Setting.values()).stream().map(s -> row.get(s.key).getAsInt()).toList();
            check(row.size() == saved.size() && COUNTER.get(saved) == 1 && DURATION.get(saved) == 1200
                    && HUNTER_LIVES.get(saved) == 1 && LEAD.get(saved) == 14
                    && ALERT.get(saved) == 2 && ALERT_RADIUS.get(saved) == 48
                    && REVERSE_TRACK.get(saved) == 3 && LOADOUT.get(saved) == 1 && PISTOL_TIME.get(saved) == 12
                    && BOTS.get(saved) == 1 && BOT_SHOP.get(saved) == 1 && START.get(saved) == 350
                    && BOT_MINING.get(saved) == 0 && BOT_DIG.get(saved) == 0 && BOT_BRIDGE.get(saved) == 0
                    && REGEN.get(saved) == 0 && PASSIVE.get(saved) == 0, "Incomplete plan " + row);
            checkLocalOnly();
        });
        ui("Capture saved plan", () -> capture("03-plan"));
        click("settings.back");
        click("settings.discard");
        click("settings.group.economy");
        expect(START, 80);
        click("settings.plans");
        click("settings.plans.view");
        ui("Read-only preview", () -> {
            check(mc.screen.children().stream().noneMatch(EditBox.class::isInstance), "Editable preview");
            capture("04-preview");
        });
        click("settings.plans.load");
        expect(LEAD, 14);
        click("settings.group.economy");
        expect(START, 350);
        after(1, "Loading changes only the draft", this::checkLocalOnly);
        click("settings.save");
        until("Explicit save commits exactly the loaded plan and creates a ready hunter", () -> {
            View v = view(runner);
            return v.revision() > baseline && v.settings().equals(saved) && v.members().size() == 2
                    && v.members().stream().anyMatch(m -> m.bot() && m.role().equals("hunter") && m.ready());
        });
        click("settings.plans");
        click("settings.plans.delete");
        after(1, "Delete confirmation still pending", () -> check(plans().has(NAME), "Deleted without confirmation"));
        click("settings.plans.remove");
        after(1, "Removing local copy leaves server rules intact", () ->
                check(!plans().has(NAME) && view(runner).settings().equals(saved), "Plan deletion failed"));
        click("settings.back");
        click("settings.back");
        click("ready");
        until("Both ready for counter-hunt", () -> view(runner).members().stream().allMatch(View.Member::ready));
        click("start");
    }

    private HuntBot hunterBot() {
        for (var e : server.overworld().getAllEntities()) if (e instanceof HuntBot b && b.isAlive() && !b.runner()) return b;
        return null;
    }

    // Enclose the bot only after observing real movement. The walls prevent combat while we compare
    // two precisely known samples, inspect the pistol lock and let the bot use its own CP.
    private void enclosure(BlockPos spot, boolean build) {
        for (var side : List.of(spot.north(), spot.east(), spot.south(), spot.west())) {
            for (int i = 0; i < 3; i++) server.overworld().setBlockAndUpdate(side.above(i),
                    (build ? Blocks.GLASS : Blocks.AIR).defaultBlockState());
        }
    }

    private void locate(BlockPos spot) {
        enclosure(spot, true);
        actor.getNavigation().stop();
        actor.teleportTo(spot.getX() + .5, spot.getY(), spot.getZ() + .5);
        actor.setDeltaMovement(Vec3.ZERO);
    }

    private boolean bound(ItemStack compass) {
        var tracker = compass.get(DataComponents.LODESTONE_TRACKER);
        var fix = GlobalPos.of(server.overworld().dimension(), new BlockPos(near.getX(), 64, near.getZ()));
        return compass.is(Items.COMPASS) && compass.getHoverName().getString().contains("[BOT] H1")
                && tracker != null && fix.equals(tracker.target().orElse(null));
    }

    private boolean intel(View v) {
        if (v == null || !v.released() || !v.counter() || !v.compass() || !v.signals()) return false;
        int size = GRID.get(v.settings());
        return v.target().equals("[BOT] H1") && v.age() >= DELAY.get(v.settings())
                && v.x() == Math.floorDiv(far.getX(), size) * size + size / 2
                && v.z() == Math.floorDiv(far.getZ(), size) * size + size / 2
                && v.alertTier() == 3 && v.alertBearing() == 4;
    }

    private void tracking() {
        until("Hunter deployed first while runner waits as spectator", () -> phase("headstart")
                && runner.isSpectator() && !view(runner).released() && hunterBot() != null);
        after(1, "Record independent hunter start", () -> {
            actor = hunterBot();
            first = actor.position();
            far = actor.blockPosition().south(34);
            near = actor.blockPosition().south(10);
            check(view(runner).target().isEmpty() && view(runner).alertTier() == 0, "Leaked during wait");
            check(Arsenal.heldGun(actor.getMainHandItem()).equals("glock_17"), "Wrong pistol");
        });
        until("Hunter moved without intervention before release", () -> {
            check(phase("headstart") && view(runner).elapsed() < 7, "Hunter failed to patrol");
            if (actor.distanceToSqr(first) < 1) return false;
            log("Hunter moved from " + first + " to " + actor.position());
            locate(far);
            return true;
        });
        ui("Capture waiting runner", () -> capture("05-waiting"));
        until("Wait until the delayed sample was taken", () -> view(runner).elapsed() >= 10);
        after(1, "Move to a different grid before release", () -> {
            check(runner.isSpectator() && actor.blockPosition().equals(far), "Far sample moved");
            locate(near);
            enclosure(far, false);
        });
        until("Reverse delayed signal, live compass and close south alert agree", () -> {
            check(view(runner).elapsed() < 22, "Missing or wrong counter-hunt intel");
            return !runner.isSpectator() && intel(view(runner)) && bound(runner.getOffhandItem());
        });
        until("Client received delayed hunter coordinates and alert", () -> intel(received));
        ui("Verify client compass points to the newer sample", () -> {
            check(bound(mc.player.getOffhandItem()) && !mc.player.isSpectator(), "Client compass mismatch");
            capture("06-reverse-signal");
        });
    }

    private void balance(int cp) {
        StringBuilder status = new StringBuilder();
        CommandSource output = new CommandSource() {
            public void sendSystemMessage(Component message) { status.append(message.getString()); }
            public boolean acceptsSuccess() { return true; }
            public boolean acceptsFailure() { return true; }
            public boolean shouldInformAdmins() { return false; }
        };
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(output), "mh status");
        log(status.toString());
        check(status.toString().matches(".*H1/hunter[^ ]* " + cp + "CP.*"), "Wrong bot balance " + status);
    }

    private static boolean extended(ItemStack item) {
        return item.getItem() instanceof IGun gun
                && gun.getAttachmentId(item, AttachmentType.EXTENDED_MAG).toString().equals("tacz:light_extended_mag_1");
    }

    private void upgrade() {
        until("Pistol-only period still active after the usual upgrade time", () -> view(runner).chaseElapsed() >= 11);
        after(1, "No premature gun purchase or hidden charge", () -> {
            check(Arsenal.heldGun(actor.getMainHandItem()).equals("glock_17") && !actor.hasLineOfSight(runner),
                    "Unexpected weapon or clear sight through enclosure");
            balance(350);
        });
        until("Hunter bought MP5 after the pistol lock", () -> {
            if (!Arsenal.heldGun(actor.getMainHandItem()).equals("hk_mp5a5")) return false;
            check(view(runner).chaseElapsed() >= 12, "Pistol lock bypass");
            balance(255);
            return true;
        });
        until("Hunter installed compatible extended magazine", () -> {
            var item = actor.getMainHandItem();
            if (!extended(item)) return false;
            var gun = (IGun)item.getItem();
            check(gun.getDummyAmmoAmount(item) == 60 && gun.getCurrentAmmoCount(item) == 29
                    && gun.hasBulletInBarrel(item), "Unexpected reserve or free magazine rounds");
            balance(225);
            return true;
        });
        ui("Client sees MP5 and its installed magazine", () -> {
            var entity = mc.level.getEntity(actor.getId());
            check(entity instanceof HuntBot b && extended(b.getMainHandItem())
                    && Arsenal.heldGun(b.getMainHandItem()).equals("hk_mp5a5"), "Client gear mismatch");
            capture("07-upgrade");
        });
        after(1, "Wound bot at rest with natural match regeneration disabled", () -> actor.setHealth(65));
        until("Bot threw an actual splash potion", () -> {
            for (var entity : server.overworld().getAllEntities())
                if (entity instanceof ThrownPotion p && p.getOwner() == actor) return true;
            return false;
        });
        until("Healing and cost observed", () -> {
            if (actor.getHealth() <= 65) return false;
            log("Bot HP 65 -> " + actor.getHealth());
            balance(207);
            return true;
        });
    }

    private void settlement() {
        after(1, "Remove test walls and credit the last hunter knockout", () -> {
            enclosure(near, false);
            actor.hurt(runner.damageSources().playerAttack(runner), 500);
        });
        until("Runner wins counter-hunt and original health is restored", () -> phase("end")
                && view(runner).winner().equals("runner") && view(runner).kills() == 1
                && runner.getMaxHealth() == 20 && hunterBot() == null && !runner.getOffhandItem().is(Items.COMPASS));
        screenshot("08-counter-result");
    }
}
