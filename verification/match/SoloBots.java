package dev.verification;

import dev.manhunt.Arsenal;
import dev.manhunt.HuntBot;
import dev.manhunt.Setting;
import dev.manhunt.View;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;

import static dev.manhunt.Setting.*;

/** One local survival player. No cheats, commands, other connections or simulated players. */
final class SoloBots extends PanelScenario {
    private final ServerPlayer host;
    private final Map<String, GlobalPos> samples = new HashMap<>();
    private String first;
    private ListTag inventory;
    private float hp;

    SoloBots(MinecraftServer server, SimulatedHunter unused) {
        super(server, unused);
        host = runner; // The test profile is called CheckRunner, but joins as a hunter.
        after(1, "Single-player owner has panel access without commands", () -> {
            check(unused == null && hunter == null && server.getPlayerCount() == 1 && !server.isPublished(),
                    "Unexpected guest or LAN publication");
            check(server.isSingleplayerOwner(host.getGameProfile()) && !server.getWorldData().isAllowCommands()
                    && !host.createCommandSourceStack().hasPermission(2) && view(host).admin(), "Owner permissions");
            check(view(host).members().isEmpty() && BOTS.get(view(host).settings()) == 0, "Expected empty lobby");
            inventory = host.getInventory().save(new ListTag());
            hp = host.getHealth();
        });
        configure();
        play();
        stop();
    }

    private void configure() {
        ui("Open B panel", this::open);
        click("hunter");
        click("settings");
        edit(LEAD, 0);
        click("settings.group.combat");
        edit(DAMAGE, 10);
        click("settings.group.tracking");
        click("rule." + SIGNALS.key);
        click("rule." + COMPASS.key);
        edit(COMPASS_INTERVAL, 15);
        click("settings.group.supply");
        ui("Choose Glock on the supply page", () -> {
            String label = I18n.get("taczmanhunt.ui.rule." + LOADOUT.key);
            for (int page = 0; page < 4; page++) {
                if (mc.screen.children().stream().anyMatch(w -> w instanceof Button b
                        && b.getMessage().getString().equals(label))) break;
                if (!mc.screen.keyPressed(GLFW.GLFW_KEY_PAGE_DOWN, 0, 0)) break;
            }
            press(label);
        });
        click("settings.group.bots");
        click("rule." + BOTS.key);
        edit(BOT_RUNNERS, 2);
        ui("Capture solo settings", () -> capture("01-solo-settings"));
        click("settings.save");
        until("One teammate and two runner bots ready in the lobby", () -> {
            var v = view(host);
            return v.members().size() == 4 && v.role().equals("hunter") && v.members().stream()
                    .filter(m -> m.bot() && m.ready() && m.online()).count() == 3
                    && v.members().stream().filter(m -> m.bot() && m.role().equals("runner")).count() == 2
                    && COMPASS.get(v.settings()) == 1 && SIGNALS.get(v.settings()) == 0
                    && LOADOUT.get(v.settings()) == 1 && LEAD.get(v.settings()) == 0;
        });
        click("settings.back");
        click("ready");
        until("All ready, only one actual connection", () -> server.getPlayerCount() == 1
                && view(host).members().stream().allMatch(View.Member::ready));
        screenshot("02-solo-lobby");
        click("start");
    }

    private void edit(Setting rule, int value) {
        ui("Edit " + rule.key + " = " + value, () -> {
            String label = I18n.get("taczmanhunt.ui.rule." + rule.key);
            var field = mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                    .filter(box -> box.getMessage().getString().equals(label)).findFirst().orElseThrow();
            field.setValue(Integer.toString(value));
            check(field.getValue().equals(Integer.toString(value)), "Input rejected " + label);
        });
    }

    private void play() {
        until("Owner started a live match from B", () -> phase("live") && !host.isSpectator());
        after(1, "Four Glock loadouts, 100 max HP and two distinct runner samples", () -> {
            check(server.getPlayerCount() == 1 && host.getMaxHealth() == 100
                    && Arsenal.heldGun(host.getMainHandItem()).equals("glock_17"), "Owner loadout");
            int count = 0;
            for (var entity : server.overworld().getAllEntities()) {
                if (!(entity instanceof HuntBot actor) || actor.isRemoved()) continue;
                count++;
                check(actor.getMaxHealth() == 100 && Arsenal.heldGun(actor.getMainHandItem()).equals("glock_17"),
                        "Bot loadout " + actor.getName().getString());
                if (actor.runner()) samples.put(actor.getName().getString(), GlobalPos.of(actor.level().dimension(),
                        new BlockPos(actor.getBlockX(), 64, actor.getBlockZ())));
            }
            check(count == 3 && samples.values().stream().distinct().count() == 2, "Unexpected actors " + samples);
            first = target(host.getOffhandItem());
            check(view(host).target().isEmpty(), "Signal enabled in compass-only match");
            log("Spawn samples " + samples + ", initial target " + first);
        });
        ui("All three gunmen tracked on the client, compass matches the server", () -> {
            int count = 0;
            for (var entity : mc.level.entitiesForRendering()) {
                if (entity instanceof HuntBot actor && actor.isAlive()
                        && Arsenal.heldGun(actor.getMainHandItem()).equals("glock_17")) count++;
            }
            check(count == 3 && first.equals(target(mc.player.getOffhandItem())), "Client actors or compass");
            capture("03-solo-live");
        });
        ui("Use the bound offhand compass", () -> mc.gameMode.useItem(mc.player, InteractionHand.OFF_HAND));
        after(5, "Server switched to the other runner's sampled position", () -> {
            String second = target(host.getOffhandItem());
            check(!first.equals(second), "Compass did not cycle");
            log("Switched to " + second);
        });
        ui("Second tracked bot synchronized to the client", () -> {
            check(!first.equals(target(mc.player.getOffhandItem())), "Client kept stale target");
            capture("04-solo-compass");
        });
    }

    private String target(ItemStack compass) {
        var tracker = compass.get(DataComponents.LODESTONE_TRACKER);
        check(compass.is(Items.COMPASS) && tracker != null, "Missing compass");
        String label = compass.getHoverName().getString();
        String name = samples.keySet().stream().filter(label::contains).findFirst().orElseThrow();
        check(samples.get(name).equals(tracker.target().orElse(null)), "Incorrect position " + label + " " + tracker);
        return name;
    }

    private void stop() {
        ui("Reopen B panel", this::open);
        click("team");
        screenshot("05-solo-team");
        click("stop");
        click("confirm");
        until("Owner stopped the match without OP", () -> phase("end") && view(host).winner().equals("draw"));
        after(3, "No surviving bot, restored HP, inventory and game mode", () -> {
            for (var entity : server.overworld().getAllEntities())
                check(!(entity instanceof HuntBot), "Bot survived settlement");
            check(host.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && host.getHealth() == hp
                    && host.getMaxHealth() == 20 && inventory.equals(host.getInventory().save(new ListTag()))
                    && server.getPlayerCount() == 1 && !server.getWorldData().isAllowCommands(), "Restore failed");
        });
        ui("No client-side bots or bound compass remain", () -> {
            for (var entity : mc.level.entitiesForRendering())
                check(!(entity instanceof HuntBot), "Client retained a bot");
            check(mc.player.getMaxHealth() == 20 && !mc.player.getOffhandItem().is(Items.COMPASS), "Client restore");
        });
        screenshot("06-solo-results");
    }
}
