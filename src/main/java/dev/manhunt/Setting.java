package dev.manhunt;

import java.util.ArrayList;
import java.util.List;

/**
 * Schema shared by the screen, the bounded update packet and the server's TOML adapter.
 * Ordinals are part of the network protocol. Bump Wire's version when the layout changes.
 * Multipliers are edited as integer percentages to avoid floating-point drift.
 */
public enum Setting {
    DURATION("durationSeconds", Group.MATCH, Unit.SECONDS, 1200, 0, 14400, 60),
    HEALTH("maxHP", Group.MATCH, Unit.HP, 100, 20, 500, 10),
    LEAD("headStartSeconds", Group.MATCH, Unit.SECONDS, 30, 0, 600, 5),
    DRAGON("dragonVictory", Group.MATCH, Unit.TOGGLE, 1, 0, 1, 1),
    COUNTER("counterHunt", Group.MATCH, Unit.TOGGLE, 0, 0, 1, 1),
    GRACE("disconnectSeconds", Group.MATCH, Unit.SECONDS, 90, 5, 600, 5),
    EXTRA_LEAD("extraHeadStart", Group.MATCH, Unit.SECONDS, 5, 0, 60, 1),
    EXTRA_CP("extraRunnerCP", Group.MATCH, Unit.CP, 15, 0, 500, 5),

    RUNNER_LIVES("runnerLives", Group.RESPAWN, Unit.COUNT, 1, 0, 50, 1),
    HUNTER_LIVES("hunterLives", Group.RESPAWN, Unit.COUNT, 0, 0, 50, 1),
    RUNNER_RESPAWN("runnerRespawnSeconds", Group.RESPAWN, Unit.SECONDS, 20, 1, 300, 1),
    RESPAWN("respawnSeconds", Group.RESPAWN, Unit.SECONDS, 15, 1, 300, 1),
    SHIELD("protectionSeconds", Group.RESPAWN, Unit.SECONDS, 4, 0, 30, 1),
    REINFORCE("nearbyRespawn", Group.RESPAWN, Unit.TOGGLE, 1, 0, 1, 1),
    RUNNER_SHIELD("runnerProtectionSeconds", Group.RESPAWN, Unit.SECONDS, 6, 0, 30, 1),
    RUNNER_DROP("runnerDrops", Group.RESPAWN, Unit.TOGGLE, 0, 0, 1, 1),
    HUNTER_DROP("hunterDrops", Group.RESPAWN, Unit.TOGGLE, 0, 0, 1, 1),
    REISSUE("respawnKit", Group.RESPAWN, Unit.TOGGLE, 1, 0, 1, 1),

    DAMAGE("gunDamageScale", Group.COMBAT, Unit.PERCENT, 100, 10, 500, 5),
    HEADSHOT("headshotBonusPercent", Group.COMBAT, Unit.PERCENT, 100, 0, 300, 10),
    FRIENDLY("friendlyFire", Group.COMBAT, Unit.TOGGLE, 0, 0, 1, 1),
    REST("regenDelaySeconds", Group.COMBAT, Unit.SECONDS, 10, 1, 180, 1),
    REGEN("regenHPPerSecond", Group.COMBAT, Unit.HP, 2, 0, 20, 1),
    HUNGER("regenMinFood", Group.COMBAT, Unit.COUNT, 6, 0, 20, 1),

    SIGNALS("delayedTracking", Group.TRACKING, Unit.TOGGLE, 1, 0, 1, 1),
    COMPASS("trackerCompass", Group.TRACKING, Unit.TOGGLE, 0, 0, 1, 1),
    COMPASS_INTERVAL("compassIntervalSeconds", Group.TRACKING, Unit.SECONDS, 1, 1, 60, 1),
    PING("signalIntervalSeconds", Group.TRACKING, Unit.SECONDS, 20, 5, 180, 5),
    DELAY("signalDelaySeconds", Group.TRACKING, Unit.SECONDS, 6, 1, 60, 1),
    GRID("signalGridBlocks", Group.TRACKING, Unit.BLOCKS, 16, 4, 128, 4),
    DECOY("decoyCost", Group.TRACKING, Unit.CP, 45, 0, 1000, 5),
    DECOY_REST("decoyCooldownSeconds", Group.TRACKING, Unit.SECONDS, 100, 0, 600, 5),
    PURSUIT("pursuitDistance", Group.TRACKING, Unit.BLOCKS, 160, 0, 5000, 10),
    SPEED("pursuitSpeedPercent", Group.TRACKING, Unit.PERCENT, 18, 0, 100, 2),
    SPRINT_REST("pursuitRestSeconds", Group.TRACKING, Unit.SECONDS, 10, 0, 120, 1),

    START("startingCP", Group.ECONOMY, Unit.CP, 80, 0, 10000, 10),
    CAP("walletCap", Group.ECONOMY, Unit.CP, 2500, 50, 10000, 50),
    BOUNTY("playerReward", Group.ECONOMY, Unit.CP, 35, 0, 500, 5),
    REPEAT("sameVictimCooldownSeconds", Group.ECONOMY, Unit.SECONDS, 120, 0, 1800, 10),
    MOB("monsterReward", Group.ECONOMY, Unit.CP, 5, 0, 100, 1),
    FARM("mobCapPerMinute", Group.ECONOMY, Unit.CP, 40, 0, 500, 5),
    SALES("saleCapPerMinute", Group.ECONOMY, Unit.CP, 120, 0, 2000, 10),
    PASSIVE("incomePer30Seconds", Group.ECONOMY, Unit.CP, 6, 0, 100, 1),
    FEE("deathLossPercent", Group.ECONOMY, Unit.PERCENT, 20, 0, 100, 5),
    FEE_CAP("deathLossCap", Group.ECONOMY, Unit.CP, 20, 0, 10000, 5),

    AMMO("startingAmmo", Group.SUPPLY, Unit.COUNT, 60, 0, 180, 15),
    STEAK("startingFood", Group.SUPPLY, Unit.COUNT, 8, 0, 64, 1),
    BLOCKS("startingBlocks", Group.SUPPLY, Unit.COUNT, 24, 0, 64, 4),
    BONUS_KIT("kitBonusItem", Group.SUPPLY, Unit.TOGGLE, 1, 0, 1, 1),
    COST("shopPriceScale", Group.SUPPLY, Unit.PERCENT, 100, 10, 1000, 5),
    RESCUE("rescueCooldownSeconds", Group.SUPPLY, Unit.SECONDS, 90, 10, 600, 5),
    RESCUE_AMMO("rescueRounds", Group.SUPPLY, Unit.COUNT, 15, 1, 36, 1),
    REPLACEMENT("allowReplacement", Group.SUPPLY, Unit.TOGGLE, 1, 0, 1, 1),
    LOADOUT("startingLoadout", Group.SUPPLY, Unit.LOADOUT, 0, 0, 5, 1),
    PISTOL_TIME("pistolOnlySeconds", Group.SUPPLY, Unit.SECONDS, 60, 0, 14400, 15),

    BOTS("botsEnabled", Group.BOTS, Unit.TOGGLE, 0, 0, 1, 1),
    BOT_HUNTERS("botHunters", Group.BOTS, Unit.COUNT, 1, 0, 6, 1),
    BOT_RUNNERS("botRunners", Group.BOTS, Unit.COUNT, 0, 0, 6, 1),
    BOT_SKILL("botSkill", Group.BOTS, Unit.SKILL, 1, 0, 2, 1),
    BOT_MINING("botMining", Group.BOTS, Unit.TOGGLE, 1, 0, 1, 1),
    BOT_DIG("botDig", Group.BOTS, Unit.TOGGLE, 0, 0, 1, 1),
    BOT_BRIDGE("botBridge", Group.BOTS, Unit.TOGGLE, 1, 0, 1, 1),
    BOT_SHOP("botShop", Group.BOTS, Unit.TOGGLE, 1, 0, 1, 1),

    REVERSE_TRACK("runnerTracking", Group.INTEL, Unit.REVERSE, 0, 0, 3, 1),
    ALERT("hunterAlert", Group.INTEL, Unit.ALERT, 0, 0, 2, 1),
    ALERT_RADIUS("hunterAlertRadius", Group.INTEL, Unit.BLOCKS, 100, 8, 128, 4);

    public enum Group { MATCH, RESPAWN, COMBAT, TRACKING, INTEL, ECONOMY, SUPPLY, BOTS }
    public enum Unit { SECONDS, HP, CP, BLOCKS, PERCENT, COUNT, TOGGLE, LOADOUT, SKILL, REVERSE, ALERT }
    public enum Preset { STANDARD, BLITZ, ENDURANCE, HARDCORE }

    public static final int MIN_TIMED_SECONDS = 30;
    public static final int MAX_BOTS = BOT_HUNTERS.max;
    public final String key;
    public final Group group;
    public final Unit unit;
    public final int def, min, max, step;
    private static final List<Setting> ALL = List.of(values());

    Setting(String key, Group group, Unit unit, int def, int min, int max, int step) {
        this.key = key;
        this.group = group;
        this.unit = unit;
        this.def = def;
        this.min = min;
        this.max = max;
        this.step = step;
    }

    public int get(List<Integer> values) { return values.get(ordinal()); }

    public boolean accepts(int value) {
        return value >= min && value <= max && (this != DURATION || value == 0 || value >= MIN_TIMED_SECONDS);
    }

    public static boolean validBotCount(List<Integer> values) {
        int total = BOT_HUNTERS.get(values) + BOT_RUNNERS.get(values);
        return total <= MAX_BOTS && (total > 0 || BOTS.get(values) == 0);
    }

    public static String problem(List<Integer> values) {
        if (values == null || values.size() != ALL.size()) return "range";
        for (Setting rule : ALL) {
            Integer v = values.get(rule.ordinal());
            if (v == null || !rule.accepts(v)) return "range";
        }
        if (COUNTER.get(values) != 0 && (DURATION.get(values) == 0 || HUNTER_LIVES.get(values) == 0))
            return "counter";
        if (DURATION.get(values) == 0 && DRAGON.get(values) == 0) return "dragon";
        if (START.get(values) > CAP.get(values)) return "wallet";
        if (DELAY.get(values) >= PING.get(values)) return "interval";
        if (!validBotCount(values)) return "bots";
        return "";
    }

    public static List<Integer> preset(Preset preset) {
        var v = new ArrayList<>(ALL.stream().map(r -> r.def).toList());
        switch (preset) {
            case STANDARD -> {}
            case BLITZ -> {
                v.set(DURATION.ordinal(), 480);
                v.set(LEAD.ordinal(), 15);
                v.set(RESPAWN.ordinal(), 8);
                v.set(PING.ordinal(), 12);
                v.set(DELAY.ordinal(), 3);
                v.set(AMMO.ordinal(), 120);
                v.set(START.ordinal(), 120);
                v.set(PASSIVE.ordinal(), 10);
            }
            case ENDURANCE -> {
                v.set(DURATION.ordinal(), 2700);
                v.set(LEAD.ordinal(), 60);
                v.set(PING.ordinal(), 30);
                v.set(DELAY.ordinal(), 10);
                v.set(GRID.ordinal(), 32);
                v.set(RESPAWN.ordinal(), 20);
                v.set(SALES.ordinal(), 180);
                v.set(DECOY_REST.ordinal(), 75);
            }
            case HARDCORE -> {
                v.set(DURATION.ordinal(), 900);
                v.set(HUNTER_LIVES.ordinal(), 3);
                v.set(REGEN.ordinal(), 0);
                v.set(SHIELD.ordinal(), 2);
                v.set(AMMO.ordinal(), 30);
                v.set(PASSIVE.ordinal(), 0);
                v.set(FRIENDLY.ordinal(), 1);
                v.set(REPLACEMENT.ordinal(), 0);
            }
        }
        return List.copyOf(v);
    }
}
