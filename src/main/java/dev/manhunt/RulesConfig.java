package dev.manhunt;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/** Adapts UI integers to the existing flat SERVER config without changing old key types. */
final class RulesConfig {
    private static final EnumMap<Setting, ModConfigSpec.ConfigValue<?>> FIELDS = new EnumMap<>(Setting.class);
    static final ModConfigSpec SPEC;

    static {
        var builder = new ModConfigSpec.Builder();
        JsonObject language = bundledLanguage();
        for (Setting s : Setting.values()) {
            // NeoForge validates comments as well as values and replaces any unregistered text.
            String key = "taczmanhunt.ui.rule." + s.key;
            builder.comment(" " + language.get(key).getAsString() + " · "
                    + language.get(key + ".help").getAsString().replace("%%", "%"));
            if (s == Setting.LOADOUT)
                builder.comment(" 0 职业自选，1 Glock 17，2 M1911，3 M4A1，4 MP5A5，5 AK-47。");
            if (s == Setting.BOT_SKILL) builder.comment(" 0 简单，1 标准，2 困难。");
            if (s == Setting.REVERSE_TRACK) builder.comment(" 0 关闭，1 延迟定位，2 传统指南针，3 两者都开。");
            if (s == Setting.ALERT) builder.comment(" 0 关闭，1 分级提醒，2 方位与距离段。");
            if (s.unit == Setting.Unit.TOGGLE) {
                FIELDS.put(s, builder.define(s.key, s.def != 0));
            } else if (s == Setting.COST || s == Setting.DAMAGE) {
                FIELDS.put(s, builder.defineInRange(s.key, s.def / 100.0, s.min / 100.0, s.max / 100.0));
            } else {
                FIELDS.put(s, builder.defineInRange(s.key, s.def, s.min, s.max));
            }
        }
        SPEC = builder.build();
    }

    // Read the built-in resource directly. Dedicated servers have no client language manager.
    private static JsonObject bundledLanguage() {
        try (var stream = RulesConfig.class.getResourceAsStream("/assets/taczmanhunt/lang/zh_cn.json")) {
            if (stream == null) throw new IllegalStateException("Missing bundled zh_cn.json");
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    static Match.Rules read() {
        List<Integer> values = new ArrayList<>(FIELDS.size());
        FIELDS.forEach((s, entry) -> {
            int value = switch (entry) {
                case ModConfigSpec.BooleanValue b -> b.get() ? 1 : 0;
                case ModConfigSpec.DoubleValue d -> Double.isFinite(d.get()) ? (int)Math.round(100 * d.get()) : s.def;
                default -> ((Number)entry.get()).intValue();
            };
            values.add(Math.clamp(value, s.min, s.max));
        });
        // Manual TOML edits may bypass the editor's linked controls. Keep 1..29 timed,
        // and never let an old dragonVictory=false turn unlimited into a stalemate.
        int duration = Setting.DURATION.get(values);
        if (!Setting.DURATION.accepts(duration)) values.set(Setting.DURATION.ordinal(), Setting.MIN_TIMED_SECONDS);
        if (Setting.COUNTER.get(values) == 1) {
            if (duration == 0) values.set(Setting.DURATION.ordinal(), Setting.DURATION.def);
            if (Setting.HUNTER_LIVES.get(values) == 0) values.set(Setting.HUNTER_LIVES.ordinal(), 1);
        } else if (duration == 0) values.set(Setting.DRAGON.ordinal(), 1);
        // Preserve the effective limits of pre-0.2 files with inconsistent settings.
        values.set(Setting.START.ordinal(), Math.min(Setting.START.get(values), Setting.CAP.get(values)));
        values.set(Setting.PING.ordinal(), Math.max(Setting.PING.get(values), Setting.DELAY.get(values) + 1));
        // For hand-edited TOML, reserve hunter slots first. Never add bots to an empty roster.
        int hunters = Setting.BOT_HUNTERS.get(values);
        int runners = Math.min(Setting.BOT_RUNNERS.get(values), Setting.MAX_BOTS - hunters);
        values.set(Setting.BOT_RUNNERS.ordinal(), runners);
        if (hunters + runners == 0) values.set(Setting.BOTS.ordinal(), 0);
        return new Match.Rules(values);
    }

    private static void set(Match.Rules rules) {
        FIELDS.forEach((s, entry) -> {
            int v = rules.get(s);
            switch (entry) {
                case ModConfigSpec.BooleanValue b -> b.set(v != 0);
                case ModConfigSpec.DoubleValue d -> d.set(v / 100.0);
                case ModConfigSpec.IntValue i -> i.set(v);
                default -> throw new IllegalStateException("Unsupported config value: " + s.key);
            }
        });
    }

    /** Server thread, after permission, revision, phase and full-schema validation. */
    static void save(Match.Rules next) {
        if (!SPEC.isLoaded()) throw new IllegalStateException("No server config loaded");
        Match.Rules old = read();
        try {
            set(next);
            SPEC.save();
        } catch (RuntimeException failure) {
            try { set(old); } catch (RuntimeException rollback) { failure.addSuppressed(rollback); }
            throw failure;
        }
    }
}
