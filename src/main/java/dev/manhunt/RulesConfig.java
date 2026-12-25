package dev.manhunt;

import net.neoforged.neoforge.common.ModConfigSpec;

final class RulesConfig {
    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();
    static final ModConfigSpec.IntValue DURATION = value("durationSeconds", 1200, 30, 14400);
    static final ModConfigSpec.IntValue LEAD = value("headStartSeconds", 30, 1, 600);
    static final ModConfigSpec.IntValue RESPAWN = value("respawnSeconds", 15, 1, 300);
    static final ModConfigSpec.IntValue SHIELD = value("protectionSeconds", 4, 0, 30);
    static final ModConfigSpec.IntValue GRACE = value("disconnectSeconds", 90, 5, 600);
    static final ModConfigSpec.IntValue PING = value("signalIntervalSeconds", 20, 5, 180);
    static final ModConfigSpec.IntValue DELAY = value("signalDelaySeconds", 6, 1, 60);
    static final ModConfigSpec.IntValue PURSUIT = value("pursuitDistance", 160, 0, 5000);
    static final ModConfigSpec.IntValue DECOY = value("decoyCost", 45, 0, 1000);
    static final ModConfigSpec.IntValue START = value("startingCP", 80, 0, 10000);
    static final ModConfigSpec.IntValue CAP = value("walletCap", 450, 50, 10000);
    static final ModConfigSpec.IntValue BOUNTY = value("playerReward", 35, 0, 500);
    static final ModConfigSpec.IntValue MOB = value("monsterReward", 5, 0, 100);
    static final ModConfigSpec.IntValue PASSIVE = value("incomePer30Seconds", 6, 0, 100);
    static final ModConfigSpec.IntValue RESCUE = value("rescueCooldownSeconds", 90, 10, 600);
    static final ModConfigSpec.IntValue SALES = value("saleCapPerMinute", 120, 0, 2000);
    static final ModConfigSpec.IntValue REPEAT = value("sameVictimCooldownSeconds", 120, 0, 1800);
    static final ModConfigSpec.IntValue FARM = value("mobCapPerMinute", 40, 0, 500);
    static final ModConfigSpec.IntValue REST = value("regenDelaySeconds", 10, 1, 180);
    static final ModConfigSpec.IntValue REGEN = value("regenHPPerSecond", 2, 0, 20);
    static final ModConfigSpec.IntValue HEALTH = value("maxHP", 100, 20, 500);
    static final ModConfigSpec.BooleanValue FRIENDLY = B.define("friendlyFire", false);
    static final ModConfigSpec.DoubleValue DAMAGE = B.defineInRange("gunDamageScale", 1.0, 0.1, 5.0);
    static final ModConfigSpec.DoubleValue COST = B.defineInRange("shopPriceScale", 1.0, 0.1, 10.0);
    static final ModConfigSpec SPEC = B.build();

    private static ModConfigSpec.IntValue value(String name, int def, int min, int max) {
        return B.defineInRange(name, def, min, max);
    }

    static Match.Rules read() {
        return new Match.Rules(DURATION.get(), LEAD.get(), RESPAWN.get(), SHIELD.get(), GRACE.get(),
                PING.get(), DELAY.get(), Math.min(START.get(), CAP.get()), CAP.get(), BOUNTY.get(),
                MOB.get(), PASSIVE.get(), RESCUE.get(), SALES.get(), REPEAT.get(), FARM.get(), REST.get(), REGEN.get());
    }
}
