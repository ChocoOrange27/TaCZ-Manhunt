package dev.manhunt.client;

import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import dev.manhunt.ArmsMarket;
import dev.manhunt.Arsenal;
import dev.manhunt.MobRewards;
import dev.manhunt.Setting;
import dev.manhunt.View;
import dev.manhunt.Wire;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static dev.manhunt.client.FieldKit.*;
import static dev.manhunt.client.ManhuntClient.playing;

/** One non-pausing screen. Buttons only issue requests; no predicted inventory or CP edits. */
final class FieldScreen extends Screen {
    private static final String[] KITS = {"assault", "scout", "support"};
    private static final String[] TABS = {"ammo", "gun", "attachment", "gear", "sell", "team"};
    private static final List<String> GUNS = List.of("rifle", "pistol", "smg", "heavy", "marksman");
    private static final List<String> GEAR = List.of("tactical", "survival");
    private static final List<String> INCOME = List.of("resources", "bounties");
    private static final int PARTS_LEFT = 88;
    private record Bounty(String reward, FormattedCharSequence mobs) {}
    private View view;
    private int x, y, w, h, split;
    private int tab, section, page, pages, perPage, confirmTicks;
    private List<View.Offer> offers = List.of();
    private final List<Bounty> bounties = new ArrayList<>();
    private final Map<String, ItemStack> parts = new HashMap<>();
    private final Set<String> compatible = new HashSet<>();
    private ItemStack inspected = ItemStack.EMPTY;
    private boolean fitOnly, locked;
    private String gunTitle;
    private int fitCount, groupCount;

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
            tab = section = page = confirmTicks = 0;
            rebuildWidgets();
        } else if (!last.phase().equals(next.phase()) || !last.role().equals(next.role()) ||
                !last.kit().equals(next.kit()) || (last.respawn() == 0) != (next.respawn() == 0) ||
                last.revision() != next.revision() ||
                last.admin() != next.admin() || last.ready() != next.ready() || last.cp() != next.cp() ||
                (last.rescue() == 0) != (next.rescue() == 0) || last.decoy() != next.decoy() ||
                !last.members().equals(next.members())) {
            rebuildWidgets();
        } else {
            refreshOffers(last.offers(), next.offers());
        }
    }

    private void refreshOffers(List<View.Offer> previous, List<View.Offer> current) {
        if (previous.size() != current.size()) {
            rebuildWidgets();
            return;
        }
        for (int i = 0; i < current.size(); i++) {
            View.Offer before = previous.get(i), after = current.get(i);
            if (before.equals(after)) continue;
            if (!before.key().equals(after.key()) || before.owned() != after.owned() ||
                    before.price() != after.price() || before.cooldown() == 0 || after.cooldown() == 0) {
                rebuildWidgets();
                return;
            }
            // A ticking lock must not reset keyboard focus or the hover delay on unrelated rows.
            for (var widget : children()) {
                if (widget instanceof OfferRow row) row.updateCooldown(after);
            }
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
        String goal = view.counter() ? tr(runner ? "runner.counter" : "hunter.counter")
                : view.unlimited() ? tr(runner ? "runner.dragon" : "hunter.dragon")
                : runner ? tr(rule(Setting.DRAGON) == 1 ? "runner.help" : "runner.survival") : tr("hunter.help");
        String count = lives == 0 ? tr("settings.unlimited") : Integer.toString(lives);
        String respawn = lives == 1 ? tr("lives.once") :
                tr("lives.respawn", count, rule(runner ? Setting.RUNNER_RESPAWN : Setting.RESPAWN));
        String drop = rule(runner ? Setting.RUNNER_DROP : Setting.HUNTER_DROP) == 1
                ? tr(rule(Setting.REISSUE) == 1 && lives != 1 ? "drop.reissue" : "drop.on") : tr("drop.off");
        int own = tracking(view, runner), enemy = tracking(view, !runner);
        String intel = tr("tracking.mine", tr("settings.reverse." + own))
                + "\n" + tr("tracking.threat", tr("settings.reverse." + enemy));
        if ((own & 2) != 0) intel += "\n" + tr("tracking.compass", rule(Setting.COMPASS_INTERVAL));
        if (runner && rule(Setting.ALERT) != 0) intel += "\n" + tr("tracking.alert", rule(Setting.ALERT_RADIUS));
        return goal + "\n" + respawn + "\n" + drop + "\n" + intel;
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
        return view.admin() && !missingBotSeats() && view.members().stream().allMatch(m -> m.online() && m.ready())
                && view.members().stream().anyMatch(m -> !m.bot() && (!view.unlimited() || m.role().equals("runner")))
                && view.members().stream().anyMatch(m -> m.role().equals("runner"))
                && view.members().stream().anyMatch(m -> m.role().equals("hunter"));
    }

    private boolean missingBotSeats() {
        return rule(Setting.BOTS) == 1 && view.members().stream().filter(View.Member::bot).count()
                < rule(Setting.BOT_HUNTERS) + rule(Setting.BOT_RUNNERS);
    }

    private String lobbyHint() {
        if (canStart()) return "deploy";
        if (view.admin() && rule(Setting.BOTS) == 0 && (view.members().isEmpty()
                || (view.ready() && view.members().size() == 1))) return "bots.invite";
        if (rule(Setting.BOTS) == 1) {
            if (missingBotSeats()) return "settings.problem.capacity";
            boolean humanRunner = view.members().stream().anyMatch(m -> !m.bot() && m.role().equals("runner"));
            if (view.unlimited() && !humanRunner) return "bots.dragon";
            if (view.members().stream().noneMatch(m -> m.role().equals("runner"))) return "bots.runner";
            if (view.members().stream().noneMatch(m -> m.role().equals("hunter"))) return "bots.hunter";
            if (view.members().stream().allMatch(View.Member::bot)) return "bots.either";
        }
        return view.role().equals("none") ? "pick" : view.ready() ? "wait" : "check";
    }

    private void shop() {
        boolean available = view.released();
        int unit = (w - 16) / TABS.length;
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            control(8 + unit * i, 30, unit - 2, 19, tr(TABS[i]), TABS[i].equals("sell") ? GOLD : TEAL, tab == i, () -> {
                if (tab == index) return;
                tab = index;
                section = page = confirmTicks = 0;
                rebuildWidgets();
            });
        }
        shopPage(available);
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

    private void shopPage(boolean available) {
        String category = TABS[tab];
        if (category.equals("team")) {
            pagination(view.members().size(), (h - 116) / 14, 8, h - 44);
            return;
        }
        if (category.equals("gun") && primaryWait() > 0) {
            // Reserve the entire area for the pistol-phase countdown until release.
            pagination(0, 1, 8, h - 44);
            return;
        }
        boolean zh = minecraft.getLanguageManager().getSelected().startsWith("zh");
        if (category.equals("attachment")) {
            attachmentPage(available, zh);
            return;
        }
        var groups = switch (category) {
            case "gun" -> GUNS;
            case "gear" -> GEAR;
            case "sell" -> INCOME;
            default -> List.<String>of();
        };
        if (!groups.isEmpty()) groupBar(groups);
        if (showBounties()) {
            bountyPage(zh);
            return;
        }
        // Keep the server's order. It already prioritizes the held gun's ammunition.
        String group = groups.isEmpty() || category.equals("sell") ? "" : groups.get(section);
        offers = view.offers().stream().filter(o -> o.category().equals(category))
                .filter(o -> group.isEmpty() || group.equals(o.group())).toList();
        int top = groups.isEmpty() ? 67 : 71;
        int room = h - top - 49;
        int rows = Math.min(Math.max(1, offers.size()), Math.max(1, room / 15));
        int pitch = Math.min(category.equals("gun") ? 34 : 22, room / rows);
        pagination(offers.size(), rows, 8, h - 44);
        for (int i = page * perPage; i < Math.min((page + 1) * perPage, offers.size()); i++) {
            addRenderableWidget(new OfferRow(font, x + 8, y + top + i % perPage * pitch, w - 16, pitch - 2,
                    view, offers.get(i), zh, available));
        }
    }

    private ItemStack heldWeapon() {
        if (minecraft.player == null) return ItemStack.EMPTY;
        ItemStack hand = minecraft.player.getMainHandItem();
        return hand.getItem() instanceof IGun ? hand : ItemStack.EMPTY;
    }

    // TaCZ checks the gun's selected slot adapters too. Recalculate on a changed stack, not each frame.
    private void inspectWeapon() {
        ItemStack hand = heldWeapon();
        if (ItemStack.isSameItemSameComponents(hand, inspected)) return;
        inspected = hand.copy();
        page = 0;
        compatible.clear();
        locked = false;
        if (!(inspected.getItem() instanceof IGun gun) || (locked = gun.hasAttachmentLock(inspected))) {
            fitOnly = false;
            return;
        }
        for (var entry : ArmsMarket.ATTACHMENTS) {
            ItemStack part = parts.computeIfAbsent(entry.key(), Arsenal::attachment);
            if (part.getItem() instanceof IAttachment mod && gun.allowAttachmentType(inspected, mod.getType(part))
                    && gun.allowAttachment(inspected, part)) compatible.add(entry.key());
        }
    }

    private void attachmentPage(boolean available, boolean zh) {
        inspectWeapon();
        boolean canFilter = !inspected.isEmpty() && !locked;
        gunTitle = inspected.isEmpty() ? tr("shop.holdGun") : inspected.getHoverName().getString();
        var filter = control(w - 86, 52, 78, 16, tr("shop.fitOnly"), TEAL, fitOnly, () -> {
            fitOnly = !fitOnly;
            page = confirmTicks = 0;
            rebuildWidgets();
        });
        filter.active = canFilter;
        filter.displayText = (fitOnly ? "[x] " : "[ ] ") + tr("shop.fitOnly");
        filter.setTooltip(tip(gunTitle + "\n" + tr(locked ? "shop.fit.locked" : "shop.fitOnly.help")));

        var groups = ArmsMarket.ATTACHMENT_GROUPS;
        String selected = groups.get(section);
        Map<String, Integer> counts = new HashMap<>();
        List<View.Offer> visible = new ArrayList<>();
        fitCount = groupCount = 0;
        for (var item : view.offers()) {
            if (!item.category().equals("attachment")) continue;
            boolean fits = compatible.contains(item.key());
            if (item.group().equals(selected)) {
                groupCount++;
                if (fits) fitCount++;
                if (!fitOnly || fits) visible.add(item);
            }
            if (!fitOnly || fits) counts.merge(item.group(), 1, Integer::sum);
        }
        for (int i = 0; i < groups.size(); i++) {
            int index = i;
            int top = 52 + (h - 100) * i / groups.size();
            int bottom = 52 + (h - 100) * (i + 1) / groups.size();
            String title = tr("shop.group." + groups.get(i));
            int count = counts.getOrDefault(groups.get(i), 0);
            var button = control(8, top, PARTS_LEFT - 12, bottom - top - 1, title,
                    i == section ? GOLD : count > 0 ? WHITE : DIM, i == section, () -> selectGroup(index));
            button.displayText = title + "  " + count;
        }
        // Keep the same order within each band as the server quote, including after a purchase.
        visible.sort(Comparator.comparing(o -> !compatible.contains(o.key())));
        offers = visible;
        int room = h - 120;
        int rows = Math.max(1, Math.min(offers.size(), room / 18));
        int pitch = Math.min(26, room / rows);
        pagination(offers.size(), rows, 8, h - 44);
        for (int i = page * perPage; i < Math.min((page + 1) * perPage, offers.size()); i++) {
            View.Offer item = offers.get(i);
            OfferRow.Fit fit = inspected.isEmpty() ? OfferRow.Fit.EMPTY : locked ? OfferRow.Fit.LOCKED :
                    compatible.contains(item.key()) ? OfferRow.Fit.YES : OfferRow.Fit.NO;
            addRenderableWidget(new OfferRow(font, x + PARTS_LEFT, y + 71 + i % perPage * pitch,
                    w - PARTS_LEFT - 8, pitch - 2, view, item, zh, available,
                    parts.computeIfAbsent(item.key(), Arsenal::attachment), fit, () -> {
                // A hand swap or a rebuilt quote invalidates an old widget, including keyboard focus.
                if (offers != visible || !TABS[tab].equals("attachment")) return;
                if (!ItemStack.isSameItemSameComponents(inspected, heldWeapon())) rebuildWidgets();
                else Wire.send("buy " + item.key());
            }));
        }
    }

    private void attachmentInfo(GuiGraphics g) {
        int right = w - 90;
        g.fill(x + PARTS_LEFT, y + 52, x + right, y + 68, PANEL);
        if (!inspected.isEmpty()) {
            String count = locked ? tr("shop.fit.locked") : tr("shop.fit.count", fitCount, groupCount);
            right -= font.width(count) + 5;
            text(g, count, right, 56, locked || fitCount == 0 ? GOLD : TEAL);
        }
        text(g, fit(font, gunTitle, right - PARTS_LEFT - 9), PARTS_LEFT + 5, 56, MUTED);
        if (offers.isEmpty()) {
            text(g, tr(fitOnly ? "shop.fit.none" : "empty"), PARTS_LEFT + 5, 78, MUTED);
            if (fitOnly) text(g, tr("shop.fit.reset"), PARTS_LEFT + 5, 93, TEAL);
        }
    }

    private void selectGroup(int index) {
        if (section == index) return;
        section = index;
        page = confirmTicks = 0;
        rebuildWidgets();
    }

    private void groupBar(List<String> groups) {
        boolean income = TABS[tab].equals("sell");
        String prefix = income ? "shop." : "shop.group.";
        for (int i = 0; i < groups.size(); i++) {
            int index = i;
            int left = 8 + (w - 14) * i / groups.size();
            int right = 6 + (w - 14) * (i + 1) / groups.size();
            String title = tr(prefix + groups.get(i));
            var button = control(left, 52, right - left, 16, title, section == i ? GOLD : MUTED, false,
                    () -> selectGroup(index));
            button.setTooltip(tip(income ? tr(i == 0 ? "sell.info" : "shop.bounties.help") : tr("shop.info")));
        }
    }

    private boolean showBounties() {
        return TABS[tab].equals("sell") && section == 1;
    }

    private void bountyPage(boolean zh) {
        bounties.clear();
        if (rule(Setting.MOB) > 0 && rule(Setting.FARM) > 0) {
            for (var tier : MobRewards.Tier.values()) {
                String reward = tier.payout(rule(Setting.MOB)) + " CP";
                for (var part : font.split(Component.literal(tier.description(zh)), w - 78)) {
                    bounties.add(new Bounty(reward, part));
                    reward = "";
                }
            }
        }
        pagination(bounties.size(), (h - 129) / 11, 8, h - 44);
    }

    private void bountyInfo(GuiGraphics g) {
        if (bounties.isEmpty()) {
            text(g, tr("shop.bounties.off"), 9, 77, MUTED);
            return;
        }
        String title = tr("shop.bounties.cap", rule(Setting.FARM), rule(Setting.CAP));
        text(g, fit(font, title, w - 16), 8, 72, GOLD);
        int pitch = Math.min(16, (h - 129) / Math.min(perPage, bounties.size()));
        for (int i = page * perPage; i < Math.min((page + 1) * perPage, bounties.size()); i++) {
            int top = 83 + i % perPage * pitch;
            Bounty row = bounties.get(i);
            g.fill(x + 8, y + top, x + w - 8, y + top + pitch, i % 2 == 0 ? TILE : PANEL);
            int ty = top + (pitch - 8) / 2;
            text(g, row.reward(), 55 - font.width(row.reward()), ty, TEAL);
            g.drawString(font, row.mobs(), x + 64, y + ty, WHITE, false);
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
        if (view.counter() && !view.phase().equals("end"))
            phase = view.phase().equals("headstart") ? "counterLead" : "counter";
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
        // The editor already confirmed the save. Show the next solo step when the host returns.
        if (message.isEmpty() || (!playing(view) && rule(Setting.BOTS) == 1 && view.saveStatus().equals("saved"))) {
            message = playing(view) ? tr("stats", view.kills(), view.deaths(), view.mobs()) : tr(lobbyHint());
        }
        text(g, fit(font, message, limit), 8, playing(view) ? h - 17 : h - 47, view.message().isEmpty() ? MUTED : GOLD);
    }

    private void lobbyInfo(GuiGraphics g) {
        boolean result = view.phase().equals("end");
        g.fill(x + 8, y + 30, x + w - 8, y + 49, PANEL);
        String winner = view.winner().isEmpty() ? "draw" : view.winner();
        String objective = view.counter() ? "objective.counter" : view.unlimited() ? "objective.dragon"
                : rule(Setting.DRAGON) == 1 ? "objective" : "objective.survival";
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
        } else if (showBounties()) {
            bountyInfo(g);
        } else if (TABS[tab].equals("attachment")) {
            attachmentInfo(g);
        } else if (TABS[tab].equals("gun") && primaryWait() > 0) {
            text(g, tr("shop.pistol", loadoutName(rule(Setting.LOADOUT))), 8, 55, MUTED);
            String wait = view.pistolsOnly() ? tr("shop.pistols")
                    : tr("shop.unlock", primaryWait());
            g.fill(x + 8, y + 67, x + w - 8, y + 91, TILE);
            g.fill(x + 8, y + 67, x + 10, y + 91, GOLD);
            text(g, fit(font, wait, w - 26), 15, 75, GOLD);
            text(g, tr("shop.spares", tr("kit.caliber." + starterAmmo())), 8, 99, WHITE);
        } else {
            if (TABS[tab].equals("ammo")) text(g, fit(font, tr("shop.ammo"), w - 16), 8, 55, MUTED);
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
            boolean showReady = m.ready() && !playing(view) && !(stats && m.bot());
            String status = !m.online() ? tr("offline") : showReady ? tr("ready.short") :
                    stats ? m.kills() + "/" + m.deaths() : tr("idle");
            int right = w - 11 - font.width(status);
            text(g, status, right, line + 2, m.online() && m.ready() ? TEAL : MUTED);
            String name = m.name();
            if (playing(view) || m.bot()) name = tr(m.role()) + "   " + name;
            if (playing(view)) {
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
        if (playing(view) && TABS[tab].equals("attachment") &&
                !ItemStack.isSameItemSameComponents(inspected, heldWeapon())) rebuildWidgets();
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
