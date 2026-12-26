package dev.manhunt.client;

import dev.manhunt.Setting;
import dev.manhunt.View;
import dev.manhunt.Wire;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.Comparator;
import java.util.List;

import static dev.manhunt.client.FieldKit.*;
import static dev.manhunt.client.ManhuntClient.playing;

/** One non-pausing screen. Buttons only issue requests; no predicted inventory or CP edits. */
final class FieldScreen extends Screen {
    private static final String[] KITS = {"assault", "scout", "support"};
    private static final String[] TABS = {"ammo", "gun", "gear", "sell", "team"};
    private View view;
    private int x, y, w, h, split;
    private int tab, page, pages, perPage, confirmTicks;
    private List<View.Offer> offers = List.of();

    FieldScreen(View view) {
        super(Component.literal("TaCZ Manhunt"));
        this.view = view;
        if (playing(view) && view.role().equals("none")) tab = TABS.length - 1;
    }

    void refresh(View next) {
        View last = view;
        view = next;
        if (!playing(last) && playing(next)) {
            onClose(); // Return control immediately at deployment.
        } else if (playing(last) && !playing(next)) {
            tab = page = confirmTicks = 0;
            rebuildWidgets();
        } else if (!last.phase().equals(next.phase()) || !last.role().equals(next.role()) ||
                !last.kit().equals(next.kit()) || (last.respawn() == 0) != (next.respawn() == 0) ||
                last.revision() != next.revision() ||
                last.admin() != next.admin() || last.ready() != next.ready() || last.cp() != next.cp() ||
                (last.rescue() == 0) != (next.rescue() == 0) || !last.offers().equals(next.offers()) ||
                !last.members().equals(next.members())) {
            rebuildWidgets();
        }
    }

    @Override
    protected void init() {
        w = Math.min(442, width - 12);
        h = Math.min(274, height - 12);
        x = (width - w) / 2;
        y = (height - h) / 2;
        split = w * 54 / 100;
        control(w - 23, 4, 18, 17, "X", WHITE, false, this::onClose).setTooltip(tip(tr("close")));
        if (playing(view)) shop(); else lobby();
    }

    private Control control(int dx, int dy, int bw, int bh, String text, int accent, boolean solid, Runnable action) {
        return addRenderableWidget(new Control(font, x + dx, y + dy, bw, bh, text, accent, solid, action));
    }

    private static Tooltip tip(String text) {
        return Tooltip.create(Component.literal(text));
    }

    private void settings(int dx, int dy, int bw, int bh) {
        control(dx, dy, bw, bh, tr("settings"), WHITE, false,
                () -> minecraft.setScreen(new SettingsScreen(this, view)));
    }

    void resume(View latest) {
        view = latest;
        confirmTicks = 0;
        minecraft.setScreen(this);
    }

    private int rule(Setting setting) {
        return setting.get(view.settings());
    }

    private String hunterLives() {
        int lives = rule(Setting.HUNTER_LIVES);
        return lives == 0 ? tr("hunter.unlimited") : tr("hunter.limited", lives);
    }

    private String roleHelp(boolean runner) {
        int lives = rule(runner ? Setting.RUNNER_LIVES : Setting.HUNTER_LIVES);
        String goal = view.unlimited() ? tr(runner ? "runner.dragon" : "hunter.dragon")
                : runner ? tr(rule(Setting.DRAGON) == 1 ? "runner.help" : "runner.survival") : tr("hunter.help");
        String count = lives == 0 ? tr("settings.unlimited") : Integer.toString(lives);
        String respawn = lives == 1 ? tr("lives.once") :
                tr("lives.respawn", count, rule(runner ? Setting.RUNNER_RESPAWN : Setting.RESPAWN));
        String drop = rule(runner ? Setting.RUNNER_DROP : Setting.HUNTER_DROP) == 1
                ? tr(rule(Setting.REISSUE) == 1 && lives != 1 ? "drop.reissue" : "drop.on") : tr("drop.off");
        String tracking = rule(Setting.SIGNALS) == 1 ? tr("tracking.signal") : "";
        if (rule(Setting.COMPASS) == 1) tracking += "\n" + tr("tracking.compass", rule(Setting.COMPASS_INTERVAL));
        if (tracking.isEmpty()) tracking = tr("tracking.off");
        return goal + "\n" + respawn + "\n" + drop + "\n" + tracking.strip();
    }

    private void lobby() {
        int side = (split - 15) / 2;
        control(8, 70, side, 19, tr("runner"), TEAL, view.role().equals("runner"),
                () -> Wire.send("join runner")).setTooltip(tip(roleHelp(true)));
        control(12 + side, 70, side, 19, tr("hunter"), RED, view.role().equals("hunter"),
                () -> Wire.send("join hunter")).setTooltip(tip(roleHelp(false)));
        boolean joined = !view.role().equals("none");
        if (rule(Setting.LOADOUT) == 0) {
            int step = (h - 164) / 3;
            for (int i = 0; i < KITS.length; i++) {
                String kit = KITS[i];
                Control button = control(8, 106 + i * step, split - 11, step - 3, tr("kit." + kit), GOLD,
                        joined && kit.equals(view.kit()), () -> Wire.send("kit " + kit));
                button.active = joined;
                String bonus = rule(Setting.BONUS_KIT) == 1 ? " · " + tr("kit." + kit + ".bonus") : "";
                button.setTooltip(tip(joined ? tr("kit." + kit + ".help", rule(Setting.AMMO), bonus) : tr("pick")));
            }
        }
        pagination(view.members().size(), (h - 126) / 13, w - 69, 54);
        int bw = view.admin() ? (w - 28) / 4 : (w - 24) / 3;
        int bottom = h - 30;
        control(8, bottom, bw, 22, tr("leave"), MUTED, false, () -> Wire.send("leave")).active = joined;
        settings(12 + bw, bottom, bw, 22);
        control(16 + bw * 2, bottom, bw, 22, tr(view.ready() ? "unready" : "ready"), TEAL, !view.ready(),
                () -> Wire.send("ready")).active = joined;
        if (view.admin()) {
            control(20 + bw * 3, bottom, bw, 22, tr("start"), GOLD, canStart(), () -> Wire.send("start"))
                    .setTooltip(tip(tr("start.help")));
        }
    }

    private boolean canStart() {
        return view.admin() && view.members().stream().allMatch(m -> m.online() && m.ready())
                && view.members().stream().anyMatch(m -> m.role().equals("runner"))
                && view.members().stream().anyMatch(m -> m.role().equals("hunter"));
    }

    private void shop() {
        boolean available = !view.role().equals("none") && view.respawn() == 0 &&
                (view.phase().equals("live") || view.role().equals("runner")) &&
                !view.eliminated();
        int unit = (w - 16) / TABS.length;
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            control(8 + unit * i, 30, unit - 2, 19, tr(TABS[i]), i == 3 ? GOLD : TEAL, tab == i, () -> {
                if (tab == index) return;
                tab = index;
                page = confirmTicks = 0;
                rebuildWidgets();
            });
        }
        boolean roster = TABS[tab].equals("team");
        var visible = view.offers().stream().filter(o -> o.category().equals(TABS[tab]))
                .filter(o -> !o.key().equals("decoy") || view.role().equals("runner"));
        if (TABS[tab].equals("ammo") && rule(Setting.LOADOUT) != 0) {
            // Keep the starter rounds on the first page even at 320 x 240.
            String ammo = starterAmmo();
            visible = visible.sorted(Comparator.comparing(o -> !o.key().equals(ammo)));
        }
        offers = visible.toList();
        pagination(roster ? view.members().size() : offers.size(), (h - 116) / (roster ? 14 : 22), 8, h - 44);
        if (!roster) {
            boolean zh = minecraft.getLanguageManager().getSelected().startsWith("zh");
            for (int i = page * perPage; i < Math.min((page + 1) * perPage, offers.size()); i++) {
                View.Offer item = offers.get(i);
                String name = zh ? item.zh() : item.en();
                boolean sell = item.category().equals("sell");
                String label = name + "  x" + (sell ? item.owned() : item.count());
                String cost = (sell ? "+" + (long) item.owned() * item.price() : "-" + item.price()) + " CP";
                String action = (sell ? "sell " : "buy ") + item.key();
                Control row = new Control(font, x + 8, y + 67 + (i % perPage) * 22, w - 16, 20,
                        label + "   " + cost, sell ? GOLD : TEAL, false, () -> Wire.send(action)) {
                    @Override
                    protected void renderWidget(GuiGraphics g, int mx, int my, float delta) {
                        boolean hover = active && isHoveredOrFocused();
                        g.fill(getX(), getY(), getRight(), getBottom(), hover ? LINE : TILE);
                        g.fill(getX(), getY(), getX() + 2, getBottom(), active ? accent : DIM);
                        // Keep the price in sight even if a vanilla toast covers the right edge.
                        int tx = getX() + 60;
                        g.drawString(font, cost, tx - font.width(cost) - 6, getY() + 6, active ? accent : DIM, false);
                        g.fill(tx, getY() + 4, tx + 1, getBottom() - 4, hover ? MUTED : LINE);
                        g.drawString(font, fit(font, label, getRight() - tx - 14), tx + 7, getY() + 6,
                                active ? WHITE : MUTED, false);
                    }
                };
                row.active = available && (sell ? item.owned() > 0 : view.cp() >= item.price());
                String help = !available ? tr("locked") : sell ? tr("unit", item.price()) :
                        row.active ? tr("purchase") : tr("short", item.price() - view.cp());
                if (item.key().equals("decoy")) help += "\n" + tr("decoy.help", rule(Setting.DECOY_REST));
                row.setTooltip(tip(name + "\n" + help));
                addRenderableWidget(row);
            }
        }
        settings(76, h - 46, Math.min(108, w - 236), 19);
        Control rescue = control(w - 116, h - 46, 108, 19, tr("rescue"), TEAL, false, () -> Wire.send("rescue"));
        rescue.active = available && view.rescue() == 0;
        String help = tr("rescue.help", rule(Setting.RESCUE_AMMO), rule(Setting.RESCUE));
        if (rule(Setting.REPLACEMENT) == 1) help += "\n" + tr("rescue.replacement");
        rescue.setTooltip(tip(available ? help : tr("locked")));
        if (view.admin()) {
            control(w - 90, h - 22, 82, 17, tr(confirmTicks > 0 ? "confirm" : "stop"), RED, confirmTicks > 0, () -> {
                if (confirmTicks > 0) {
                    confirmTicks = 0;
                    Wire.send("stop");
                } else {
                    confirmTicks = 60;
                }
                rebuildWidgets();
            });
        }
    }

    private void pagination(int total, int size, int dx, int dy) {
        perPage = Math.max(1, size);
        pages = Math.max(1, (total + perPage - 1) / perPage);
        page = Math.min(pages - 1, page);
        if (pages > 1) {
            control(dx, dy, 15, 15, "<", WHITE, false, () -> flip(-1)).active = page > 0;
            control(dx + 46, dy, 15, 15, ">", WHITE, false, () -> flip(1)).active = page < pages - 1;
        }
    }

    private boolean flip(int step) {
        if (page + step < 0 || page + step >= pages) return false;
        page += step;
        rebuildWidgets();
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        g.fillGradient(0, 0, width, height, 0x51040a10, 0x99040a10);
        g.fill(x + 2, y + 3, x + w + 2, y + h + 3, 0x66000000);
        g.fill(x, y, x + w, y + h, 0xf90b141a);
        g.fill(x, y, x + w, y + 25, PANEL);
        g.fill(x, y, x + 3, y + 25, TEAL);
        reticle(g, x + 16, y + 12, TEAL);
        text(g, "MANHUNT", 30, 9, WHITE);
        String phase = view.unlimited() && view.phase().equals("live") ? "dragon" : view.phase();
        String meta = playing(view) ? matchClock(view) + "     " + view.cp() + " CP" :
                tr("duration", view.unlimited() ? tr("settings.unlimited") : clock(view.duration()), view.lead());
        int right = w - 31 - font.width(meta);
        text(g, fit(font, tr("phase." + phase), right - 87), 83, 9, MUTED);
        text(g, meta, right, 9, GOLD);
        if (playing(view)) tradeInfo(g); else lobbyInfo(g);
        if (pages > 1) {
            String number = (page + 1) + "/" + pages;
            int center = playing(view) ? 39 : w - 38;
            text(g, number, center - font.width(number) / 2, playing(view) ? h - 40 : 58, MUTED);
        }
        int limit = w - (playing(view) && view.admin() ? 104 : 16);
        String message = view.message();
        if (message.isEmpty()) {
            message = playing(view) ? tr("stats", view.kills(), view.deaths(), view.mobs()) :
                    tr(canStart() ? "deploy" : view.role().equals("none") ? "pick" : view.ready() ? "wait" : "check");
        }
        text(g, fit(font, message, limit), 8, playing(view) ? h - 17 : h - 47, view.message().isEmpty() ? MUTED : GOLD);
    }

    private void lobbyInfo(GuiGraphics g) {
        boolean result = view.phase().equals("end");
        g.fill(x + 8, y + 30, x + w - 8, y + 49, PANEL);
        String winner = view.winner().isEmpty() ? "draw" : view.winner();
        String objective = view.unlimited() ? "objective.dragon" : rule(Setting.DRAGON) == 1 ? "objective" : "objective.survival";
        String goal = result ? tr("win." + winner) + "   " + tr("stats", view.kills(), view.deaths(), view.mobs())
                : tr(objective) + " " + hunterLives();
        text(g, fit(font, goal, w - 26), 13, 36, result ? GOLD : WHITE);
        text(g, tr("team.select"), 8, 58, MUTED);
        if (rule(Setting.LOADOUT) == 0) text(g, tr("kit.select"), 8, 95, MUTED);
        else fixedLoadout(g);
        text(g, fit(font, tr("team") + "  " + view.members().size(), w - split - 76), split + 5, 58, MUTED);
        roster(g, split + 4, 71, 13, result);
    }

    private String starterAmmo() {
        return switch (rule(Setting.LOADOUT)) {
            case 1, 4 -> "9mm";
            case 2 -> "45acp";
            case 3 -> "556x45";
            case 5 -> "762x39";
            default -> "";
        };
    }

    private void fixedLoadout(GuiGraphics g) {
        int loadout = rule(Setting.LOADOUT);
        int delay = pistol(loadout) ? rule(Setting.PISTOL_TIME) : 0;
        text(g, tr("kit.fixed"), 8, 95, MUTED);
        g.fill(x + 8, y + 106, x + split - 3, y + h - 60, PANEL);
        g.fill(x + 8, y + 106, x + 10, y + h - 60, GOLD);
        int step = (h - 166) / 4;
        int top = 106 + (step - 8) / 2;
        int space = split - 24;
        String caliber = tr("kit.caliber." + starterAmmo());
        text(g, loadoutName(loadout) + "   /   " + caliber, 16, top, GOLD);
        text(g, fit(font, tr("kit.reserve", rule(Setting.AMMO), rule(Setting.START)), space), 16, top + step, WHITE);
        text(g, fit(font, tr("kit.food", rule(Setting.STEAK), rule(Setting.BLOCKS)), space), 16, top + 2 * step, WHITE);
        String note = delay == 0 ? tr("kit.same") : view.pistolsOnly() ? tr("kit.pistols")
                : tr("kit.delay", delay);
        text(g, fit(font, note, space), 16, top + 3 * step, delay > 0 ? TEAL : MUTED);
    }

    private int primaryWait() {
        int delay = rule(Setting.PISTOL_TIME);
        if (!pistol(rule(Setting.LOADOUT)) || delay == 0) return 0;
        return view.phase().equals("headstart") ? delay + view.seconds()
                : Math.max(0, delay - view.chaseElapsed());
    }

    private void tradeInfo(GuiGraphics g) {
        if (TABS[tab].equals("team")) {
            text(g, tr("roster"), 8, 55, MUTED);
            String kd = tr("kd");
            text(g, kd, w - font.width(kd) - 11, 55, MUTED);
            roster(g, 8, 67, 14, true);
        } else if (TABS[tab].equals("gun") && offers.isEmpty() && primaryWait() > 0) {
            text(g, tr("shop.pistol", loadoutName(rule(Setting.LOADOUT))), 8, 55, MUTED);
            String wait = view.pistolsOnly() ? tr("shop.pistols")
                    : tr("shop.unlock", primaryWait());
            g.fill(x + 8, y + 67, x + w - 8, y + 91, TILE);
            g.fill(x + 8, y + 67, x + 10, y + 91, GOLD);
            text(g, fit(font, wait, w - 26), 15, 75, GOLD);
            text(g, tr("shop.spares", tr("kit.caliber." + starterAmmo())), 8, 99, WHITE);
        } else {
            text(g, tr(TABS[tab].equals("sell") ? "sell.info" : "shop.info"), 8, 55, MUTED);
            if (offers.isEmpty()) text(g, tr("empty"), 8, 76, MUTED);
        }
        if (view.rescue() > 0) {
            String cooldown = clock(view.rescue());
            text(g, cooldown, w - 125 - font.width(cooldown), h - 40, GOLD);
        }
    }

    private void roster(GuiGraphics g, int left, int top, int step, boolean stats) {
        int index = page * perPage;
        if (view.members().isEmpty()) text(g, tr("empty.team"), left + 2, top + 2, DIM);
        for (int i = 0; i < perPage && index + i < view.members().size(); i++) {
            View.Member m = view.members().get(index + i);
            int line = top + step * i;
            int hue = m.role().equals("runner") ? TEAL : RED;
            g.fill(x + left, y + line, x + w - 8, y + line + step - 1, (i % 2 == 0) ? PANEL : INK);
            g.fill(x + left, y + line, x + left + 2, y + line + step - 1, hue);
            String status = !m.online() ? tr("offline") : m.ready() && !playing(view) ? tr("ready.short") :
                    stats ? m.kills() + "/" + m.deaths() : tr("idle");
            int right = w - 11 - font.width(status);
            text(g, status, right, line + 2, m.online() && m.ready() ? TEAL : MUTED);
            String name = m.name();
            if (playing(view)) {
                name = tr(m.role()) + "   " + name;
                if (m.eliminated()) name += "   " + tr("out");
                else {
                    int lives = rule(m.role().equals("hunter") ? Setting.HUNTER_LIVES : Setting.RUNNER_LIVES);
                    if (lives > 0) name += "   " + tr("hunter.left", Math.max(0, lives - m.deaths()));
                }
            }
            text(g, fit(font, name, right - left - 9), left + 5, line + 2, m.online() ? hue : DIM);
        }
    }

    private void text(GuiGraphics g, String value, int dx, int dy, int color) {
        g.drawString(font, value, x + dx, y + dy, color, false);
    }

    @Override
    public void tick() {
        if (confirmTicks > 0 && --confirmTicks == 0) rebuildWidgets();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        return vertical != 0 && flip(vertical > 0 ? -1 : 1);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (ManhuntClient.matches(key, scan) || minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        if (key == GLFW.GLFW_KEY_PAGE_UP) return flip(-1);
        if (key == GLFW.GLFW_KEY_PAGE_DOWN) return flip(1);
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
