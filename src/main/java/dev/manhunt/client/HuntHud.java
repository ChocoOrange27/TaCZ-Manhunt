package dev.manhunt.client;

import com.mojang.math.Axis;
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
        int enemyTracking = tracking(view, !runner);
        boolean exposed = (enemyTracking & 1) != 0;
        boolean located = (enemyTracking & 2) != 0;
        boolean active = view.phase().equals("live") && view.released();
        if (view.eliminated()) hint = tr("out");
        else if (view.respawn() > 0) hint = tr("respawn", view.respawn());
        else if (view.phase().equals("headstart")) hint = tr(view.released() ? "lead.runner" : "lead.hunter");
        else if (active && view.signals()) hint = view.target().isEmpty()
                ? tr("ping", tr(runner ? "hunter" : "runner"), view.nextPing()) : null;
        else if (view.protection() > 0) hint = tr("protection", view.protection());
        else if (exposed) hint = tr("expose", view.nextPing());
        else if (view.compass()) hint = tr("compass.hunter");
        else hint = tr(located ? "compass.runner" : "tracking.off");
        int tagY = 48;
        if (hint == null) {
            signal(g, f, mc.player, view);
            tagY = 73;
        } else {
            tag(g, f, hint, 33, WHITE);
        }
        if (active && view.signals() && view.protection() > 0) {
            tag(g, f, tr("protection", view.protection()), tagY, TEAL);
            tagY += 15;
        }
        if (active && runner && view.alertTier() > 0) {
            alert(g, f, view, tagY);
            tagY += 15;
        }
        if ((view.unlimited() || view.counter()) && !view.eliminated()) {
            tag(g, f, tr((view.counter() ? "counter." : "dragon.") + view.role()), tagY, color);
            tagY += 15;
        }
        if (active && view.compass() && (view.signals() || exposed || view.protection() > 0)) {
            tag(g, f, tr("compass.hunter"), tagY, GOLD);
            tagY += 15;
        }
        if (active && (located || exposed) && (view.signals() || view.compass() || exposed && located)) {
            tag(g, f, tr("tracking.threat", tr("settings.reverse." + enemyTracking)), tagY, MUTED);
            tagY += 15;
        }
        if (view.sprint() || view.decoy()) tag(g, f, tr(view.decoy() ? "decoy.armed" : "sprint"),
                tagY, color);
        g.pose().popPose();
    }

    private static void tag(GuiGraphics g, Font f, String text, int y, int color) {
        text = fit(f, text, g.guiWidth() / 2 - 18);
        g.fill(5, y, 15 + f.width(text), y + 13, 0xe80b141a);
        g.fill(5, y, 7, y + 13, color);
        g.drawString(f, text, 11, y + 3, color, false);
    }

    /** Proximity mode must never reveal bearing. The optional compass point is in world space. */
    private static void alert(GuiGraphics g, Font f, View view, int y) {
        int tier = view.alertTier();
        int tint = tier == 3 ? RED : tier == 2 ? GOLD : WHITE;
        int radius = Setting.ALERT_RADIUS.get(view.settings());
        String text;
        if (Setting.ALERT.get(view.settings()) == 2) {
            text = tr("alert." + tier);
            if (view.alertBearing() >= 0) text += "  " + tr("alert.point." + view.alertBearing());
            int low = (3 - tier) * radius / 3;
            int high = ((4 - tier) * radius + 2) / 3;
            text += "  " + tr("alert.distance", low, high);
        } else {
            text = tr("alert.within", radius);
            String band = tr("alert.band." + tier);
            if (f.width(text + " · " + band) <= g.guiWidth() / 2 - 34) text += " · " + band;
        }
        text = fit(f, text, g.guiWidth() / 2 - 34);
        g.fill(5, y, 32 + f.width(text), y + 13, 0xe80b141a);
        for (int i = 0; i < 3; i++)
            g.fill(9 + i * 5, y + 7 - 2 * i, 12 + i * 5, y + 10, i < tier ? tint : LINE);
        g.drawString(f, text, 27, y + 3, tint, false);
    }

    /** Only use the coarse last-known location. No client entity lookup or live target tracking. */
    private static void signal(GuiGraphics g, Font f, LocalPlayer player, View view) {
        boolean local = player.level().dimension().location().toString().equals(view.dimension());
        double dx = view.x() - player.getX(), dz = view.z() - player.getZ();
        int distance = (int) Math.round(Math.hypot(dx, dz));
        float angle = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-dx, dz)) - player.getYRot());
        int sector = Math.floorMod(Math.round(angle / 45f), 8);
        String course;
        if (!local) {
            course = tr("other", switch (view.dimension()) {
                case "minecraft:overworld" -> tr("overworld");
                case "minecraft:the_nether" -> tr("nether");
                case "minecraft:the_end" -> tr("end");
                default -> view.dimension();
            });
        } else {
            course = distance < 2 ? tr("near") : tr("bearing", tr("direction." + sector), distance);
        }
        String age = tr("ping.age", view.age());
        String name = tr("ping.name", view.target());
        String grid = "X " + view.x() + "   Z " + view.z();
        String refresh = tr("ping.refresh", view.nextPing());
        // Reserve the widest age up front so the panel doesn't jump when the seconds change.
        int header = f.width(name) + f.width(tr("ping.age",
                Setting.PING.get(view.settings()) + Setting.DELAY.get(view.settings()))) + 14;
        int w = Math.min(g.guiWidth() / 2 - 12, Math.max(Math.max(header, 128),
                Math.max(f.width(grid) + 10, f.width(course) + f.width(refresh) + 34)));
        int tint = local ? GOLD : MUTED;
        g.fill(5, 33, w + 5, 71, 0xe80b141a);
        g.fill(5, 33, 7, 71, tint);
        g.drawString(f, fit(f, name, w - f.width(age) - 14), 11, 36, tint, false);
        g.drawString(f, age, w - f.width(age), 36, MUTED, false);
        g.drawString(f, fit(f, course, w - f.width(refresh) - 33), 29, 48, WHITE, false);
        g.drawString(f, refresh, w - f.width(refresh), 48, MUTED, false);
        g.drawString(f, fit(f, grid, w - 10), 11, 60, WHITE, false);
        if (local && distance >= 2) {
            g.pose().pushPose();
            g.pose().translate(17, 52, 0);
            g.pose().mulPose(Axis.ZP.rotationDegrees(angle));
            for (int i = 0; i < 5; i++) g.fill(-i - 1, i - 6, i + 1, i - 5, GOLD);
            g.fill(-1, -2, 1, 5, GOLD);
            g.pose().popPose();
        } else {
            g.fill(13, 48, 21, 56, tint);
            g.fill(14, 49, 20, 55, INK);
            if (local) g.fill(16, 51, 18, 53, GOLD);
        }
    }
}
