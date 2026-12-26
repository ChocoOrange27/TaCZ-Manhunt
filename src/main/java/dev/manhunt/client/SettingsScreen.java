package dev.manhunt.client;

import dev.manhunt.Setting;
import dev.manhunt.View;
import dev.manhunt.Wire;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

import static dev.manhunt.client.FieldKit.*;
import static dev.manhunt.client.ManhuntClient.playing;

/** The editor holds a local draft. Only a server acknowledgement commits a new baseline. */
final class SettingsScreen extends Screen {
    private enum Mode { RULES, PRESETS, LEAVE, PLANS, PREVIEW }
    private static final List<Setting> RULES = List.of(Setting.values());
    private final FieldScreen parent;
    private final List<Integer> draft = new ArrayList<>();
    private final List<Line> rows = new ArrayList<>();
    private final EnumSet<Setting.Group> modified = EnumSet.noneOf(Setting.Group.class);
    private final EnumSet<Setting.Group> invalidGroups = EnumSet.noneOf(Setting.Group.class);
    private record Line(Setting rule, int top, EditBox field) {}
    private View latest;
    private long revision;
    private List<Integer> baseline;
    private Mode mode = Mode.RULES;
    private Setting.Group group = Setting.Group.MATCH;
    private int x, y, w, h, page, pages;
    private int changed, pending, feedbackColor;
    private String problem = "", feedback = "";
    private Control discard, save, quickAlert;
    private Control durationMode, dragonToggle, dragonReset;
    private int timedSeconds = Setting.DURATION.def, timedDragon = Setting.DRAGON.def;
    private List<String> plans = List.of();
    private List<Integer> preview = List.of();
    private String planName = "", previewName = "", replaceName = "", deleteName = "";
    private int planPage, previewPage, localRows, localPages;
    private EditBox nameInput;

    SettingsScreen(FieldScreen parent, View view) {
        super(Component.literal(tr("settings")));
        this.parent = parent;
        latest = view;
        load();
    }

    private boolean editor() {
        return latest.admin() && !playing(latest);
    }

    private boolean conflict() {
        return revision != latest.revision();
    }

    private boolean editable() {
        return editor() && pending == 0 && !conflict();
    }

    private void load() {
        revision = latest.revision();
        baseline = List.copyOf(latest.settings());
        pending = 0;
        mode = Mode.RULES;
        replace(baseline);
    }

    private void replace(List<Integer> values) {
        draft.clear();
        draft.addAll(values);
        if (!unlimited()) {
            timedSeconds = Setting.DURATION.get(draft);
            timedDragon = Setting.DRAGON.get(draft);
        }
        validate();
    }

    private boolean unlimited() {
        return !counter() && Setting.DURATION.get(draft) == 0;
    }

    private boolean counter() {
        return Setting.COUNTER.get(draft) == 1;
    }

    private void assign(Setting rule, int value) {
        if (rule == Setting.COUNTER && value == 1) {
            // Suggest a playable setup only when the toggle changes. Later edits stay under host control.
            if (unlimited()) {
                draft.set(Setting.DURATION.ordinal(), Setting.DURATION.def);
                timedSeconds = Setting.DURATION.def;
                draft.set(Setting.DRAGON.ordinal(), timedDragon);
            }
            if (Setting.HUNTER_LIVES.get(draft) == 0) draft.set(Setting.HUNTER_LIVES.ordinal(), 1);
            if (Setting.REVERSE_TRACK.get(draft) == 0) draft.set(Setting.REVERSE_TRACK.ordinal(), 1);
        } else if (rule == Setting.COUNTER && Setting.DURATION.get(draft) == 0) {
            timedDragon = Setting.DRAGON.get(draft);
            draft.set(Setting.DRAGON.ordinal(), 1);
        } else if (rule == Setting.DURATION && !counter()) {
            if (value == 0 && !unlimited()) {
                timedDragon = Setting.DRAGON.get(draft);
                draft.set(Setting.DRAGON.ordinal(), 1);
            } else if (value != 0 && unlimited()) {
                draft.set(Setting.DRAGON.ordinal(), timedDragon);
            }
            if (value > 0 && rule.accepts(value)) timedSeconds = value;
        }
        draft.set(rule.ordinal(), value);
        validate();
        if (rule == Setting.COUNTER && counter()) notice(tr("settings.counter.on",
                Setting.HUNTER_LIVES.get(draft), value(Setting.REVERSE_TRACK, Setting.REVERSE_TRACK.get(draft))), GOLD);
    }

    private void validate() {
        feedback = "";
        changed = 0;
        modified.clear();
        invalidGroups.clear();
        for (Setting s : RULES) {
            if (s.get(draft) != s.get(baseline)) {
                changed++;
                modified.add(s.group);
            }
            if (flagged(s)) invalidGroups.add(s.group);
        }
        String code = Setting.problem(draft);
        if (code.isEmpty() && overCapacity()) code = "capacity";
        problem = switch (code) {
            case "" -> "";
            case "range" -> tr("settings.problem.range", RULES.stream().filter(this::invalid)
                    .findFirst().map(SettingsScreen::name).orElse(""));
            default -> tr("settings.problem." + code);
        };
        if (save != null) save.active = editable() && changed > 0 && problem.isEmpty();
        if (discard != null) discard.active = editable() && changed > 0;
        if (quickAlert != null) quickAlert.selected = quickAlertActive();
    }

    private boolean quickAlertActive() {
        return Setting.ALERT.get(draft) == 1 && Setting.ALERT_RADIUS.get(draft) == 100;
    }

    private boolean invalid(Setting s) {
        return !s.accepts(s.get(draft));
    }

    private boolean overCapacity() {
        if (Setting.BOTS.get(draft) == 0) return false;
        long humans = latest.members().stream().filter(m -> !m.bot()).count();
        return humans + Setting.BOT_HUNTERS.get(draft) + Setting.BOT_RUNNERS.get(draft) > 16;
    }

    private boolean flagged(Setting s) {
        if (invalid(s)) return true;
        return switch (s) {
            case START, CAP -> Setting.START.get(draft) > Setting.CAP.get(draft);
            case PING, DELAY -> Setting.DELAY.get(draft) >= Setting.PING.get(draft);
            case DURATION, HUNTER_LIVES -> counter() && s.get(draft) == 0;
            case BOT_HUNTERS, BOT_RUNNERS -> !Setting.validBotCount(draft) || overCapacity();
            default -> false;
        };
    }

    private void notice(String text, int color) {
        feedback = text;
        feedbackColor = color;
    }

    void refresh(View next) {
        View previous = latest;
        latest = next;
        if (!playing(previous) && playing(next)) {
            if (changed > 0) minecraft.gui.setOverlayMessage(Component.literal(tr("settings.closed")), false);
            minecraft.setScreen(null);
        } else if (playing(previous) && !playing(next)) {
            minecraft.setScreen(new FieldScreen(next));
        } else if (previous.admin() != next.admin()) {
            load();
            if (!editor()) notice(tr("settings.revoked"), GOLD);
            rebuildWidgets();
        } else if (pending > 0 && !next.saveStatus().isEmpty()) {
            pending = 0;
            if (next.saveStatus().equals("saved") && next.settings().equals(draft)) {
                load();
                notice(tr("settings.saved"), TEAL);
            } else {
                notice(next.message().isEmpty() ? tr("settings.error") : next.message(), RED);
            }
            rebuildWidgets();
        } else if (previous.revision() != next.revision() && pending == 0) {
            // Another operator edited the server. Preserve unsaved inputs, but never rebase silently.
            if (changed == 0) load();
            else mode = Mode.RULES;
            rebuildWidgets();
        } else if (editable() && !previous.members().equals(next.members())) {
            // A player can join or leave the lobby while the host edits team sizes.
            validate();
        }
    }

    private void commit() {
        if (!editable() || !problem.isEmpty() || changed == 0) return;
        pending = 120;
        feedback = "";
        Wire.saveSettings(revision, List.copyOf(draft));
        rebuildWidgets();
    }

    @Override
    public void tick() {
        if (pending > 0 && --pending == 0) {
            notice(tr("settings.timeout"), RED);
            Wire.send("open");
            rebuildWidgets();
        }
    }

    private static String name(Setting s) {
        return tr("rule." + s.key);
    }

    private static boolean cycle(Setting s) {
        return switch (s.unit) {
            case LOADOUT, SKILL, REVERSE, ALERT -> true;
            default -> false;
        };
    }

    private static String unit(Setting s) {
        if (s == Setting.AMMO || s == Setting.RESCUE_AMMO) return tr("settings.unit.rounds");
        if (lives(s)) return tr("settings.unit.lives");
        if (s.unit == Setting.Unit.COUNT || s.unit == Setting.Unit.TOGGLE || cycle(s)) return "";
        return tr("settings.unit." + s.unit.name().toLowerCase(Locale.ROOT));
    }

    private static String value(Setting s, int v) {
        if (s.unit == Setting.Unit.LOADOUT) return loadoutName(v);
        if (s.unit == Setting.Unit.SKILL) return tr("settings.bots.skill." + v);
        if (s.unit == Setting.Unit.REVERSE) return tr("settings.reverse." + v);
        if (s.unit == Setting.Unit.ALERT) return tr("settings.alert." + v);
        if (s.unit == Setting.Unit.TOGGLE) return tr(v == 1 ? "settings.on" : "settings.off");
        if ((lives(s) || s == Setting.DURATION) && v == 0) return tr("settings.unlimited");
        return v + " " + unit(s);
    }

    private static boolean lives(Setting s) {
        return s == Setting.HUNTER_LIVES || s == Setting.RUNNER_LIVES;
    }

    private int defaultValue(Setting s) {
        return s == Setting.HUNTER_LIVES && counter() ? 1 : s.def;
    }

    private String limits(Setting s) {
        if (counter() && (s == Setting.DURATION || s == Setting.HUNTER_LIVES))
            return tr("settings.range", s == Setting.DURATION ? Setting.MIN_TIMED_SECONDS : 1,
                    s.max, value(s, defaultValue(s)));
        if (lives(s)) return tr("settings.lives", s.max, s.def);
        if (s == Setting.DURATION) return tr("settings.duration", Setting.MIN_TIMED_SECONDS, s.max, s.def);
        return s.unit == Setting.Unit.TOGGLE || cycle(s) ? tr("settings.default", value(s, s.def))
                : tr("settings.range", s.min, s.max, value(s, s.def));
    }

    private boolean inactive(Setting s) {
        int loadout = Setting.LOADOUT.get(draft);
        return switch (s) {
            case EXTRA_CP, BONUS_KIT -> loadout != 0;
            case PISTOL_TIME -> !pistol(loadout);
            case BOT_HUNTERS, BOT_RUNNERS, BOT_SKILL, BOT_MINING, BOT_DIG, BOT_BRIDGE, BOT_SHOP ->
                    Setting.BOTS.get(draft) == 0;
            case ALERT_RADIUS -> Setting.ALERT.get(draft) == 0;
            default -> false;
        };
    }

    private Control button(int dx, int dy, int bw, int bh, String label, int accent, boolean solid, Runnable action) {
        return addRenderableWidget(new Control(font, x + dx, y + dy, bw, bh, label, accent, solid, action));
    }

    private void switchTo(Mode next) {
        mode = next;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        w = Math.min(478, width - 12);
        h = Math.min(330, height - 12);
        x = (width - w) / 2;
        y = (height - h) / 2;
        rows.clear();
        save = discard = quickAlert = null;
        durationMode = dragonToggle = dragonReset = null;
        button(w - 59, 4, 53, 17, tr("settings.back"), WHITE, false, this::onClose).active = pending == 0;
        if (mode == Mode.PLANS || mode == Mode.PREVIEW) planControls();
        else if (mode == Mode.PRESETS) presets();
        else if (mode == Mode.LEAVE) {
            int side = (w - 28) / 2;
            button(12, h / 2, side, 21, tr("settings.continue"), TEAL, true, () -> switchTo(Mode.RULES));
            button(16 + side, h / 2, side, 21, tr("settings.discard"), RED, false, () -> parent.resume(latest));
        } else {
            categories();
            actions();
        }
    }

    private void categories() {
        int n = Setting.Group.values().length;
        for (Setting.Group category : Setting.Group.values()) {
            int left = 8 + (w - 14) * category.ordinal() / n;
            int right = 6 + (w - 14) * (category.ordinal() + 1) / n;
            String key = "settings.group." + category.name().toLowerCase(Locale.ROOT);
            String label = tr(key);
            Control tab = button(left, 30, right - left, 19, label, TEAL, category == group, () -> {
                if (category == group) return;
                group = category;
                page = 0;
                rebuildWidgets();
            });
            if (font.width(label) > right - left - 6) {
                tab.displayText = switch (category) {
                    case COMBAT, RESPAWN, TRACKING, ECONOMY, SUPPLY -> tr(key + ".short");
                    default -> label;
                };
                tab.setTooltip(Tooltip.create(Component.literal(label)));
            }
        }
        var rules = RULES.stream().filter(s -> s.group == group).toList();
        int count = Math.max(1, (h - 126) / 20);
        pages = (rules.size() + count - 1) / count;
        page = Math.min(page, pages - 1);
        int start = page * count;
        for (int i = start; i < Math.min(start + count, rules.size()); i++) {
            Setting s = rules.get(i);
            int top = 54 + (i - start) * 20;
            EditBox field = null;
            if (editable()) {
                int v = s.get(draft);
                if (cycle(s)) {
                    if (s == Setting.ALERT) {
                        quickAlert = button(w - 210, top + 1, 71, 17, tr("settings.alert.quick"), TEAL, quickAlertActive(), () -> {
                            if (!editable()) return;
                            boolean disable = quickAlertActive();
                            draft.set(Setting.ALERT_RADIUS.ordinal(), 100);
                            change(Setting.ALERT, disable ? 0 : 1);
                        });
                        quickAlert.setTooltip(Tooltip.create(Component.literal(tr("settings.alert.quick.help"))));
                    }
                    var cycle = button(w - 136, top + 1, 85, 17, name(s), GOLD, false,
                            () -> change(s, v == s.max ? s.min : v + 1));
                    cycle.displayText = value(s, v) + "   >";
                    cycle.setTooltip(Tooltip.create(Component.literal(tr("settings.next",
                            value(s, v == s.max ? s.min : v + 1)))));
                } else if (s.unit == Setting.Unit.TOGGLE) {
                    var toggle = button(w - 136, top + 1, 85, 17, value(s, v), v == 1 ? TEAL : MUTED,
                            v == 1, () -> change(s, 1 - v));
                    toggle.setMessage(Component.literal(name(s)));
                    toggle.displayText = value(s, v);
                    if (s == Setting.DRAGON) dragonToggle = toggle;
                } else {
                    if (s == Setting.DURATION) {
                        durationMode = button(w - 212, top + 1, 50, 17, "", GOLD, false,
                                () -> change(s, unlimited() ? timedSeconds : 0));
                    }
                    button(w - 136, top + 1, 17, 17, "-", WHITE, false, () -> step(s, -1));
                    field = number(s, top);
                    button(w - 68, top + 1, 17, 17, "+", WHITE, false, () -> step(s, 1));
                }
                var reset = button(w - 48, top + 1, 40, 17, tr("settings.reset"), MUTED, false,
                        () -> change(s, defaultValue(s)));
                reset.setTooltip(Tooltip.create(Component.literal(tr("settings.reset.help", value(s, defaultValue(s))))));
                if (s == Setting.DRAGON) dragonReset = reset;
            }
            rows.add(new Line(s, top, field));
        }
        updateDurationControls();
        if (showPagination()) {
            button(8, h - 71, 16, 16, "<", WHITE, false, () -> flip(-1)).active = page > 0;
            button(56, h - 71, 16, 16, ">", WHITE, false, () -> flip(1)).active = page + 1 < pages;
        }
    }

    private boolean showPagination() {
        return pages > 1 || (group != Setting.Group.BOTS && group != Setting.Group.INTEL);
    }

    // Keep the same EditBox (and caret) while the host types a duration.
    private void updateDurationControls() {
        boolean locked = unlimited();
        if (durationMode != null) {
            durationMode.active = !counter();
            durationMode.setMessage(Component.literal(tr(locked || counter() ? "settings.timed" : "settings.unlimited")));
            String help = counter() ? tr("settings.problem.counter") : locked ? tr("settings.next", clock(timedSeconds))
                    : tr("settings.problem.dragon");
            durationMode.setTooltip(Tooltip.create(Component.literal(help)));
        }
        if (dragonToggle != null) {
            dragonToggle.active = dragonReset.active = !locked && !counter();
            int v = Setting.DRAGON.get(draft);
            dragonToggle.displayText = counter() ? tr("settings.counter.noDragon")
                    : locked ? tr("settings.dragon.locked") : value(Setting.DRAGON, v);
            dragonToggle.selected = v == 1;
            dragonToggle.accent = v == 1 ? TEAL : MUTED;
        }
    }

    private EditBox number(Setting s, int top) {
        EditBox input = new EditBox(font, x + w - 117, y + top + 1, 47, 17, Component.literal(name(s))) {
            @Override
            public void onClick(double mx, double my) {
                if (isFocused()) super.onClick(mx, my);
                else {
                    moveCursorToEnd(false);
                    setHighlightPos(0);
                }
            }
        };
        input.setTextShadow(false);
        input.setMaxLength(6);
        input.setFilter(text -> text.matches("[0-9]{0,6}"));
        input.setValue(s.get(draft) < 0 ? "" : Integer.toString(s.get(draft)));
        input.setResponder(text -> {
            // -1 is outside every allowed interval. A blank field remains invalid across pages.
            assign(s, text.isEmpty() ? -1 : Integer.parseInt(text));
            if (s == Setting.DURATION) updateDurationControls();
        });
        return addRenderableWidget(input);
    }

    private void step(Setting s, int direction) {
        int next = invalid(s) ? defaultValue(s) : s.get(draft) + s.step * direction;
        if (s == Setting.DURATION && next < Setting.MIN_TIMED_SECONDS) {
            next = counter() || s.get(draft) > Setting.MIN_TIMED_SECONDS ? Setting.MIN_TIMED_SECONDS : 0;
        }
        if (counter() && s == Setting.HUNTER_LIVES) next = Math.max(1, next);
        change(s, next);
    }

    private void change(Setting s, int value) {
        if (!editable() || (s == Setting.DRAGON && (unlimited() || counter()))) return;
        assign(s, Math.clamp(value, s.min, s.max));
        rebuildWidgets();
    }

    private void actions() {
        int bottom = h - 29;
        if (!editor()) {
            button(8, bottom, 70, 21, tr("settings.plans"), GOLD, false, this::openPlans);
            return;
        }
        if (conflict() && pending == 0) {
            button(8, bottom, w - 16, 21, tr("settings.reload"), GOLD, true, () -> {
                load();
                rebuildWidgets();
            });
            return;
        }
        int bw = (w - 28) / 4;
        button(8, bottom, bw, 21, tr("settings.presets"), WHITE, false, () -> switchTo(Mode.PRESETS))
                .active = editable();
        button(12 + bw, bottom, bw, 21, tr("settings.plans"), GOLD, false, this::openPlans).active = editable();
        discard = button(16 + 2 * bw, bottom, bw, 21, tr("settings.discard"), MUTED, false, () -> {
            load();
            rebuildWidgets();
        });
        discard.active = changed > 0 && editable();
        save = button(20 + 3 * bw, bottom, bw, 21, tr(pending > 0 ? "settings.saving" : "settings.save"),
                TEAL, true, this::commit);
        save.active = changed > 0 && problem.isEmpty() && editable();
    }

    private void openPlans() {
        feedback = planName = "";
        planPage = 0;
        refreshPlans();
    }

    private void refreshPlans() {
        replaceName = deleteName = "";
        try {
            plans = LocalPlans.names();
        } catch (IOException | IllegalArgumentException e) {
            plans = List.of();
            notice(tr("settings.plans.error"), RED);
        }
        switchTo(Mode.PLANS);
    }

    private void saveLocal() {
        String name = planName.strip();
        if (!LocalPlans.validName(name)) { notice(tr("settings.plans.invalid"), RED); return; }
        if (!Setting.problem(draft).isEmpty()) { notice(problem, RED); return; }
        if (plans.contains(name) && !replaceName.equals(name)) {
            deleteName = "";
            replaceName = name;
            notice(tr("settings.plans.overwrite"), GOLD);
            rebuildWidgets();
            return;
        }
        if (plans.size() >= LocalPlans.LIMIT && !plans.contains(name)) {
            notice(tr("settings.plans.full", LocalPlans.LIMIT), RED);
            return;
        }
        try {
            LocalPlans.save(name, List.copyOf(draft), replaceName.equals(name));
            planName = "";
            notice(tr("settings.plans.saved", name), TEAL);
        } catch (IOException | IllegalArgumentException e) {
            notice(tr("settings.plans.error"), RED);
        }
        refreshPlans();
        int index = plans.indexOf(name);
        if (index >= 0 && planPage != index / localRows) {
            planPage = index / localRows;
            rebuildWidgets();
        }
    }

    private void deleteLocal(String name) {
        if (!deleteName.equals(name)) {
            replaceName = "";
            deleteName = name;
            notice(tr("settings.plans.deletePrompt", name), RED);
            rebuildWidgets();
            return;
        }
        try {
            LocalPlans.delete(name);
            notice(tr("settings.plans.deleted", name), TEAL);
        } catch (IOException | IllegalArgumentException e) {
            notice(tr("settings.plans.error"), RED);
        }
        refreshPlans();
    }

    private void readLocal(String name, boolean loadDraft) {
        if (loadDraft && !editable()) return;
        try {
            var values = mode == Mode.PREVIEW ? preview : LocalPlans.load(name);
            if (!Setting.problem(values).isEmpty()) throw new IllegalArgumentException();
            feedback = replaceName = deleteName = "";
            if (loadDraft) {
                replace(values);
                notice(tr("settings.plans.loaded"), GOLD);
                group = Setting.Group.MATCH;
                page = 0;
                switchTo(Mode.RULES);
            } else {
                preview = List.copyOf(values);
                previewName = name;
                previewPage = 0;
                switchTo(Mode.PREVIEW);
            }
        } catch (IOException | IllegalArgumentException e) {
            notice(tr("settings.plans.error"), RED);
            refreshPlans();
        }
    }

    private void planControls() {
        boolean inspecting = mode == Mode.PREVIEW;
        localRows = Math.max(1, inspecting ? (h - 104) / 14 : (h - 124) / 20);
        int size = inspecting ? RULES.size() : plans.size();
        localPages = Math.max(1, (size + localRows - 1) / localRows);
        if (inspecting) previewPage = Math.min(previewPage, localPages - 1);
        else planPage = Math.min(planPage, localPages - 1);
        int current = inspecting ? previewPage : planPage;
        button(8, h - 48, 19, 17, "<", WHITE, false, () -> flip(-1)).active = current > 0;
        button(62, h - 48, 19, 17, ">", WHITE, false, () -> flip(1)).active = current + 1 < localPages;
        if (inspecting) {
            if (editable()) button(w - 98, h - 48, 90, 18, tr("settings.plans.load"), TEAL, true,
                    () -> readLocal(previewName, true));
            return;
        }
        var label = Component.literal(tr("settings.plans.name"));
        nameInput = addRenderableWidget(new EditBox(font, x + 9, y + 33, w - 112, 18, label));
        nameInput.setMaxLength(24);
        nameInput.setHint(label);
        nameInput.setValue(planName);
        var write = button(w - 98, 32, 90, 20, tr(replaceName.isEmpty() ? "settings.plans.save"
                : "settings.plans.replace"), replaceName.isEmpty() ? TEAL : GOLD, true, this::saveLocal);
        nameInput.setResponder(name -> {
            planName = name;
            feedback = replaceName = "";
            write.setMessage(Component.literal(tr("settings.plans.save")));
            write.accent = TEAL;
        });
        for (int i = current * localRows; i < Math.min(size, (current + 1) * localRows); i++) {
            String name = plans.get(i);
            int top = 66 + i % localRows * 20;
            button(w - 161, top, 49, 17, tr("settings.plans.view"), WHITE, false, () -> readLocal(name, false))
                    .setTooltip(Tooltip.create(Component.literal(name)));
            button(w - 109, top, 49, 17, tr("settings.plans.load"), TEAL, false,
                    () -> readLocal(name, true)).active = editable();
            boolean removing = deleteName.equals(name);
            button(w - 57, top, 49, 17, tr(removing ? "settings.plans.remove" : "settings.plans.delete"),
                    RED, removing, () -> deleteLocal(name));
        }
    }

    private void drawPlans(GuiGraphics g) {
        boolean inspecting = mode == Mode.PREVIEW;
        int current = inspecting ? previewPage : planPage;
        String numbers = (current + 1) + "/" + localPages;
        text(g, numbers, 44 - font.width(numbers) / 2, h - 44, MUTED);
        if (inspecting) {
            text(g, fit(font, previewName, w - 20), 10, 34, GOLD);
            for (int i = current * localRows; i < Math.min(RULES.size(), (current + 1) * localRows); i++) {
                Setting s = RULES.get(i);
                int top = 49 + i % localRows * 14;
                g.fill(x + 8, y + top, x + w - 8, y + top + 13, i % 2 == 0 ? TILE : PANEL);
                String section = tr("settings.group." + s.group.name().toLowerCase(Locale.ROOT));
                String val = s == Setting.DRAGON && Setting.COUNTER.get(preview) == 1
                        ? tr("settings.counter.noDragon") : value(s, s.get(preview));
                text(g, fit(font, section, 57), 13, top + 3, MUTED);
                text(g, fit(font, name(s), w - 93 - font.width(val)), 75, top + 3, WHITE);
                text(g, val, w - 13 - font.width(val), top + 3, TEAL);
            }
        } else {
            if (plans.isEmpty()) text(g, tr("settings.plans.empty"), 10, 71, MUTED);
            for (int i = current * localRows; i < Math.min(plans.size(), (current + 1) * localRows); i++) {
                int top = 66 + i % localRows * 20;
                g.fill(x + 8, y + top, x + w - 164, y + top + 17, i % 2 == 0 ? TILE : PANEL);
                String name = plans.get(i);
                text(g, fit(font, name, w - 184), 14, top + 5, name.equals(deleteName) ? RED : WHITE);
            }
            String count = plans.size() + "/" + LocalPlans.LIMIT;
            text(g, count, w - font.width(count) - 9, h - 44, MUTED);
        }
        String help = tr(editable() ? "settings.plans.tip" : "settings.plans.read");
        text(g, fit(font, feedback.isEmpty() ? help : feedback, w - 16), 8, h - 18,
                feedback.isEmpty() ? MUTED : feedbackColor);
    }

    private void presets() {
        int size = (h - 66) / Setting.Preset.values().length;
        for (Setting.Preset preset : Setting.Preset.values()) {
            var values = Setting.preset(preset);
            String key = "settings.preset." + preset.name().toLowerCase(Locale.ROOT);
            String label = tr(key);
            String stats = tr("settings.preset.meta", Setting.LEAD.get(values), Setting.START.get(values),
                    Setting.AMMO.get(values));
            String summary = clock(Setting.DURATION.get(values)) + "   " + tr(key + ".help");
            addRenderableWidget(new Control(font, x + 8, y + 56 + size * preset.ordinal(), w - 16, size - 3,
                    label + "   " + summary, TEAL, false, () -> {
                if (!editable()) return;
                replace(values);
                if (changed > 0) notice(tr("settings.preset.applied", label), GOLD);
                group = Setting.Group.MATCH;
                page = 0;
                switchTo(Mode.RULES);
            }) {
                @Override
                protected void renderWidget(GuiGraphics g, int mx, int my, float delta) {
                    g.fill(getX(), getY(), getRight(), getBottom(), isHoveredOrFocused() ? LINE : TILE);
                    g.fill(getX(), getY(), getX() + 2, getBottom(), draft.equals(values) ? GOLD : TEAL);
                    g.drawString(font, label, getX() + 8, getY() + height / 2 - 11, WHITE, false);
                    g.drawString(font, stats, getRight() - font.width(stats) - 8, getY() + height / 2 - 11, GOLD, false);
                    g.drawString(font, fit(font, summary, width - 16), getX() + 8, getY() + height / 2 + 3, MUTED, false);
                }
            });
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        g.fillGradient(0, 0, width, height, 0x51040a10, 0x99040a10);
        g.fill(x + 2, y + 3, x + w + 2, y + h + 3, 0x66000000);
        g.fill(x, y, x + w, y + h, 0xf90b141a);
        g.fill(x, y, x + w, y + 25, PANEL);
        g.fill(x, y, x + 3, y + 25, TEAL);
        reticle(g, x + 16, y + 12, TEAL);
        boolean local = mode == Mode.PLANS || mode == Mode.PREVIEW;
        text(g, tr(local ? "settings.plans" : mode == Mode.PRESETS ? "settings.presets" : "settings"), 30, 9, WHITE);
        String status = !editor() ? tr("settings.read") : pending > 0 ? tr("settings.saving") :
                conflict() ? tr("settings.changed") : changed > 0 ? tr("settings.draft", changed) : tr("settings.edit");
        text(g, status, w - 68 - font.width(status), 9, changed > 0 ? GOLD : MUTED);
        if (local) drawPlans(g);
        else if (mode == Mode.LEAVE) {
            text(g, tr("settings.discard.prompt"), 13, h / 2 - 23, WHITE);
        } else if (mode == Mode.PRESETS) {
            text(g, tr("settings.presets.tip"), 10, 37, GOLD);
        } else {
            details(g, mx, my);
        }
    }

    private void details(GuiGraphics g, int mx, int my) {
        int n = Setting.Group.values().length;
        for (Setting.Group category : modified) {
            int left = x + 8 + (w - 14) * category.ordinal() / n;
            int right = x + 6 + (w - 14) * (category.ordinal() + 1) / n;
            g.fill(left, y + 50, right, y + 52, invalidGroups.contains(category) ? RED : GOLD);
        }
        Setting selected = rows.getFirst().rule;
        for (Line row : rows) {
            Setting s = row.rule;
            int top = row.top;
            boolean hover = mx >= x + 8 && mx < x + w - 8 && my >= y + top && my < y + top + 19;
            boolean focus = row.field != null && row.field.isFocused();
            if (hover || focus) selected = s;
            int tint = flagged(s) ? RED : s.get(draft) != s.get(baseline) ? GOLD : WHITE;
            if (row.field != null) row.field.setTextColor(tint);
            g.fill(x + 8, y + top, x + w - 8, y + top + 19, hover || focus ? TILE : PANEL);
            if (tint != WHITE) g.fill(x + 8, y + top, x + 10, y + top + 19, tint);
            String label = s == Setting.DRAGON && unlimited() ? tr("settings.dragon.goal") : name(s);
            if (lives(s) && editable()) label += "   " + tr(s == Setting.HUNTER_LIVES && counter()
                    ? "settings.counter.lives" : "settings.lives.hint");
            if (inactive(s)) label += "  " + tr("settings.inactive");
            String suffix = editable() ? unit(s) : value(s, s.get(draft));
            if (s == Setting.DURATION && editable() && unlimited()) suffix = "";
            if (s == Setting.DRAGON && unlimited() && !editable()) suffix = tr("settings.dragon.locked");
            if (s == Setting.DRAGON && counter() && !editable()) suffix = tr("settings.counter.noDragon");
            int tx = w - (editable() ? 142 : 15) - font.width(suffix);
            text(g, suffix, tx, top + 6, editable() ? MUTED : TEAL);
            if (s == Setting.ALERT && editable()) tx = w - 210;
            if (s == Setting.DURATION) {
                if (editable()) tx = w - 212;
                if (!flagged(s) && (!unlimited() || editable())) {
                    String preview = label + "   " + (unlimited() ? tr("settings.unlimited") : clock(s.get(draft)));
                    if (font.width(preview) <= tx - 18) label = preview;
                }
            }
            text(g, fit(font, label, tx - 18), 14, top + 6, tint);
            // Do not pop a tooltip over the controls when a panel opens with the pointer centered.
            if (hover && mx < x + Math.min(tx, 18 + font.width(label)) && !focus) {
                setTooltipForNextRenderPass(font.split(Component.literal(name(s) + "\n" +
                        tr("rule." + s.key + ".help") + "\n" + limits(s)), Math.min(210, width - 35)));
            }
        }
        if (showPagination()) {
            String pageNumber = (page + 1) + "/" + pages;
            text(g, pageNumber, 40 - font.width(pageNumber) / 2, h - 67, MUTED);
        }
        if (group == Setting.Group.BOTS) drawBotSummary(g, selected);
        else if (group == Setting.Group.INTEL && pages == 1) drawIntelSummary(g);
        else {
            String range = selected == Setting.LOADOUT && editable() ? tr("settings.cycle") : limits(selected);
            text(g, fit(font, range, w - 92), 82, h - 67, MUTED);
        }
        String hint;
        int color;
        if (conflict() && pending == 0) { hint = tr("settings.conflict"); color = RED; }
        else if (!problem.isEmpty()) { hint = problem; color = RED; }
        else if (!feedback.isEmpty()) { hint = feedback; color = feedbackColor; }
        else {
            hint = tr(!editor() ? playing(latest) ? "settings.locked" : "settings.host" :
                    changed > 0 ? "settings.recheck" : "settings.ready");
            color = changed > 0 ? GOLD : MUTED;
        }
        text(g, fit(font, hint, w - 16), 8, h - 46, color);
        if (!editor()) text(g, fit(font, tr("rule." + selected.key + ".help"), w - 92), 84, h - 23, WHITE);
    }

    private void drawIntelSummary(GuiGraphics g) {
        int top = rows.getLast().top() + 24;
        if (top + 32 <= h - 72) {
            int hunter = Setting.SIGNALS.get(draft) + 2 * Setting.COMPASS.get(draft);
            int runner = Setting.REVERSE_TRACK.get(draft);
            for (int i = 0; i < 2; i++) {
                int y1 = top + i * 16;
                g.fill(x + 8, y + y1, x + w - 8, y + y1 + 15, PANEL);
                String label = tr(i == 0 ? "settings.intel.hunters" : "settings.intel.runners");
                text(g, label, 14, y1 + 4, i == 0 ? RED : TEAL);
                String mode = value(Setting.REVERSE_TRACK, i == 0 ? hunter : runner);
                text(g, mode, w - 14 - font.width(mode), y1 + 4, WHITE);
            }
        }
        int radius = Setting.ALERT_RADIUS.get(draft);
        String help = Setting.ALERT.get(draft) == 0 || invalid(Setting.ALERT_RADIUS)
                ? tr("settings.intel.shared") : tr("settings.intel.bands", radius);
        text(g, fit(font, help, w - 16), 8, h - 67, MUTED);
    }

    /** Six slots in the same team colors as the roster. Blank and out-of-range edits stay invalid. */
    private void drawBotSummary(GuiGraphics g, Setting selected) {
        // Wider panels have room for help without hovering over the rule label.
        int top = rows.getLast().top() + 25;
        if (editor() && top + 33 <= h - 74) {
            var lines = font.split(Component.literal(tr("rule." + selected.key + ".help")), w - 34);
            if (top + lines.size() * 11 + 8 <= h - 74) {
                g.fill(x + 8, y + top, x + w - 8, y + top + lines.size() * 11 + 8, PANEL);
                for (int i = 0; i < lines.size(); i++)
                    g.drawString(font, lines.get(i), x + 16, y + top + 5 + 11 * i, MUTED, false);
            }
        }
        boolean enabled = Setting.BOTS.get(draft) != 0;
        int hunters = Setting.BOT_HUNTERS.get(draft);
        int runners = Setting.BOT_RUNNERS.get(draft);
        boolean valid = !invalidGroups.contains(Setting.Group.BOTS);
        int total = hunters + runners;
        int offset = pages > 1 ? 74 : 0;
        for (int slot = 0; slot < Setting.MAX_BOTS; slot++) {
            int color = !enabled || !valid || slot >= total ? LINE : slot < hunters ? RED : TEAL;
            int left = x + offset + 8 + slot * 10;
            g.fill(left, y + h - 67, left + 8, y + h - 59, color);
        }
        String count = (valid ? Integer.toString(enabled ? total : 0) : "–") + "/" + Setting.MAX_BOTS;
        text(g, count, offset + 76, h - 67, valid ? WHITE : RED);
        String summary = enabled ? tr("settings.bots.summary", hunters, runners) : tr("settings.bots.off");
        if (valid) text(g, fit(font, summary, w - offset - 118), offset + 110, h - 67, MUTED);
    }

    private void text(GuiGraphics g, String text, int dx, int dy, int color) {
        g.drawString(font, text, x + dx, y + dy, color, false);
    }

    private boolean flip(int direction) {
        if (mode == Mode.PLANS || mode == Mode.PREVIEW) {
            int next = (mode == Mode.PLANS ? planPage : previewPage) + direction;
            if (next < 0 || next >= localPages) return false;
            if (mode == Mode.PLANS) planPage = next;
            else previewPage = next;
            feedback = replaceName = deleteName = "";
            rebuildWidgets();
            return true;
        }
        if (mode != Mode.RULES || page + direction < 0 || page + direction >= pages) return false;
        page += direction;
        rebuildWidgets();
        return true;
    }

    @Override
    public void onClose() {
        if (pending > 0) return;
        if (mode == Mode.PREVIEW) switchTo(Mode.PLANS);
        else if (mode != Mode.RULES) {
            feedback = "";
            switchTo(Mode.RULES);
        }
        else if (changed > 0) switchTo(Mode.LEAVE);
        else parent.resume(latest);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_PAGE_UP) return flip(-1);
        if (key == GLFW.GLFW_KEY_PAGE_DOWN) return flip(1);
        if (mode == Mode.PLANS && nameInput.isFocused() && key != GLFW.GLFW_KEY_ESCAPE)
            return super.keyPressed(key, scan, modifiers);
        if (key == GLFW.GLFW_KEY_ESCAPE || ManhuntClient.matches(key, scan) ||
                minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        return vertical != 0 && flip(vertical > 0 ? -1 : 1);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
