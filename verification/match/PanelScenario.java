package dev.verification;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

import com.mojang.blaze3d.platform.InputConstants;
import dev.manhunt.HuntServer;
import dev.manhunt.View;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.lwjgl.glfw.GLFW;

/** Runs on the integrated server thread. All real client interactions are queued on its render thread. */
abstract class PanelScenario implements LocalCheck.Scenario {
    final MinecraftServer server;
    final SimulatedHunter bot;
    final ServerPlayer runner;
    ServerPlayer hunter;
    final Minecraft mc = Minecraft.getInstance();
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private CompletableFuture<Void> render;
    private int wait;
    private record Step(int delay, String description, BooleanSupplier done) {}

    PanelScenario(MinecraftServer server, SimulatedHunter bot) {
        this.server = server;
        this.bot = bot;
        runner = server.getPlayerList().getPlayerByName("CheckRunner");
        hunter = server.getPlayerList().getPlayerByName("CheckHunter");
    }

    boolean phase(String phase) { return view(runner).phase().equals(phase); }
    View view(ServerPlayer player) { return HuntServer.get(server).view(player, false); }
    void command(ServerPlayer player, String action) {
        server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "mh " + action);
    }
    void open() {
        if (mc.screen == null) KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_B));
    }
    void click(String key) { ui("Click " + key, () -> press(I18n.get("taczmanhunt.ui." + key))); }
    void press(String prefix) {
        check(mc.screen != null, "Missing screen for " + prefix);
        var button = mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.active && b.getMessage().getString().startsWith(prefix))
                .findFirst().orElseThrow(() -> new AssertionError("No active button for " + prefix + " in "
                        + mc.screen.getClass().getSimpleName() + ": " + mc.screen.children().stream()
                        .filter(Button.class::isInstance).map(Button.class::cast)
                        .map(b -> b.getMessage().getString() + (b.active ? "" : " [disabled]")).toList()));
        button.onPress();
    }
    void screenshot(String name) {
        ui("Capture " + name, () -> {
            check(mc.screen != null && mc.screen.getClass().getSimpleName().equals("FieldScreen"), "Expected panel");
            capture(name);
        });
    }
    void capture(String name) {
        try (var shot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            shot.writeToFile(Path.of(name + ".png"));
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    void ui(String name, Runnable action) {
        steps.add(new Step(8, name, () -> {
            if (render == null) render = CompletableFuture.runAsync(action, mc);
            if (!render.isDone()) return false;
            render.join();
            render = null;
            return true;
        }));
    }
    void after(int delay, String name, Runnable action) {
        steps.add(new Step(delay, name, () -> { action.run(); return true; }));
    }
    void until(String name, BooleanSupplier condition) { steps.add(new Step(1, name, condition)); }
    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    static void log(String line) {
        try {
            Files.writeString(Path.of("steps.txt"), line + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    @Override
    public String tick() {
        Step step = steps.getFirst();
        if (++wait < step.delay()) return null;
        try {
            check(wait <= 1000, "Timeout");
            if (!step.done().getAsBoolean()) return null;
            log(server.getTickCount() + " OK " + step.description());
            wait = 0;
            steps.removeFirst();
            return steps.isEmpty() ? "PASS - integrated " + System.getProperty("manhunt.check") + " scenario. See steps.txt and *.png." : null;
        } catch (Throwable failure) {
            log("FAIL " + step.description() + " " + failure);
            if (runner != null) log("Runner: " + view(runner));
            if (hunter != null) log("Hunter: " + view(hunter));
            throw failure;
        }
    }
}
