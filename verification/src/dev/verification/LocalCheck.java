package dev.verification;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Separate, client-only test fixture. It never publishes the integrated server. */
@Mod(value = "manhunt_check", dist = Dist.CLIENT)
public final class LocalCheck {
    private final String mode = System.getProperty("manhunt.check", "");
    private volatile boolean started;
    private volatile String result;
    private int elapsed;
    private int exitDelay;
    private final boolean solo = mode.equals("SoloBots") || mode.equals("SoloTactics") || mode.equals("Terrain");
    private final SimulatedHunter bot = solo ? null : new SimulatedHunter();
    private Scenario scenario;

    interface Scenario {
        String tick() throws Exception;
    }

    public LocalCheck() {
        if (!mode.isEmpty() && Path.of("classes").toFile().isDirectory()) {
            NeoForge.EVENT_BUS.addListener(this::clientTick);
            NeoForge.EVENT_BUS.addListener(this::serverTick);
        }
    }

    private void clientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!started && mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
            started = true;
            var rules = new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0, null);
            var settings = new LevelSettings("Check", GameType.SURVIVAL, false, Difficulty.NORMAL, !solo,
                    rules, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("Check", settings, new WorldOptions(417L, false, false),
                    access -> access.registryOrThrow(Registries.WORLD_PRESET)
                            .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
        } else if (result != null && ++exitDelay == 20) {
            try {
                boolean pass = result.startsWith("PASS");
                Files.writeString(Path.of(pass ? "PASS.txt" : "FAIL.txt"), result);
                try (var shot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    shot.writeToFile(Path.of("game.png"));
                }
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            if (mc.level != null) mc.level.disconnect();
            mc.disconnect();
            mc.setScreen(new TitleScreen());
            mc.stop();
        }
    }

    private void serverTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (!started || result != null || server.isDedicatedServer() || server.getPlayerCount() == 0) return;
        try {
            elapsed++;
            if (bot != null) {
                if (elapsed == 40) bot.join(server);
                bot.tick();
            }
            if (elapsed == 90 && (solo || mode.equals("Match") || mode.equals("Signals") ||
                    mode.equals("Settings") || mode.equals("Dragon") || mode.equals("Market"))) {
                // The optional scenario is compiled only when both production mods are supplied.
                String name = mode.equals("Signals") ? "Match" : mode;
                scenario = Class.forName("dev.verification." + name).asSubclass(Scenario.class)
                        .getDeclaredConstructor(MinecraftServer.class, SimulatedHunter.class)
                        .newInstance(server, bot);
            }
            if (scenario != null) result = scenario.tick();
            if (elapsed == 90 && mode.equals("Smoke")) {
                if (server.getPlayerCount() != 2) throw new IllegalStateException("Expected 2 players");
                result = "PASS - Minecraft client and integrated server with one local and one simulated player.";
            }
        } catch (Throwable failure) {
            failure.printStackTrace();
            result = "FAIL - " + failure;
        }
    }
}
