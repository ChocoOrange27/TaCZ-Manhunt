package dev.manhunt.client;

import dev.manhunt.Setting;
import dev.manhunt.View;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.time.Duration;

/** Shared palette, text fitting and keyboard/narrator-friendly controls. */
final class FieldKit {
    static final int INK = 0xff0b141a, PANEL = 0xff12212a, TILE = 0xff1c313b, LINE = 0xff34505c;
    static final int WHITE = 0xfff1f6ef, MUTED = 0xffa0bac0, TEAL = 0xff62e7bf;
    static final int GOLD = 0xffffc566, RED = 0xffff876f, DIM = 0xff79929a;

    private FieldKit() {}

    static String tr(String key, Object... args) {
        return I18n.get("taczmanhunt.ui." + key, args);
    }

    static String loadoutName(int loadout) {
        return switch (loadout) {
            case 1 -> "Glock 17";
            case 2 -> "M1911";
            case 3 -> "M4A1";
            case 4 -> "MP5A5";
            case 5 -> "AK-47";
            default -> tr("kit.choice");
        };
    }

    static boolean pistol(int loadout) {
        return loadout == 1 || loadout == 2;
    }

    /** Tracking is configured by team, separately from who leaves first. */
    static int tracking(View view, boolean runner) {
        return runner ? Setting.REVERSE_TRACK.get(view.settings())
                : Setting.SIGNALS.get(view.settings()) + 2 * Setting.COMPASS.get(view.settings());
    }

    static String clock(int seconds) {
        int t = Math.max(0, seconds);
        int minutes = t / 60 % 60;
        String hours = t >= 3600 ? t / 3600 + ":" : "";
        return hours + (minutes < 10 ? "0" : "") + minutes + (t % 60 < 10 ? ":0" : ":") + t % 60;
    }

    static String matchClock(View view) {
        return view.unlimited() && view.phase().equals("live")
                ? "+" + clock(view.chaseElapsed()) : clock(view.seconds());
    }

    static String fit(Font font, String text, int width) {
        if (font.width(text) <= width) return text;
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("..."))) + "...";
    }

    static void reticle(GuiGraphics g, int x, int y, int ink) {
        g.renderOutline(x - 5, y - 5, 11, 11, ink);
        g.fill(x - 7, y, x - 2, y + 1, ink);
        g.fill(x + 3, y, x + 8, y + 1, ink);
        g.fill(x, y - 7, x + 1, y - 2, ink);
        g.fill(x, y + 3, x + 1, y + 8, ink);
        g.fill(x - 1, y - 1, x + 2, y + 2, ink);
    }

    static class Control extends Button {
        final Font font;
        int accent;
        boolean selected;
        String displayText;

        Control(Font font, int x, int y, int w, int h, String text, int accent, boolean selected, Runnable click) {
            super(x, y, w, h, Component.literal(text), b -> click.run(), DEFAULT_NARRATION);
            this.font = font;
            this.accent = accent;
            this.selected = selected;
            setTooltipDelay(Duration.ofMillis(550));
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float delta) {
            boolean hover = active && isHoveredOrFocused();
            boolean solid = active && selected;
            g.fill(getX(), getY(), getRight(), getBottom(), !active ? PANEL : solid ? accent : hover ? LINE : TILE);
            if (hover) g.renderOutline(getX(), getY(), width, height, solid ? WHITE : accent);
            String label = fit(font, displayText == null ? getMessage().getString() : displayText,
                    width - (width < 50 ? 4 : 6));
            g.drawString(font, label, getX() + (width - font.width(label)) / 2, getY() + (height - 8) / 2,
                    !active ? DIM : solid ? INK : accent, false);
        }
    }
}
