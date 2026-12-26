package dev.manhunt;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/** Adapts UI integers to the existing flat SERVER config without changing old key types. */
final class RulesConfig {
    private static final EnumMap<Setting, ModConfigSpec.ConfigValue<?>> FIELDS = new EnumMap<>(Setting.class);
    static final ModConfigSpec SPEC;

    static {
        var builder = new ModConfigSpec.Builder();
        for (Setting s : Setting.values()) {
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
        if (duration == 0) values.set(Setting.DRAGON.ordinal(), 1);
        else if (!Setting.DURATION.accepts(duration)) values.set(Setting.DURATION.ordinal(), Setting.MIN_TIMED_SECONDS);
        // Preserve the effective limits of pre-0.2 files with inconsistent settings.
        values.set(Setting.START.ordinal(), Math.min(Setting.START.get(values), Setting.CAP.get(values)));
        values.set(Setting.PING.ordinal(), Math.max(Setting.PING.get(values), Setting.DELAY.get(values) + 1));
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
