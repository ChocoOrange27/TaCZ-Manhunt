package dev.verification;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IGun;
import dev.manhunt.Arsenal;
import dev.manhunt.Setting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import static dev.manhunt.Setting.*;
import static dev.verification.PanelScenario.*;

/** Two more rounds on the existing three-player server, retaining three different kit preferences. */
final class Pistols {
    private final Settings s;
    private final ServerPlayer runner, hunter, partner;

    Pistols(Settings scenario, ServerPlayer partner) {
        this.s = scenario;
        this.runner = s.runner;
        this.hunter = s.hunter;
        this.partner = partner;
    }

    void glock() {
        archive("third-round");
        s.expected.clear();
        s.expected.addAll(Setting.preset(Preset.STANDARD));
        s.after(2, "One runner and two hunters", () -> s.command(partner, "join hunter"));
        s.after(8, "Three different kit preferences", () -> {
            s.command(runner, "kit assault");
            s.command(hunter, "kit support");
            s.command(partner, "kit scout");
        });
        s.click("settings");
        s.click("settings.presets");
        s.click("settings.preset.standard");
        s.edit(LEAD, 0);
        s.edit(EXTRA_LEAD, 0);
        s.click("settings.group.respawn");
        s.edit(RESPAWN, 2);
        s.edit(SHIELD, 1);
        toggle(HUNTER_DROP, 1);
        s.click("settings.group.economy");
        s.edit(START, 200);
        s.click("settings.group.supply");
        toggle(LOADOUT, 1);
        s.settingsShot("31-glock-settings");
        saveAndStart("32-glock-lobby", "glock_17", "9mm", 16);
        s.ui("Glock HUD", () -> s.capture("33-glock-hud"));
        s.ui("Open shop", s::open);
        s.click("gun");
        s.screenshot("34-glock-lock");
        s.ui("Close shop", () -> s.mc.screen.onClose());
        s.after(4, "Try buying primary with enough CP", () -> s.command(runner, "buy m4a1"));
        s.after(6, "Pistol-only lock denies M4A1", () -> {
            check(s.view(runner).cp() == 200 && !owns(runner, "m4a1"), "Purchased locked primary");
            s.command(runner, "buy 9mm");
        });
        s.after(6, "Buy 30 rounds of 9mm for 12 CP", () -> {
            check(s.view(runner).cp() == 188, "Glock ammo price");
            ammo(runner, "9mm", 90);
            partner.teleportTo(runner.getX() + 9, runner.getY(), runner.getZ());
            hunter.teleportTo(runner.serverLevel(), runner.getX(), runner.getY(), runner.getZ() + 3, 180, 10);
            var operator = IGunOperator.fromLivingEntity(hunter);
            operator.draw(hunter::getMainHandItem);
            operator.aim(true);
        });
        s.after(40, "Shoot Glock 17 from three blocks", () -> {
            var shot = IGunOperator.fromLivingEntity(hunter).shoot(() -> 10f, () -> 180f);
            check(shot == ShootResult.SUCCESS, "Glock shot: " + shot);
        });
        s.after(8, "Glock impact, one round consumed, scout loses gun", () -> {
            log("Glock 17 impact=" + (100 - runner.getHealth()) + " HP");
            check(runner.getHealth() < 100 && runner.getHealth() > 0, "Glock missed");
            pistol(hunter, "glock_17", 15);
            partner.getInventory().removeItemNoUpdate(partner.getInventory().selected);
            check(!owns(partner, "glock_17"), "Gun still present");
            s.command(partner, "rescue");
        });
        s.after(8, "Scout gets Glock replacement, support dies with drops", () -> {
            pistol(partner, "glock_17", 16);
            check(s.view(partner).rescue() > 0, "No replacement cooldown");
            hunter.teleportTo(runner.getX() + 42, runner.getY(), runner.getZ());
            hunter.hurt(hunter.damageSources().playerAttack(runner), 500);
        });
        s.after(4, "Hunter lost original Glock", () ->
                check(s.view(hunter).respawn() > 0 && !owns(hunter, "glock_17"), "Missing drop"));
        s.until("Support returns", () -> s.view(hunter).respawn() == 0 && !hunter.isSpectator());
        s.after(3, "Glock and 30 rounds on respawn", () -> {
            pistol(hunter, "glock_17", 16);
            ammo(hunter, "9mm", 30);
            s.command(runner, "stop");
        });
        s.until("Glock round settled", () -> s.phase("end"));
        s.ui("Open results", s::open);
        s.after(4, "Prepare M1911 round", this::m1911);
    }

    private void m1911() {
        archive("fourth-round");
        s.click("settings");
        s.click("settings.group.supply");
        toggle(LOADOUT, 2);
        s.edit(PISTOL_TIME, 0);
        s.settingsShot("35-m1911-settings");
        saveAndStart("36-m1911-lobby", "m1911", "45acp", 6);
        s.ui("M1911 HUD", () -> s.capture("37-m1911-hud"));
        s.ui("Open ammo shop", s::open);
        s.screenshot("38-m1911-ammo");
        s.ui("Close shop", () -> s.mc.screen.onClose());
        s.after(4, "Order .45 ACP", () -> s.command(runner, "buy 45acp"));
        s.after(6, "14 rounds for 8 CP, then exhaust all ammunition", () -> {
            check(s.view(runner).cp() == 192, "M1911 ammo price");
            ammo(runner, "45acp", 74);
            ItemStack weapon = runner.getMainHandItem();
            var gun = (IGun)weapon.getItem();
            gun.setCurrentAmmoCount(weapon, 0);
            gun.setBulletInBarrel(weapon, false);
            runner.getInventory().items.stream().filter(stack -> stack.getItem() instanceof IAmmo)
                    .forEach(stack -> stack.setCount(0));
            s.command(runner, "rescue");
        });
        s.after(6, "Emergency .45 ACP and cooldown", () -> {
            ammo(runner, "45acp", 15);
            check(s.view(runner).rescue() > 0, "Emergency ammo cooldown");
            s.command(runner, "buy m4a1");
        });
        s.after(6, "Zero lock allows M4A1 for 115 CP", () -> {
            check(s.view(runner).cp() == 77 && owns(runner, "m4a1"), "Primary purchase failed");
            s.command(runner, "stop");
        });
        s.until("M1911 round settled", () -> s.phase("end"));
        s.after(5, "Final health, inventory and disk configuration", () -> {
            for (var p : List.of(runner, hunter, partner)) {
                check(p.getMaxHealth() == 20 && !owns(p, "m1911") && !owns(p, "m4a1"), "Leaked equipment");
            }
            s.checkFile();
        });
    }

    private void toggle(Setting setting, int value) {
        s.expected.set(setting.ordinal(), value);
        s.ui("Cycle " + setting.key + " to " + value, () -> {
            String label = I18n.get("taczmanhunt.ui.rule." + setting.key);
            for (int i = 0; i < 4; i++) {
                if (s.mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .anyMatch(b -> b.getMessage().getString().equals(label))) break;
                if (!s.mc.screen.keyPressed(GLFW.GLFW_KEY_PAGE_DOWN, 0, 0)) break;
            }
            s.press(label);
        });
    }

    private void saveAndStart(String screen, String id, String caliber, int mag) {
        s.after(2, "Await fresh acknowledgement", () -> s.reply = null);
        s.click("settings.save");
        s.after(16, "Confirm " + id + " and new defaults on disk", () -> {
            check(s.reply != null && s.reply.saveStatus().equals("saved") && s.reply.settings().equals(s.expected),
                    "Unexpected pistol settings: " + s.reply);
            s.checkFile();
        });
        s.click("settings.back");
        s.after(4, "Hunters ready", () -> {
            s.command(hunter, "ready");
            s.command(partner, "ready");
        });
        s.click("ready");
        s.screenshot(screen);
        s.click("start");
        s.until(id + " live", () -> s.phase("live"));
        s.after(1, "Zero lead puts each player in a distinct space", () -> {
            log("Spawn runner=" + runner.blockPosition() + " hunter=" + hunter.blockPosition()
                    + " partner=" + partner.blockPosition());
            check(!runner.getBoundingBox().intersects(hunter.getBoundingBox())
                    && !runner.getBoundingBox().intersects(partner.getBoundingBox())
                    && !hunter.getBoundingBox().intersects(partner.getBoundingBox()), "Overlapping spawns");
        });
        s.after(4, "Equal " + id + ", no kit bonuses, equal 200 CP for all three", () -> {
            check(s.view(runner).kit().equals("assault") && s.view(hunter).kit().equals("support")
                    && s.view(partner).kit().equals("scout"), "Expected distinct kit preferences");
            check(s.view(runner).role().equals("runner") && s.view(hunter).role().equals("hunter")
                    && s.view(partner).role().equals("hunter"), "Expected one runner and two hunters");
            for (var p : List.of(runner, hunter, partner)) {
                pistol(p, id, mag);
                ammo(p, caliber, 60);
                check(s.view(p).cp() == 200 && p.getInventory().countItem(Items.ENDER_PEARL) == 0
                        && p.getInventory().countItem(Items.WATER_BUCKET) == 0
                        && p.getInventory().countItem(Items.GOLDEN_APPLE) == 0 && p.getOffhandItem().isEmpty(),
                        "Unfair kit: " + p.getGameProfile().getName());
                for (int slot = 0; slot < p.getInventory().getContainerSize(); slot++) {
                    check(ItemStack.matches(runner.getInventory().getItem(slot), p.getInventory().getItem(slot)),
                            "Mismatched slot " + slot + " on " + p.getGameProfile().getName());
                }
            }
            log(id + ": magazine " + mag + ", chamber 1, ammo 60 x tacz:" + caliber + ", wallet 200 CP");
        });
        s.after(50, "HUD after weapon draw", () -> check(s.phase("live"), "Match ended during draw"));
    }

    private static void pistol(ServerPlayer player, String id, int magazine) {
        var held = player.getMainHandItem();
        check(Arsenal.heldGun(held).equals(id) && held.getItem() instanceof IGun gun
                && gun.hasBulletInBarrel(held) && gun.getCurrentAmmoCount(held) == magazine,
                "Unexpected gun or loaded rounds: " + held);
    }

    private static boolean owns(ServerPlayer player, String id) {
        return player.getInventory().items.stream().anyMatch(stack -> Arsenal.heldGun(stack).equals(id));
    }

    private static void ammo(ServerPlayer player, String id, int expected) {
        int actual = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.getItem() instanceof IAmmo ammo) {
                check(ammo.getAmmoId(stack).toString().equals("tacz:" + id), "Wrong ammunition");
                actual += stack.getCount();
            }
        }
        check(actual == expected, id + " expected " + expected + " rounds, received " + actual);
    }

    private static void archive(String name) {
        try {
            Files.copy(Path.of("verified-settings.toml"), Path.of(name + ".toml"));
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
}
