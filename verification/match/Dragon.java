package dev.verification;

import com.electronwill.nightconfig.toml.TomlParser;
import dev.manhunt.Setting;
import dev.manhunt.View;
import dev.manhunt.Wire;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import static dev.manhunt.Setting.*;

/** Tests killer attribution, then crosses to the End to defeat the world's dragon in an isolated save. */
final class Dragon extends PanelScenario {
    private volatile View client, reply;
    private EnderDragon dragon;
    private ServerPlayer credited;
    private int releaseTick;

    Dragon(MinecraftServer server, SimulatedHunter bot) {
        super(server, bot);
        NeoForge.EVENT_BUS.addListener(this::observeDeath);
        configure();
        timedChecks();
        dragonKills();
        rematch();
    }

    private void configure() {
        after(1, "Default match is still timed", () -> {
            check(view(runner).duration() == 1200 && !view(runner).unlimited(), "Initial timer");
            command(hunter, "join hunter");
        });
        ui("B opens lobby", () -> {
            var previous = Wire.receiver;
            Wire.receiver = state -> {
                previous.accept(state);
                client = state;
                if (!state.saveStatus().isEmpty()) reply = state;
            };
            open();
        });
        click("runner");
        click("settings");
        click("rule." + DRAGON.key);
        ui("Reject 29 seconds in the editor", () -> {
            field(DURATION).setValue("29");
            check(!widget(Button.class, "settings.save").active, "Editor accepted 29s");
            field(DURATION).setValue("30");
            check(widget(Button.class, "settings.save").active, "Editor rejected 30s");
        });
        click("settings.unlimited");
        ui("Unlimited locks dragon victory", this::checkLocked);
        click("settings.timed");
        ui("Return to a valid finite duration and unlock dragon option", () -> {
            check(Integer.parseInt(field(DURATION).getValue()) >= 30 && widget(Button.class, "rule." + DRAGON.key).active,
                    "Could not re-enable timed mode");
            field(DURATION).setValue("0");
        });
        ui("Typed zero also locks dragon victory", () -> {
            checkLocked();
            field(LEAD).setValue("4");
        });
        click("settings.group.supply");
        ui("Pick Glock 17 and six-second primary lock", () -> {
            // The final two supply controls may be on a separate page on small screens.
            while (mc.screen.keyPressed(GLFW.GLFW_KEY_PAGE_DOWN, 0, 0)) { }
            press(I18n.get("taczmanhunt.ui.rule." + LOADOUT.key));
            field(PISTOL_TIME).setValue("6");
        });
        click("settings.group.match");
        ui("Capture unlimited match controls", () -> {
            checkLocked();
            capture("39-dragon-settings");
        });
        click("settings.save");
        until("Server acknowledges save", () -> reply != null);
        after(12, "Both roles and the TOML receive unlimited + dragon victory", () -> {
            check(reply.saveStatus().equals("saved") && reply.unlimited() && DRAGON.get(reply.settings()) == 1,
                    "Unexpected save reply");
            check(view(hunter).settings().equals(reply.settings()) && view(runner).settings().equals(reply.settings()),
                    "Settings mismatch");
            checkFile();
        });
        click("settings.back");
        invalid(DURATION, 1);
        invalid(DRAGON, 0);
        after(2, "Hunter ready", () -> command(hunter, "ready"));
        click("ready");
        screenshot("40-dragon-lobby");
        click("start");
    }

    private void invalid(Setting key, int value) {
        ui("Submit invalid " + key.key + "=" + value + " directly", () -> {
            var draft = new ArrayList<>(client.settings());
            draft.set(key.ordinal(), value);
            reply = null;
            Wire.saveSettings(client.revision(), draft);
        });
        after(16, "Server rejects invalid " + key.key, () -> {
            check(reply != null && reply.saveStatus().equals("error"), "Invalid save was not rejected");
            check(view(runner).unlimited() && DRAGON.get(view(runner).settings()) == 1, "Invalid save changed rules");
        });
    }

    private void timedChecks() {
        until("Four-second lead counts down", () -> phase("headstart") && view(runner).seconds() == 2);
        after(1, "Hunter waiting, chase time zero", () ->
                check(hunter.isSpectator() && view(runner).chaseElapsed() == 0, "Bad lead state"));
        until("Release starts count-up at zero", () -> phase("live") && view(runner).seconds() == 0);
        after(1, "No permanent pistol lock and no early unlock", () -> {
            releaseTick = server.getTickCount();
            View state = view(runner);
            check(!hunter.isSpectator() && state.unlimited() && !state.pistolsOnly()
                    && state.offers().stream().noneMatch(o -> o.category().equals("gun")), "Pistol lock");
        });
        ui("Open shop", this::open);
        click("gun");
        screenshot("41-dragon-lock");
        until("Six seconds unlock primary weapons", () -> client.chaseElapsed() == 6
                && client.offers().stream().anyMatch(o -> o.key().equals("m4a1")));
        screenshot("42-dragon-unlock");
        ui("Close shop", () -> mc.screen.onClose());
        until("Advance past the shortest timed game", () -> client.chaseElapsed() >= 31);
        after(2, "31 seconds of live server ticks, no timeout, both players receive 6 CP", () -> {
            check(phase("live") && server.getTickCount() - releaseTick >= 619, "Early timeout or skipped ticks");
            check(client.seconds() == client.chaseElapsed() && client.cp() == 86 && view(hunter).cp() == 86,
                    "Elapsed time or income");
        });
    }

    private void dragonKills() {
        after(2, "Hunter kills a summoned dragon", () -> {
            summon();
            kill(hunter);
        });
        after(6, "Hunter kill does not end the match, move runner to the End", () -> {
            check(phase("live") && view(runner).winner().isEmpty(), "Wrong team credited");
            var end = server.getLevel(Level.END);
            check(end != null && end.getDragonFight() != null, "Missing End fight");
            // Skip the expedition. Give the real player stable footing near the island center.
            for (int x = -2; x <= 2; x++) for (int z = 22; z <= 26; z++)
                end.setBlockAndUpdate(new BlockPos(x, 87, z), Blocks.OBSIDIAN.defaultBlockState());
            runner.teleportTo(end, 0.5, 88, 24.5, 180, -35);
        });
        until("Vanilla End fight spawns its own dragon", () -> {
            var end = runner.serverLevel();
            if (end.dimension() != Level.END || end.getDragonFight() == null) return false;
            var id = end.getDragonFight().getDragonUUID();
            if (id == null || !(end.getEntity(id) instanceof EnderDragon boss)) return false;
            dragon = boss;
            return true;
        });
        after(235, "Runner remains active across dimensions", () -> {
            check(phase("live") && hunter.level() == server.overworld() && runner.level().dimension() == Level.END
                    && runner.getMaxHealth() == 100 && dragon.isAlive(), "Lost match state on transfer");
            runner.lookAt(Anchor.EYES, dragon.position());
        });
        ui("Capture count-up HUD in the End", () -> {
            check(mc.screen == null && client.unlimited(), "Unexpected HUD");
            capture("43-dragon-hud");
        });
        after(2, "Runner gets lethal damage credit on the End fight dragon", () -> kill(runner));
        until("Runner victory reaches client", () -> client.phase().equals("end") && client.winner().equals("runner"));
        after(30, "Server settles the dragon victory and restores the runner to the overworld", () -> {
            check(view(hunter).winner().equals("runner") && runner.level() == server.overworld()
                            && runner.getMaxHealth() == 20 && hunter.getMaxHealth() == 20,
                    "Dragon win did not restore players");
        });
        ui("Reopen results if the dimension transition closed the panel", this::open);
        screenshot("44-dragon-victory");
    }

    private void rematch() {
        after(2, "Rematch with saved unlimited rules", () -> command(hunter, "ready"));
        click("ready");
        click("start");
        until("Chase time resets on rematch", () -> phase("live") && view(runner).seconds() == 0);
        after(6, "Hunter defeats the last runner", () -> {
            check(view(runner).unlimited(), "Rematch lost the setting");
            runner.hurt(runner.damageSources().playerAttack(hunter), 500);
        });
        until("Elimination still wins for hunters", () -> client.phase().equals("end") && client.winner().equals("hunter"));
        after(4, "Verify saved rules after both rounds", this::checkFile);
    }

    private void summon() {
        check(dragon == null, "Previous test dragon still present");
        var level = runner.serverLevel();
        dragon = new EnderDragon(EntityType.ENDER_DRAGON, level);
        dragon.setNoAi(true);
        var forward = runner.getLookAngle().scale(24);
        dragon.moveTo(runner.getX() + forward.x, runner.getY() + 5, runner.getZ() + forward.z,
                runner.getYRot() + 50, 0);
        check(level.addFreshEntity(dragon), "Failed to summon dragon");
    }

    private void kill(ServerPlayer player) {
        credited = null;
        try {
            // Go through vanilla hurt and the real NeoForge event bus, not the match's victory methods.
            dragon.hurt(dragon.head, player.damageSources().playerAttack(player), 500);
            check(credited == player, "No matching dragon LivingDeathEvent");
        } finally {
            if (player == hunter) dragon.discard();
            dragon = null;
        }
    }

    private void observeDeath(LivingDeathEvent event) {
        if (event.getEntity() == dragon && event.getSource().getEntity() instanceof ServerPlayer player)
            credited = player;
    }

    private void checkLocked() {
        check(field(DURATION).getValue().equals("0") && !widget(Button.class, "rule." + DRAGON.key).active,
                "Dragon toggle must be locked at zero duration");
    }

    private EditBox field(Setting setting) { return widget(EditBox.class, "rule." + setting.key); }

    private <T extends AbstractWidget> T widget(Class<T> type, String key) {
        String label = I18n.get("taczmanhunt.ui." + key);
        return mc.screen.children().stream().filter(type::isInstance).map(type::cast)
                .filter(w -> w.getMessage().getString().equals(label)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing widget: " + key));
    }

    private void checkFile() {
        Path config = Path.of("config", "taczmanhunt-server.toml");
        try (var reader = Files.newBufferedReader(config)) {
            var saved = new TomlParser().parse(reader);
            check(Integer.valueOf(0).equals(saved.get(DURATION.key)) && Boolean.TRUE.equals(saved.get(DRAGON.key))
                    && Integer.valueOf(4).equals(saved.get(LEAD.key)) && Integer.valueOf(1).equals(saved.get(LOADOUT.key))
                    && Integer.valueOf(6).equals(saved.get(PISTOL_TIME.key)), "Persisted rules differ from draft");
            Files.writeString(Path.of("verified-settings.toml"), Files.readString(config));
        } catch (IOException ex) { throw new UncheckedIOException(ex); }
    }
}
