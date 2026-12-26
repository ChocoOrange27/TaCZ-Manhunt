package dev.manhunt.client;

import dev.manhunt.Setting;
import dev.manhunt.View;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;

import static dev.manhunt.client.FieldKit.*;

final class HuntHud {
    private HuntHud() {}

    static void health(Minecraft mc, GuiGraphics g) {
        LocalPlayer player = mc.player;
        float ratio = Mth.clamp(player.getHealth() / Math.max(1, player.getMaxHealth()), 0, 1);
        int color = player.hasEffect(MobEffects.WITHER) ? 0xffc1abff :
                player.hasEffect(MobEffects.POISON) ? 0xffb8db60 :
                ratio <= .25f ? RED : ratio <= .5f ? GOLD : TEAL;
        int x = g.guiWidth() / 2 - 91;
        int y = g.guiHeight() - mc.gui.leftHeight - 5;
        mc.gui.leftHeight += 15; // reserve room above the bar for vanilla armor
        g.fill(x, y, x + 81, y + 14, player.hurtTime > 5 ? 0xdd6f2526 : 0xc90b141a);
        g.drawString(mc.font, Mth.ceil(player.getHealth()) + " HP", x + 2, y + 1, WHITE, false);
        int shield = Mth.ceil(player.getAbsorptionAmount());
        if (shield > 0) {
            String bonus = "+" + shield;
            g.drawString(mc.font, bonus, x + 79 - mc.font.width(bonus), y + 1, GOLD, false);
        }
        g.fill(x + 1, y + 10, x + 80, y + 13, LINE);
        g.fill(x + 1, y + 10, x + 1 + Mth.ceil(79 * ratio), y + 13, color);
        for (int i = 1; i < 10; i++) g.fill(x + i * 8, y + 10, x + i * 8 + 1, y + 13, INK);
    }

    static void draw(Minecraft mc, GuiGraphics g, View view, String key, int bossBottom) {
        Font f = mc.font;
        int color = view.role().equals("runner") ? TEAL : RED;
        String role = tr(view.role());
        boolean runner = view.role().equals("runner");
        int lives = (runner ? Setting.RUNNER_LIVES : Setting.HUNTER_LIVES).get(view.settings());
        if (lives > 0) role += " x" + Math.max(0, lives - view.deaths());
        String timer = matchClock(view);
        String cp = view.cp() + " CP";
        int w = Math.max(95, f.width(role) + f.width(timer) + 17);
        // The vanilla bar spans 182 pixels. Leave its full height clear on small screens.
        g.pose().pushPose();
        if (g.guiWidth() / 2 - 91 < w + 10) g.pose().translate(0, bossBottom, 0);
        g.fill(5, 5, w + 5, 31, 0xc90b141a);
        g.fill(5, 5, 7, 31, color);
        g.drawString(f, role, 11, 8, color, false);
        g.drawString(f, timer, w - f.width(timer), 8, WHITE, false);
        g.drawString(f, cp, 11, 20, GOLD, false);
        String action = fit(f, "[" + key + "] " + tr("shop"), w - f.width(cp) - 16);
        g.drawString(f, action, w - f.width(action), 20, MUTED, false);

        String hint;
        boolean signals = Setting.SIGNALS.get(view.settings()) == 1;
        boolean compass = Setting.COMPASS.get(view.settings()) == 1;
        if (view.eliminated()) hint = tr("out");
        else if (view.respawn() > 0) hint = tr("respawn", view.respawn());
        else if (view.phase().equals("headstart")) hint = tr("lead." + view.role());
        else if (view.protection() > 0) hint = tr("protection", view.protection());
        else if (!signals) hint = compass ? tr("compass." + view.role()) : tr("tracking.off");
        else if (runner) hint = tr("expose", view.nextPing());
        else if (view.target().isEmpty()) hint = tr("ping", view.nextPing());
        else hint = signal(mc.player, view);
        hint = fit(f, hint, g.guiWidth() / 2 - 12);
        g.fill(5, 33, 14 + f.width(hint), 46, 0xc90b141a);
        g.drawString(f, hint, 10, 36, WHITE, false);
        boolean showCompass = signals && compass && !view.eliminated() && view.phase().equals("live") && view.respawn() == 0;
        int tagY = 48;
        if (view.unlimited() && view.phase().equals("live") && !view.eliminated()) {
            tag(g, f, tr("dragon." + view.role()), tagY, color);
            tagY += 15;
        }
        if (showCompass) {
            tag(g, f, tr("compass." + view.role()), tagY, GOLD);
            tagY += 15;
        }
        if (view.sprint() || view.decoy()) tag(g, f, tr(view.decoy() ? "decoy.armed" : "sprint"),
                tagY, color);
        g.pose().popPose();
    }

    private static void tag(GuiGraphics g, Font f, String text, int y, int color) {
        g.fill(5, y, 15 + f.width(text), y + 13, 0xe80b141a);
        g.fill(5, y, 7, y + 13, color);
        g.drawString(f, text, 11, y + 3, color, false);
    }

    /** Only use the coarse last-known location. No client entity lookup or live target tracking. */
    private static String signal(LocalPlayer player, View view) {
        if (!player.level().dimension().location().toString().equals(view.dimension())) {
            return tr("other", switch (view.dimension()) {
                case "minecraft:overworld" -> tr("overworld");
                case "minecraft:the_nether" -> tr("nether");
                case "minecraft:the_end" -> tr("end");
                default -> view.dimension();
            });
        }
        double dx = view.x() - player.getX(), dz = view.z() - player.getZ();
        int distance = (int) Math.round(Math.hypot(dx, dz) / 10) * 10;
        if (distance < 20) return tr("near", view.age());
        double angle = Math.toDegrees(Math.atan2(-dx, dz)) - player.getYRot();
        int sector = Math.floorMod((int) Math.round(angle / 45), 8);
        return tr("bearing", tr("direction." + sector), distance, view.age());
    }
}
