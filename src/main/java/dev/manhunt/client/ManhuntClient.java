package dev.manhunt.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.tacz.guns.api.item.IGun;
import dev.manhunt.View;
import dev.manhunt.Wire;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ToastAddEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

@Mod(value = "taczmanhunt", dist = Dist.CLIENT)
public final class ManhuntClient {
    private static KeyMapping open;
    private static View state;
    private static boolean worldReady;

    public ManhuntClient(IEventBus modBus) {
        Wire.receiver = ManhuntClient::accept;
        modBus.addListener(BotRenderer::register);
        modBus.addListener(ManhuntClient::keys);
        modBus.addListener(ManhuntClient::layers);
        NeoForge.EVENT_BUS.addListener(ManhuntClient::tick);
        NeoForge.EVENT_BUS.addListener(ManhuntClient::logout);
        NeoForge.EVENT_BUS.addListener(ManhuntClient::toast);
        NeoForge.EVENT_BUS.addListener(ManhuntClient::chat);
        NeoForge.EVENT_BUS.addListener(ManhuntClient::bossBar);
    }

    private static void keys(RegisterKeyMappingsEvent event) {
        open = new KeyMapping("key.taczmanhunt.open", KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, "key.categories.taczmanhunt");
        event.register(open);
    }

    static boolean matches(int key, int scan) {
        return open.matches(key, scan);
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!worldReady && state != null && mc.player != null && mc.level != null
                && mc.screen == null && mc.getOverlay() == null && !mc.isLocalServer()) {
            worldReady = true;
            Wire.send("world_ready");
        }
        while (open.consumeClick()) {
            if (mc.player != null && mc.screen == null) Wire.send("open");
        }
    }

    private static void accept(View view) {
        Minecraft mc = Minecraft.getInstance();
        state = view;
        if (mc.screen instanceof SettingsScreen settings) {
            settings.refresh(view);
        } else if (mc.screen instanceof FieldScreen screen) {
            screen.refresh(view);
        } else if (view.open() && mc.screen == null && mc.player != null) {
            mc.setScreen(new FieldScreen(view));
        }
    }

    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        state = null;
        worldReady = false;
    }

    static boolean playing(View view) {
        return view.phase().equals("headstart") || view.phase().equals("live");
    }

    private static boolean participant() {
        return state != null && playing(state) && !state.role().equals("none");
    }

    // Starter inventory can queue several recipe and advancement popups over the shop.
    // Only skip this initial burst. Progress, chat, and unrelated notifications are untouched.
    private static void toast(ToastAddEvent event) {
        if (!participant()) return;
        if (state.elapsed() < 5 && (event.getToast() instanceof RecipeToast || event.getToast() instanceof AdvancementToast)) {
            event.setCanceled(true);
        }
    }

    // NeoForge posts this only for the passive chat overlay, never the open chat screen.
    private static void chat(CustomizeGuiOverlayEvent.Chat event) {
        if (!participant()) return;
        var gui = Minecraft.getInstance().gui;
        int reserved = Math.max(gui.leftHeight, gui.rightHeight) - 6;
        event.setPosY(Math.min(event.getPosY(), event.getGuiGraphics().guiHeight() - reserved));
    }

    private static int bossBottom;

    // Boss bars are centered. Measure the last one rendered before laying out the chase clock.
    private static void bossBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        bossBottom = Math.max(bossBottom, event.getY() + 5);
    }

    private static void layers(RegisterGuiLayersEvent event) {
        event.wrapLayer(VanillaGuiLayers.FOOD_LEVEL, original -> (g, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (participant() && mc.player != null && mc.getCameraEntity() == mc.player &&
                    g.guiWidth() < 404 && mc.player.getMainHandItem().getItem() instanceof IGun) {
                // Leave room for the TaCZ ammo counter; keep air and mount health stacked too.
                mc.gui.rightHeight = Math.max(mc.gui.rightHeight, 56);
            }
            original.render(g, delta);
        });
        event.wrapLayer(VanillaGuiLayers.PLAYER_HEALTH, original -> (g, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (participant() && mc.player != null && mc.getCameraEntity() == mc.player &&
                    mc.gameMode != null && mc.gameMode.canHurtPlayer()) {
                HuntHud.health(mc, g);
            } else {
                original.render(g, delta);
            }
        });
        event.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, ResourceLocation.fromNamespaceAndPath("taczmanhunt", "hunt"),
                (g, delta) -> {
                    int reserved = bossBottom;
                    bossBottom = 0;
                    Minecraft mc = Minecraft.getInstance();
                    if (participant() && mc.player != null && !mc.options.hideGui &&
                            !mc.gui.getDebugOverlay().showDebugScreen() && !(mc.screen instanceof FieldScreen) &&
                            !(mc.screen instanceof SettingsScreen)) {
                        HuntHud.draw(mc, g, state, open.getTranslatedKeyMessage().getString(), reserved);
                    }
                });
    }
}
