package dev.manhunt;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.manhunt.Match.Alert;
import dev.manhunt.Match.Rules;
import dev.manhunt.Match.Seat;

import static dev.manhunt.Setting.*;

/**
 * Standalone Java 21 regression tests. Run from the project root:
 * javac --release 21 -encoding UTF-8 -Xlint:all -Werror -d build/logic src/main/java/dev/manhunt/Setting.java src/main/java/dev/manhunt/Match.java src/main/java/dev/manhunt/View.java src/main/java/dev/manhunt/ArmsMarket.java src/main/java/dev/manhunt/AttachmentIndex.java src/main/java/dev/manhunt/Catalog.java src/main/java/dev/manhunt/MobRewards.java verification/logic/dev/manhunt/MatchTest.java
 * java -cp build/logic dev.manhunt.MatchTest
 */
public final class MatchTest {
    private static final Rules DEFAULT = new Rules(Setting.preset(Preset.STANDARD));
    private static int checks;

    public static void main(String[] args) {
        List<Runnable> scenarios = List.of(MatchTest::configuration, MatchTest::presets,
                MatchTest::options, MatchTest::lobby, MatchTest::teamBalance, MatchTest::economy,
                MatchTest::market, MatchTest::bounties, MatchTest::fixedLoadout,
                MatchTest::respawnAndRewards, MatchTest::limitedLives, MatchTest::unlimitedLives,
                MatchTest::disconnects, MatchTest::victory, MatchTest::timeoutDuringRespawn,
                MatchTest::unlimitedChase, MatchTest::dragonCredit, MatchTest::rematch,
                MatchTest::counterOpening, MatchTest::counterVictory, MatchTest::tracking, MatchTest::alerts,
                MatchTest::botLobby, MatchTest::botCombat, MatchTest::botVictory);
        scenarios.forEach(Runnable::run);
        System.out.println("PASS MatchTest: " + scenarios.size() + " scenarios, " + checks + " checks");
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
        checks++;
    }

    private static Rules rules(Map<Setting, Integer> overrides) {
        var values = new ArrayList<>(DEFAULT.values());
        overrides.forEach((setting, value) -> values.set(setting.ordinal(), value));
        return new Rules(values);
    }

    private static void invalid(List<Integer> values, String problem) {
        check(Setting.problem(values).equals(problem), "wrong validation error for " + problem);
        try {
            new Rules(values);
            throw new AssertionError("invalid rules accepted: " + problem);
        } catch (IllegalArgumentException expected) {
            check(problem.equals(expected.getMessage()), "snapshot and schema disagree");
        }
    }

    private static void configuration() {
        var values = new ArrayList<>(DEFAULT.values());
        invalid(null, "range");
        invalid(values.subList(1, values.size()), "range");
        values.add(0);
        invalid(values, "range");
        values.removeLast();
        values.set(HEALTH.ordinal(), null);
        invalid(values, "range");
        values.set(HEALTH.ordinal(), HEALTH.def);
        var keys = new HashSet<String>();
        for (Setting setting : Setting.values()) {
            check(keys.add(setting.key) && setting.step > 0, "bad key or step: " + setting);
            check(DEFAULT.get(setting) == setting.def, "incorrect standard value: " + setting);
            values.set(setting.ordinal(), setting.min - 1);
            invalid(values, "range");
            values.set(setting.ordinal(), setting.max + 1);
            invalid(values, "range");
            values.set(setting.ordinal(), setting.def);
        }
        values.set(START.ordinal(), CAP.def + 1);
        invalid(values, "wallet");
        values.set(START.ordinal(), CAP.def);
        values.set(DELAY.ordinal(), PING.def);
        invalid(values, "interval");
        values.set(DELAY.ordinal(), PING.def - 1);
        Rules snapshot = new Rules(values);
        values.set(START.ordinal(), 0);
        check(snapshot.get(START) == CAP.def, "snapshot must not alias an editable list");
        try {
            snapshot.values().set(START.ordinal(), 0);
            throw new AssertionError("snapshot is mutable");
        } catch (UnsupportedOperationException expected) {
            check(snapshot.get(START) == CAP.def, "read-only accessor");
        }
        check(DEFAULT.get(HEALTH) == 100 && DEFAULT.factor(DAMAGE) == 1.0
                && DEFAULT.headshot(1.75f) == 1.75f, "100 HP with unmodified TaCZ damage");
        check(DEFAULT.gridCenter(-17) == -24 && DEFAULT.gridCenter(-1) == -8
                && DEFAULT.gridCenter(0) == 8 && DEFAULT.gridCenter(16) == 24, "grid floors negative coordinates");
        Rules custom = rules(Map.of(HEADSHOT, 50, DAMAGE, 75, COST, 125));
        check(custom.headshot(1.5f) == 1.25f && custom.factor(DAMAGE) == 0.75, "scale only bonus head damage");
        check(custom.prices(2) == 3 && rules(Map.of(COST, 10)).prices(2) == 1, "price rounding and floor");
        check(rules(Map.of(HEADSHOT, 0)).headshot(2) == 1, "headshot bonus disabled");
    }

    private static void presets() {
        var unique = new HashSet<Rules>();
        for (Preset preset : Preset.values()) {
            Rules rules = new Rules(Setting.preset(preset));
            check(unique.add(rules), "duplicate preset " + preset);
            Duel d = new Duel(rules);
            check(d.game.live() && d.game.clockSeconds() == rules.get(DURATION), "preset timer " + preset);
        }
        Rules blitz = new Rules(Setting.preset(Preset.BLITZ));
        Rules endurance = new Rules(Setting.preset(Preset.ENDURANCE));
        Rules hardcore = new Rules(Setting.preset(Preset.HARDCORE));
        check(blitz.get(DURATION) == 480 && blitz.get(AMMO) == 120 && blitz.get(LEAD) == 15, "blitz preset");
        check(endurance.get(DURATION) == 2700 && endurance.get(GRID) == 32, "endurance preset");
        check(hardcore.get(HUNTER_LIVES) == 3 && hardcore.enabled(FRIENDLY)
                && hardcore.get(REGEN) == 0 && !hardcore.enabled(REPLACEMENT), "hardcore preset");
        check(DEFAULT.equals(new Rules(Setting.preset(Preset.STANDARD))), "preset selection leaked changes");
    }

    private static void options() {
        check(DEFAULT.enabled(SIGNALS) && !DEFAULT.enabled(COMPASS), "default delayed tracking");
        check(!DEFAULT.enabled(RUNNER_DROP) && !DEFAULT.enabled(HUNTER_DROP) && DEFAULT.enabled(REISSUE),
                "default drops and kit option");
        check(DEFAULT.get(RUNNER_LIVES) == 1 && DEFAULT.get(HUNTER_LIVES) == 0, "default asymmetric lives");
        Rules custom = rules(Map.of(SIGNALS, 0, COMPASS, 1, COMPASS_INTERVAL, 60, RUNNER_DROP, 1,
                HUNTER_DROP, 0, REISSUE, 0, AMMO, 180, STEAK, 0, BLOCKS, 64));
        check(!custom.enabled(SIGNALS) && custom.enabled(COMPASS) && custom.get(COMPASS_INTERVAL) == 60,
                "compass independent of delayed signals");
        check(custom.enabled(RUNNER_DROP) && !custom.enabled(HUNTER_DROP) && !custom.enabled(REISSUE),
                "drops and kit option vary independently");
        check(custom.get(AMMO) == 180 && custom.get(STEAK) == 0 && custom.get(BLOCKS) == 64, "kit boundaries");
        Rules max = rules(Map.of(START, 10000, CAP, 10000, COST, 1000, HEALTH, 500, DURATION, 14400));
        Duel d = new Duel(max);
        check(d.game.clockSeconds() == 14400 && d.game.credit(d.runner, 1) == 0 && max.prices(155) == 1550,
                "maximum duration, wallet and shop scale");
    }

    private static Seat join(Match game, String role) {
        var id = new UUID(0, game.seats.size() + 1L);
        if (!game.join(id, "Player" + id.getLeastSignificantBits(), role)) throw new AssertionError("join " + role);
        return game.seats.get(id);
    }

    private static void start(Match game, Rules rules) {
        game.seats.values().forEach(seat -> seat.ready = true);
        game.start(rules);
    }

    private static void advance(Match game, int seconds) {
        for (int i = 0; i < seconds; i++) game.advance();
    }

    private static final class Duel {
        final Match game = new Match();
        final Seat runner = join(game, "runner");
        final Seat hunter = join(game, "hunter");

        Duel() { this(DEFAULT); }

        Duel(Rules rules) {
            start(game, rules);
            advance(game, game.lead);
        }
    }

    private static void botLobby() {
        Match game = new Match();
        game.configureBots(DEFAULT);
        check(game.seats.isEmpty(), "no bots by default");
        var values = new ArrayList<>(DEFAULT.values());
        values.set(BOTS.ordinal(), 1);
        values.set(BOT_HUNTERS.ordinal(), 0);
        invalid(values, "bots");
        values.set(BOT_RUNNERS.ordinal(), 6);
        values.set(BOT_HUNTERS.ordinal(), 1);
        invalid(values, "bots");
        Rules fill = rules(Map.of(BOTS, 1, BOT_HUNTERS, 3, BOT_RUNNERS, 3));
        game.configureBots(fill);
        check(!game.canStart() && game.seats.size() == 6, "no unattended AI rounds");
        check(game.seats.values().stream().allMatch(s -> s.bot && s.online && s.ready), "bot readiness");
        Seat first = game.seats.values().iterator().next();
        check(!game.join(first.id, "Imposter", "hunter") && first.runner(), "bot identity reserved");
        for (int i = 0; i < 10; i++) join(game, "hunter");
        check(!game.join(UUID.randomUUID(), "Overflow", "hunter"), "shared 16 slots");
        game.configureBots(DEFAULT);
        check(game.seats.size() == 10 && game.seats.values().stream().noneMatch(s -> s.bot), "keep humans");
        check(game.join(UUID.randomUUID(), "Extra", "runner"), "one more human");
        check(!game.fits(fill), "never crowd out a human");
    }

    private static void botCombat() {
        Match game = new Match();
        Rules r = rules(Map.of(BOTS, 1, LEAD, 5, RESPAWN, 2));
        Seat player = join(game, "runner");
        game.configureBots(r);
        Seat bot = game.seats.values().stream().filter(s -> s.bot).findFirst().orElseThrow();
        player.ready = true;
        game.start(r);
        check(game.playing(player) && !game.playing(bot), "hold bot during head start");
        advance(game, 5);
        check(game.playing(bot) && game.down(bot, player) == r.get(BOUNTY), "bot kill bounty");
        check(!game.playing(bot) && bot.deaths == 1, "one knockout");
        advance(game, 2);
        check(game.playing(bot) && bot.shieldUntil > game.now, "bot respawn shield");
        advance(game, r.get(SHIELD));
        check(game.down(bot, player) == 0 && player.kills == 2, "no repeat bounty");
        advance(game, 2);
        game.down(player, bot);
        check(game.winner.equals("hunter") && bot.kills == 1 && bot.ready && !player.ready, "bot victory");
        player.ready = true;
        game.start(r);
        check(bot.kills == 0 && bot.deaths == 0 && !bot.eliminated, "bot rematch");
    }

    private static void botVictory() {
        Match game = new Match();
        join(game, "hunter");
        Rules timed = rules(Map.of(BOTS, 1, BOT_RUNNERS, 1, BOT_HUNTERS, 0, LEAD, 0, DURATION, 30));
        game.configureBots(timed);
        try {
            start(game, rules(Map.of(BOTS, 1, BOT_RUNNERS, 1, BOT_HUNTERS, 0, DURATION, 0)));
            throw new AssertionError("dragon match without human runner");
        } catch (IllegalStateException expected) {
            check(!game.active(), "invalid dragon match didn't start");
        }
        start(game, timed);
        advance(game, 30);
        check(game.winner.equals("runner"), "bot victory on time");
        Seat human = join(game, "runner");
        start(game, rules(Map.of(BOTS, 1, BOT_RUNNERS, 1, BOT_HUNTERS, 0, DURATION, 0, LEAD, 0)));
        game.down(human, null);
        check(game.winner.equals("hunter"), "no unwinnable dragon round after human runner elimination");
        game.seats.values().removeIf(s -> !s.runner());
        Rules mixed = rules(Map.of(BOTS, 1, BOT_RUNNERS, 1, LEAD, 0, GRACE, 5));
        game.configureBots(mixed);
        start(game, mixed);
        human.online = false;
        advance(game, 4);
        check(game.active(), "allow a reconnect");
        game.advance();
        check(game.winner.equals("draw"), "no endless unattended match");
    }

    private static void lobby() {
        Match game = new Match();
        check(!game.canStart() && game.clockSeconds() == 0, "empty lobby");
        check(!game.join(new UUID(0, 42), "Unknown", "op") && game.seats.isEmpty(), "invalid role");
        Seat r = join(game, "runner");
        r.ready = true;
        check(!game.canStart(), "both teams required");
        Seat h = join(game, "hunter");
        check(!game.canStart(), "all players must be ready");
        try {
            game.start(DEFAULT);
            throw new AssertionError("started with an unready player");
        } catch (IllegalStateException expected) {
            check(!game.active(), "invalid start changed state");
        }
        h.ready = true;
        h.online = false;
        check(!game.canStart(), "offline seat");
        h.online = true;
        check(game.canStart(), "ready duel");
        check(game.join(h.id, h.name, "runner") && !h.ready && !game.canStart(), "team change clears readiness");
        check(game.join(h.id, h.name, "hunter") && game.seats.size() == 2, "one seat per player");
        start(game, DEFAULT);
        check(!game.canStart() && !game.join(r.id, r.name, "hunter") && r.runner(), "active roster locked");
        check(game.playing(r) && !game.playing(h) && !game.playing(null), "head start eligibility");
        check(game.mob(h, MobRewards.Tier.COMMON) == 0 && game.sellable(h, 2, 5) == 0, "waiting hunters cannot earn CP");
        advance(game, 29);
        check(game.clockSeconds() == 1 && !game.live(), "last second of head start");
        game.advance();
        check(game.clockSeconds() == 1200 && game.playing(h) && game.live(), "release starts full timer");
    }

    private static void teamBalance() {
        Match game = new Match();
        Seat r = join(game, "runner");
        Seat h = join(game, "hunter");
        join(game, "hunter");
        join(game, "hunter");
        start(game, DEFAULT);
        check(game.lead == 40 && r.cp == 110 && h.cp == 80, "1v3 compensation");
        game.finish("draw");
        for (int i = 0; i < 12; i++) join(game, "hunter");
        check(!game.join(new UUID(0, 17), "Overflow", "runner"), "16-player limit");
        start(game, DEFAULT);
        check(game.lead == 50 && r.cp == 140 && h.cp == 80, "compensation ceiling");
        game.finish("draw");
        Rules smallWallet = rules(Map.of(LEAD, 5, CAP, 90));
        start(game, smallWallet);
        check(game.lead == 25 && r.cp == 90, "runner bonus respects configured wallet");
        game.finish("draw");
        start(game, rules(Map.of(LEAD, 0, EXTRA_LEAD, 0, EXTRA_CP, 0, DURATION, 30)));
        check(game.now == 0 && game.live() && game.playing(h) && game.clockSeconds() == 30 && r.cp == h.cp,
                "zero lead and disabled team compensation");
        Match moreRunners = new Match();
        Seat first = join(moreRunners, "runner");
        join(moreRunners, "runner");
        join(moreRunners, "hunter");
        start(moreRunners, DEFAULT);
        check(moreRunners.lead == 30 && first.cp == 80, "no negative runner bonus");
    }

    private static void economy() {
        Duel d = new Duel();
        Match game = d.game;
        Seat r = d.runner;
        check(r.cp == 80 && game.credit(r, -10) == 0 && r.cp == 80, "negative credit ignored");
        check(game.sellable(r, 0, 8) == 0 && game.sellable(r, 2, -1) == 0, "invalid sale");
        check(game.sellable(r, 2, 4) == 4 && game.sellable(r, 48, 9) == 2, "stock and sale budget");
        // Shop records the amount actually paid, not the number of items sold.
        r.sales = game.credit(r, 115);
        check(game.sellable(r, 2, 10) == 2 && game.sellable(r, 10, 1) == 0, "no partial item payment");
        for (int i = 0; i < 8; i++) check(game.mob(r, MobRewards.Tier.COMMON) == 5, "monster bounty " + i);
        check(game.mob(r, MobRewards.Tier.COMMON) == 0 && r.mobs == 9 && r.bounties == 40, "mob cap preserves statistics");
        advance(game, 29);
        check(r.cp == 235 && game.mob(r, MobRewards.Tier.COMMON) == 0 && r.sales == 115, "no early income or reset");
        game.advance();
        check(r.cp == 241 && r.sales == 0 && r.bounties == 0, "passive income and minute reset");
        check(game.mob(r, MobRewards.Tier.COMMON) == 5 && game.sellable(r, 10, 20) == 12, "budgets reopen");
        game.credit(r, CAP.def - r.cp - 3);
        check(r.cp == CAP.def - 3 && game.sellable(r, 2, 10) == 1, "wallet limits whole units");
        check(game.mob(r, MobRewards.Tier.COMMON) == 3 && r.bounties == 8, "only actual payout counts against cap");
        check(r.cp == CAP.def && game.credit(r, Integer.MAX_VALUE) == 0, "wallet ceiling");
        check(game.sellable(r, 2, 10) == 0 && game.mob(r, MobRewards.Tier.COMMON) == 0, "full wallet");
        Duel off = new Duel(rules(Map.of(START, 0, FARM, 0, SALES, 0, PASSIVE, 0, BOUNTY, 0)));
        advance(off.game, 30);
        check(off.game.sellable(off.runner, 1, 1) == 0 && off.game.mob(off.runner, MobRewards.Tier.COMMON) == 0,
                "disable sales and monster payouts");
        check(off.game.down(off.hunter, off.runner) == 0 && off.runner.kills == 1 && off.runner.cp == 0,
                "disabled income keeps score");
    }

    private static void respawnAndRewards() {
        Duel d = new Duel();
        Match game = d.game;
        Seat h = d.hunter;
        check(game.down(h, d.runner) == 35 && d.runner.cp == 115, "first PvP reward");
        check(h.cp == 64 && h.returnAt == 45 && !game.playing(h) && game.live(), "death cost and respawn delay");
        check(game.down(h, d.runner) == 0 && h.deaths == 1 && game.mob(h, MobRewards.Tier.COMMON) == 0, "duplicate death ignored");
        advance(game, 14);
        check(!game.playing(h), "no early respawn");
        game.advance();
        check(game.playing(h) && h.shieldUntil == 49, "respawn and protection deadline");
        advance(game, 4);
        check(game.down(h, d.runner) == 0 && d.runner.kills == 2, "repeat kill scores without CP");
        advance(game, 11);
        check(h.cp == 52, "no passive income while dead");
        advance(game, 90);
        check(game.now == 150 && game.down(h, d.runner) == 35, "reward returns exactly on cooldown expiry");

        Match group = new Match();
        Seat r = join(group, "runner");
        Seat a = join(group, "hunter");
        Seat b = join(group, "hunter");
        start(group, DEFAULT);
        advance(group, group.lead);
        group.credit(a, 200);
        check(group.down(a, r) == 35 && a.cp == 260, "death cost capped at 20 CP");
        check(group.down(b, r) == 35, "different victims have independent cooldowns");
        advance(group, 20);
        check(group.down(b, a) == 0 && a.kills == 0, "no team-kill reward");

        Duel repeated = new Duel(rules(Map.of(REPEAT, 0, RESPAWN, 1, SHIELD, 0, FEE_CAP, 0)));
        repeated.game.down(repeated.hunter, repeated.runner);
        repeated.game.advance();
        check(repeated.game.down(repeated.hunter, repeated.runner) == 35 && repeated.hunter.cp == 80,
                "no reward cooldown or death fee when disabled");
    }

    private static void limitedLives() {
        Duel d = new Duel(rules(Map.of(LEAD, 0, RUNNER_LIVES, 2, RUNNER_RESPAWN, 3, RUNNER_SHIELD, 7,
                HUNTER_LIVES, 2, RESPAWN, 2, SHIELD, 0, FEE, 50, FEE_CAP, 7)));
        Match game = d.game;
        game.down(d.runner, d.hunter);
        check(d.runner.returnAt == 3 && !d.runner.eliminated && !game.playing(d.runner), "runner awaits next life");
        check(game.sellable(d.runner, 2, 3) == 0 && game.mob(d.runner, MobRewards.Tier.COMMON) == 0, "dead runner earns no income");
        check(game.down(d.runner, d.hunter) == 0 && d.runner.deaths == 1, "duplicate runner death");
        game.down(d.hunter, null);
        check(game.live() && d.hunter.cp == 108 && d.hunter.returnAt == 2, "temporary double knockout");
        advance(game, 2);
        check(d.hunter.alive() && d.hunter.shieldUntil <= game.now && !d.runner.alive(), "separate respawn delays");
        game.advance();
        check(d.runner.alive() && d.runner.shieldUntil == 10, "runner-specific protection deadline");
        advance(game, 7);
        game.down(d.runner, d.hunter);
        check(d.runner.eliminated && d.runner.deaths == 2 && game.winner.equals("hunter"), "last runner life");

        Duel hard = new Duel(new Rules(Setting.preset(Preset.HARDCORE)));
        for (int death = 1; death <= 2; death++) {
            hard.game.down(hard.hunter, hard.runner);
            check(hard.game.live() && !hard.hunter.eliminated && hard.hunter.deaths == death, "hardcore life " + death);
            advance(hard.game, 15);
            check(hard.hunter.alive() && hard.hunter.shieldUntil == hard.game.now + 2, "hardcore protection");
            advance(hard.game, 2);
        }
        hard.game.down(hard.hunter, hard.runner);
        check(hard.hunter.eliminated && hard.game.winner.equals("runner"), "last hunter life");
        start(hard.game, DEFAULT);
        check(!hard.hunter.eliminated && hard.hunter.deaths == 0 && hard.game.rules.equals(DEFAULT),
                "changing preset between rounds revives eliminated seats");
    }

    private static void unlimitedLives() {
        Duel d = new Duel(rules(Map.of(RUNNER_LIVES, 0, HUNTER_LIVES, 0, RUNNER_RESPAWN, 1, RESPAWN, 1,
                RUNNER_SHIELD, 0, SHIELD, 0, FEE, 0, PASSIVE, 0)));
        for (int deaths = 0; deaths < 51; deaths++) {
            d.game.down(d.runner, null);
            d.game.down(d.hunter, null);
            d.game.advance();
        }
        check(d.runner.alive() && d.runner.deaths == 51 && d.hunter.alive() && d.hunter.deaths == 51,
                "zero lives means unlimited beyond the highest finite setting");
        check(d.hunter.cp == 80 && d.game.live(), "no penalty when fee is zero");
    }

    private static void disconnects() {
        Duel d = new Duel();
        d.runner.online = false;
        advance(d.game, 89);
        check(d.game.live() && d.runner.cp == 80 && !d.game.playing(d.runner), "offline grace without income");
        // Mirror the seat fields HuntServer.login updates when the same UUID returns.
        d.runner.online = true;
        d.runner.away = 0;
        check(d.game.playing(d.runner), "return before grace expiry");
        d.runner.online = false;
        advance(d.game, 89);
        check(!d.runner.eliminated, "new disconnect receives a fresh grace interval");
        d.game.advance();
        check(d.runner.eliminated && d.game.winner.equals("hunter"), "runner forfeits at grace boundary");
        Duel hunterLeft = new Duel();
        hunterLeft.hunter.online = false;
        advance(hunterLeft.game, 90);
        check(hunterLeft.game.winner.equals("runner"), "last hunter forfeits");
        Duel empty = new Duel();
        empty.hunter.online = empty.runner.online = false;
        advance(empty.game, 90);
        check(empty.game.winner.equals("draw"), "simultaneous forfeits");
        Duel late = new Duel(rules(Map.of(RUNNER_LIVES, 2, RUNNER_RESPAWN, 3, RUNNER_SHIELD, 2, GRACE, 10)));
        late.game.down(late.runner, late.hunter);
        late.runner.online = false;
        advance(late.game, 5);
        check(!late.runner.alive() && late.runner.shieldUntil == 0 && late.runner.returnAt > 0,
                "no offline respawn or protection");
        late.runner.online = true;
        late.runner.away = 0;
        late.game.advance();
        check(late.runner.alive() && late.runner.deaths == 1 && late.runner.shieldUntil == late.game.now + 2,
                "overdue respawn on return grants full protection without refunding the lost life");
        Duel forfeited = new Duel(rules(Map.of(RUNNER_LIVES, 0, GRACE, 5)));
        forfeited.runner.online = false;
        advance(forfeited.game, 5);
        check(forfeited.game.winner.equals("hunter"), "disconnect forfeit overrides infinite lives");
    }

    private static void victory() {
        Duel timeout = new Duel();
        advance(timeout.game, 1199);
        check(timeout.game.live() && timeout.game.clockSeconds() == 1, "last second is playable");
        timeout.game.advance();
        check(timeout.game.winner.equals("runner") && timeout.game.clockSeconds() == 0, "survival victory");
        Duel absent = new Duel();
        advance(absent.game, 1199);
        absent.runner.online = false;
        absent.game.advance();
        check(absent.game.winner.equals("hunter"), "offline runner cannot win by timeout");
        Duel deserted = new Duel();
        advance(deserted.game, 1199);
        deserted.runner.online = deserted.hunter.online = false;
        deserted.game.advance();
        check(deserted.game.winner.equals("draw"), "no winner with both teams absent at timeout");
        Match group = new Match();
        Seat a = join(group, "runner");
        Seat b = join(group, "runner");
        Seat h = join(group, "hunter");
        start(group, DEFAULT);
        advance(group, group.lead);
        check(group.down(a, null) == 0 && a.eliminated && group.live(), "one survivor after environmental death");
        check(group.down(b, h) == 35 && group.winner.equals("hunter"), "last runner eliminated");
        group.finish("runner");
        check(group.winner.equals("hunter") && group.mob(h, MobRewards.Tier.COMMON) == 0, "result cannot be overwritten");
    }

    private static View snapshot(Match m) {
        return snapshot(m, "runner");
    }

    private static View snapshot(Match m, String role) {
        Seat s = m.seats.values().stream().filter(player -> player.role.equals(role)).findFirst().orElse(null);
        return new View(false, false, m.phase, m.clockSeconds(), m.winner, role, "assault",
                false, s != null && s.eliminated, 0, 0, 0, 0, s == null ? 0 : Math.max(0, s.returnAt - m.now),
                0, 0, 0, m.rules.get(DURATION), m.lead,
                "", "", 0, 0, 0, List.of(), List.of(), "", false, false, 0, m.rules.values(), "", 0, -1);
    }

    private static void counterOpening() {
        var draft = new ArrayList<>(DEFAULT.values());
        draft.set(COUNTER.ordinal(), 1);
        invalid(draft, "counter"); // Unlimited hunter lives.
        draft.set(HUNTER_LIVES.ordinal(), 1);
        draft.set(DURATION.ordinal(), 0);
        invalid(draft, "counter"); // A counter hunt must have a deadline.

        Match m = new Match();
        Seat hunter = join(m, "hunter");
        Seat runner = join(m, "runner");
        join(m, "runner");
        start(m, rules(Map.of(COUNTER, 1, HUNTER_LIVES, 2, RUNNER_LIVES, 2, LEAD, 5, EXTRA_LEAD, 3)));
        check(m.rules.counter() && snapshot(m).counter() && m.pursuing(runner) && !m.pursuing(hunter),
                "runner pursues in counter hunt");
        check(m.lead == 8 && hunter.cp == 95 && runner.cp == 80, "outnumbered hunter gets time and CP");
        advance(m, 7);
        check(m.playing(hunter) && !m.playing(runner) && m.clockSeconds() == 1, "hunter leaves first");
        check(snapshot(m, "hunter").released() && !snapshot(m).released(), "counter head start on client");
        check(m.down(runner, hunter) == 0 && runner.deaths == 0, "waiting pursuer immune");
        m.advance();
        check(m.live() && m.playing(runner) && snapshot(m).released() && m.clockSeconds() == 1200,
                "counter timer starts at release");
        check(!m.dragonKilled(runner) && !m.dragonKilled(hunter) && m.live(), "counter ignores dragon victory");
        m.down(hunter, runner);
        check(hunter.cp == 95 && hunter.returnAt == m.now + RESPAWN.def && !snapshot(m, "hunter").released(),
                "hunter pays no death fee and uses hunter respawn clock");
        advance(m, RESPAWN.def);
        check(snapshot(m, "hunter").released() && hunter.shieldUntil == m.now + SHIELD.def,
                "hunter shield follows team");
        m.down(runner, hunter);
        check(runner.cp == 95 && runner.returnAt == m.now + RUNNER_RESPAWN.def && !snapshot(m).released(),
                "pursuing runner pays capped fee on 115 CP and waits runner respawn time");
        m.finish("draw");
        start(m, rules(Map.of(COUNTER, 1, HUNTER_LIVES, 1, LOADOUT, 1)));
        check(m.lead == 35 && hunter.cp == runner.cp, "fixed loadout retains only time compensation");
        m.finish("draw");
        start(m, DEFAULT);
        check(!snapshot(m).counter() && snapshot(m).released() && !snapshot(m, "hunter").released()
                && m.lead == 30 && hunter.cp == runner.cp, "regular rematch restores roles and bonuses");
    }

    private static void counterVictory() {
        Rules shortRound = rules(Map.of(COUNTER, 1, DURATION, 30, LEAD, 0, HUNTER_LIVES, 2, RESPAWN, 3));
        Duel survived = new Duel(shortRound);
        advance(survived.game, 27);
        survived.game.down(survived.hunter, survived.runner);
        advance(survived.game, 3);
        check(survived.game.winner.equals("hunter") && !snapshot(survived.game).released(),
                "hunter respawn at deadline counts as survival");
        Duel waiting = new Duel(shortRound);
        advance(waiting.game, 28);
        waiting.game.down(waiting.hunter, waiting.runner);
        advance(waiting.game, 2);
        check(waiting.game.winner.equals("runner"), "hunter cannot survive in respawn queue");
        Duel offline = new Duel(shortRound);
        advance(offline.game, 29);
        offline.hunter.online = false;
        offline.game.advance();
        check(offline.game.winner.equals("runner"), "offline hunter cannot claim survival");
        Duel stopped = new Duel(shortRound);
        stopped.game.down(stopped.runner, stopped.hunter);
        check(stopped.game.winner.equals("hunter"), "eliminating every runner ends counter hunt early");
        Match m = new Match();
        Seat a = join(m, "hunter");
        Seat b = join(m, "hunter");
        Seat runner = join(m, "runner");
        start(m, rules(Map.of(COUNTER, 1, LEAD, 0, HUNTER_LIVES, 1)));
        m.down(a, runner);
        check(m.live() && a.eliminated && !snapshot(m, "hunter").released(), "another hunter survives");
        m.down(b, runner);
        check(m.winner.equals("runner") && runner.kills == 2, "eliminate every hunter to win");
    }

    private static void tracking() {
        for (int reverse = 0; reverse < 4; reverse++) {
            Rules r = rules(Map.of(REVERSE_TRACK, reverse, SIGNALS, 0, COMPASS, 1));
            Match m = new Duel(r).game;
            View runner = snapshot(m), hunter = snapshot(m, "hunter"), spectator = snapshot(m, "none");
            check(r.signals(true) == (reverse == 1 || reverse == 3) && r.compass(true) == (reverse >= 2)
                    && runner.signals() == r.signals(true) && runner.compass() == r.compass(true),
                    "runner tracking option " + reverse);
            check(!r.signals(false) && r.compass(false) && !hunter.signals() && hunter.compass()
                    && r.untilPing(false, m.lead, m.now) == 0, "hunter compass independent of runner tracking");
            check(!spectator.signals() && !spectator.compass() && !spectator.released(), "no spectator intel");
        }
        for (int counter = 0; counter <= 1; counter++) {
            Rules r = rules(Map.of(COUNTER, counter, HUNTER_LIVES, 1, REVERSE_TRACK, 3, DELAY, 4, PING, 10));
            boolean pursuer = counter == 1;
            check(r.firstSample(pursuer, 15) == 11 && r.firstSample(!pursuer, 15) == 15,
                    "never sample waiting pursuer before release");
            check(r.untilPing(pursuer, 15, 14) == 1 && r.untilPing(pursuer, 15, 15) == 10
                    && r.untilPing(pursuer, 15, 34) == 1, "pursuer signal delivered on release and each period");
            check(r.untilPing(!pursuer, 15, 14) == 5 && r.untilPing(!pursuer, 15, 19) == 10,
                    "prey receives first signal one delay after release");
            check(r.firstSample(pursuer, 2) == 0 && r.untilPing(pursuer, 2, 2) == 2
                    && r.untilPing(!pursuer, 2, 2) == 4, "short lead preserves signal delay");
            check(r.untilPing(true, 0, 0) == 4 && r.untilPing(false, 0, 0) == 4,
                    "no instant signal with zero lead");
        }
    }

    private static void alerts() {
        check(DEFAULT.get(ALERT) == 0 && DEFAULT.get(ALERT_RADIUS) == 100
                && Alert.at(DEFAULT, 1, 0, 1).equals(Alert.NONE), "100 m radius with alerts off by default");
        for (int mode = 1; mode <= 2; mode++) {
            Rules hundred = rules(Map.of(ALERT, mode));
            int east = mode == 1 ? -1 : 2;
            check(Alert.at(hundred, 33.33, 0, 0).equals(new Alert(3, east))
                    && Alert.at(hundred, 33.34, 0, 0).equals(new Alert(2, east)), "100 m near band " + mode);
            check(Alert.at(hundred, 66.66, 0, 0).equals(new Alert(2, east))
                    && Alert.at(hundred, 66.67, 0, 0).equals(new Alert(1, east)), "100 m middle band " + mode);
            check(Alert.at(hundred, 60, 80, 0).equals(new Alert(1, east))
                    && Alert.at(hundred, 60, 80.01, 0).equals(Alert.NONE), "100 m 3D outer edge " + mode);
        }
        Rules bands = rules(Map.of(ALERT, 1, ALERT_RADIUS, 48)); // Existing world or local plan.
        check(Alert.at(bands, 16, 0, 0).equals(new Alert(3, -1))
                && Alert.at(bands, 16.01, 0, 0).equals(new Alert(2, -1)), "near boundary without bearing");
        check(Alert.at(bands, 0, 32, 0).tier() == 2 && Alert.at(bands, 0, 32.01, 0).tier() == 1,
                "middle boundary includes vertical distance");
        check(Alert.at(bands, 0, 0, 48).tier() == 1 && Alert.at(bands, 0, 1, 48).equals(Alert.NONE),
                "3D radius inclusive at outer edge");
        Rules compass = rules(Map.of(ALERT, 2, ALERT_RADIUS, 12));
        int[][] offsets = {{0,-1}, {1,-1}, {1,0}, {1,1}, {0,1}, {-1,1}, {-1,0}, {-1,-1}};
        for (int i = 0; i < offsets.length; i++) {
            check(Alert.at(compass, offsets[i][0], 0, offsets[i][1]).equals(new Alert(3, i)),
                    "eight-way bearing clockwise from north " + i);
        }
        check(Alert.at(compass, 0.1, 6, 0).equals(new Alert(2, -1)), "no ambiguous overhead bearing");
        check(Alert.at(compass, -12, 0, 0).equals(new Alert(1, 6))
                && Alert.at(compass, -12.1, 0, 0).equals(Alert.NONE), "custom alert radius");
    }

    private static void unlimitedChase() {
        var draft = new ArrayList<>(DEFAULT.values());
        for (int i = 1; i < 30; i++) {
            draft.set(DURATION.ordinal(), i);
            invalid(draft, "range");
        }
        draft.set(DURATION.ordinal(), 0);
        draft.set(DRAGON.ordinal(), 0);
        invalid(draft, "dragon");

        Match m = new Match();
        Seat runner = join(m, "runner");
        Seat hunter = join(m, "hunter");
        start(m, rules(Map.of(DURATION, 0, LEAD, 5, LOADOUT, 1, PISTOL_TIME, 60)));
        check(m.rules.unlimited() && m.clockSeconds() == 5 && !m.playing(hunter), "unlimited retains lead");
        advance(m, 4);
        View head = snapshot(m);
        check(head.unlimited() && head.seconds() == 1 && head.elapsed() == 4 && head.chaseElapsed() == 0,
                "unlimited head start counts down");
        m.advance();
        check(m.live() && m.clockSeconds() == 0 && m.playing(hunter), "release at zero is playable");
        advance(m, 59);
        check(m.primaryLocked() && !snapshot(m).pistolsOnly() && hunter.cp == 86, "timed pistol opening and CP");
        m.advance();
        check(!m.primaryLocked() && hunter.cp == 92, "primary weapons unlock on schedule");
        advance(m, 86400);
        View afterDay = snapshot(m);
        check(m.live() && m.winner.isEmpty() && m.clockSeconds() == 86460, "no timeout after a day");
        check(afterDay.elapsed() == 86465 && afterDay.chaseElapsed() == 86460, "correct elapsed time");
        check(hunter.cp == CAP.def && runner.cp == CAP.def, "income still capped");
        m.down(runner, hunter);
        check(m.winner.equals("hunter") && !m.active(), "last runner eliminated in unlimited chase");
        start(m, rules(Map.of(DURATION, 30, LEAD, 0, LOADOUT, 1, PISTOL_TIME, 30)));
        advance(m, 9);
        View timed = snapshot(m);
        check(!timed.unlimited() && timed.pistolsOnly() && timed.seconds() == 21 && timed.chaseElapsed() == 9,
                "timed rematch resets duration, display and gun rules");
        advance(m, 21);
        check(m.winner.equals("runner"), "timed rematch still expires");

        Duel dropped = new Duel(rules(Map.of(DURATION, 0, GRACE, 5)));
        dropped.runner.online = false;
        advance(dropped.game, 5);
        check(dropped.game.winner.equals("hunter"), "disconnect grace still applies");
        Duel finite = new Duel(rules(Map.of(DURATION, 0, HUNTER_LIVES, 1)));
        finite.game.down(finite.hunter, finite.runner);
        check(finite.game.winner.equals("runner"), "finite hunter lives still apply");
        Duel stopped = new Duel(rules(Map.of(DURATION, 0)));
        stopped.game.finish("draw");
        check(stopped.game.winner.equals("draw") && !stopped.game.active(), "operator can end unlimited round");
    }

    private static void dragonCredit() {
        Duel d = new Duel(rules(Map.of(DURATION, 0, LEAD, 0, RUNNER_LIVES, 2)));
        check(!d.game.dragonKilled(null) && !d.game.dragonKilled(d.hunter) && d.game.live(),
                "no victory for uncredited or hunter kills");
        d.game.down(d.runner, d.hunter);
        check(!d.game.dragonKilled(d.runner) && d.game.live(), "no credit while waiting for respawn");
        advance(d.game, RUNNER_RESPAWN.def);
        d.runner.online = false;
        check(!d.game.dragonKilled(d.runner) && d.game.live(), "no credit while disconnected");
        d.runner.online = true;
        check(d.game.dragonKilled(d.runner) && d.game.winner.equals("runner"), "active runner wins on dragon kill");
        check(!d.game.dragonKilled(d.runner) && d.game.winner.equals("runner"), "cannot award twice");
        Duel standard = new Duel();
        check(standard.game.dragonKilled(standard.runner) && !standard.game.active(), "early victory still works");
        Duel disabled = new Duel(rules(Map.of(DRAGON, 0)));
        check(!disabled.game.dragonKilled(disabled.runner) && disabled.game.live(), "timed opt-out honored");
    }

    private static void timeoutDuringRespawn() {
        Rules shortRound = rules(Map.of(LEAD, 0, DURATION, 30, RUNNER_LIVES, 2, RUNNER_RESPAWN, 3));
        Duel waiting = new Duel(shortRound);
        advance(waiting.game, 28);
        waiting.game.down(waiting.runner, waiting.hunter);
        advance(waiting.game, 2);
        check(waiting.game.winner.equals("hunter"), "no survival victory in the respawn queue");
        Duel returned = new Duel(shortRound);
        advance(returned.game, 27);
        returned.game.down(returned.runner, returned.hunter);
        advance(returned.game, 3);
        check(returned.game.winner.equals("runner"), "respawn exactly at the deadline counts as survival");
        Match team = new Match();
        Seat downed = join(team, "runner");
        join(team, "runner");
        Seat hunter = join(team, "hunter");
        start(team, shortRound);
        advance(team, 29);
        team.down(downed, hunter);
        team.advance();
        check(team.winner.equals("runner"), "a single surviving online runner wins for the team");
    }

    private static void market() {
        var keys = new HashSet<String>();
        int controls = 0, sales = 0;
        for (var e : Catalog.entries()) {
            check(keys.add(e.key()) && Catalog.get(e.key()) == e, "unique catalog id " + e.key());
            check(e.key().matches("[a-z0-9_]{1,43}") && e.count() > 0 && e.count() <= 64, "request format " + e.key());
            check((e.key().equals("decoy") ? e.cost() == 0 : e.cost() > 0) && e.cost() <= CAP.def,
                    "affordable at defaults " + e.key());
            var o = new View.Offer(e.key(), e.cost(), 0, 0);
            check(!o.zh().isBlank() && !o.en().isBlank() && !o.group().isBlank(), "offer label " + e.key());
            if (e.sell()) sales++;
            else check(!o.tipZh().isBlank() && !o.tipEn().isBlank(), "offer tooltip " + e.key());
            if (e.control()) controls++;
        }
        check(keys.size() == 25 + ArmsMarket.GUNS.size() + ArmsMarket.AMMO.size() + ArmsMarket.ATTACHMENTS.size()
                && sales == 6 && controls == 3, "market summary");
        check(ArmsMarket.GUNS.size() == 45 && ArmsMarket.ATTACHMENTS.size() == 108 && ArmsMarket.AMMO.size() == 18,
                "weapons and parts count");
        check(ArmsMarket.gun("ai_awp").cost() == 1500 && CAP.def == 2500, "AWM price and wallet");
        Map.of("rifle", 10, "smg", 6, "pistol", 9, "marksman", 12, "heavy", 8).forEach((group, count) ->
                check(ArmsMarket.GUNS.stream().filter(g -> g.group().equals(group)).count() == count, group));
        for (var g : ArmsMarket.GUNS) {
            var e = Catalog.get(g.key());
            check(e.gun() && e.cost() == g.cost() && e.group().equals(g.group()) && ArmsMarket.gun(g.key()) == g,
                    "gun metadata " + g.key());
            check(Catalog.get(g.ammo()).category().equals("ammo") && g.loaded() > 0,
                    "missing ammo " + g.key());
        }
        for (var a : ArmsMarket.AMMO) {
            var e = Catalog.get(a.key());
            check(e.cost() == a.cost() && e.count() == a.count() && ArmsMarket.ammo(a.key()) == a
                    && ArmsMarket.GUNS.stream().anyMatch(g -> g.ammo().equals(a.key())), "ammo metadata " + a.key());
        }
        attachments();
        Duel d = new Duel();
        d.hunter.controlReadyAt = d.game.now + Catalog.CONTROL_SECONDS;
        d.game.down(d.hunter, d.runner);
        check(d.hunter.controlReadyAt > d.game.now, "death does not bypass cooldown");
        d.game.finish("draw");
        start(d.game, DEFAULT);
        check(d.hunter.controlReadyAt == 0, "control cooldown cleared on new match");
    }

    private static void attachments() {
        var groups = ArmsMarket.ATTACHMENT_GROUPS;
        check(groups.size() == 10 && new HashSet<>(groups).size() == groups.size(), "distinct attachment tabs");
        for (String group : groups)
            check(ArmsMarket.ATTACHMENTS.stream().anyMatch(a -> a.group().equals(group)), "empty tab " + group);
        var discount = rules(Map.of(COST, 50));
        var surcharge = rules(Map.of(COST, 200));
        var hosts = new HashSet<String>();
        int pairs = 0, shopPairs = 0, exclusive = 0;
        for (var a : ArmsMarket.ATTACHMENTS) {
            var e = Catalog.get(a.key());
            check(e != null && e.category().equals("attachment") && groups.contains(e.group())
                    && e.group().equals(a.group()) && e.count() == 1 && ArmsMarket.attachment(a.key()) == a,
                    "misclassified part " + a.key());
            check(e.cost() == a.cost() && DEFAULT.prices(a.cost()) == a.cost()
                    && discount.prices(a.cost()) == (a.cost() + 1) / 2 && surcharge.prices(a.cost()) == 2 * a.cost(),
                    "part price " + a.key());
            check(!a.tipZh().isBlank() && !a.tipEn().isBlank() && e.zh().equals(a.zh()) && e.en().equals(a.en()),
                    "part labels " + a.key());
            check(!a.guns().isEmpty() && new HashSet<>(a.guns()).size() == a.guns().size(),
                    "missing or repeated host " + a.key());
            int shop = 0;
            for (String id : a.guns()) {
                hosts.add(id);
                if (ArmsMarket.gun(id) != null) shop++;
            }
            pairs += a.guns().size();
            shopPairs += shop;
            if (shop == 0) exclusive++;
        }
        for (String id : hosts)
            check(!ArmsMarket.gunName(id).isBlank() && id.matches("[a-z0-9_]+"), "gun label " + id);
        check(pairs == 2758 && shopPairs == 1816 && exclusive == 0, "TaCZ 1.2.0-hotfix2 compatibility matrix");
        for (String id : List.of("grip_cqr", "laser_peq15", "oem_barrel_cannon", "unknown_attachment"))
            check(Catalog.get(id) == null && ArmsMarket.attachment(id) == null, "hidden or unknown part " + id);
    }

    private static void bounties() {
        int[] defaultPayout = {0, 2, 5, 7, 9, 12, 16, 24, 40};
        for (var tier : MobRewards.Tier.values()) {
            int normal = defaultPayout[tier.ordinal()];
            check(tier.payout(5) == normal && tier.payout(10) == 2 * normal, "scaled " + tier);
            check(tier.payout(0) == 0 && tier.payout(1) >= (normal == 0 ? 0 : 1), "low or disabled " + tier);
        }
        check(MobRewards.Tier.values().length == 9 && java.util.Arrays.stream(MobRewards.Tier.values())
                .allMatch(t -> !t.description(true).isBlank() && !t.description(false).isBlank()),
                "bilingual guide covers every payout tier");
        for (var test : Map.ofEntries(Map.entry("zombie", 5), Map.entry("creeper", 9), Map.entry("wither", 40),
                Map.entry("skeleton", 7), Map.entry("ravager", 24), Map.entry("blaze", 12),
                Map.entry("ender_dragon", 0), Map.entry("piglin_brute", 16), Map.entry("silverfish", 2)).entrySet())
            check(MobRewards.tier("minecraft:" + test.getKey(), 0, false).payout(5) == test.getValue(), test.getKey());
        check(MobRewards.tier("other:warden", 0, false) == MobRewards.Tier.COMMON, "modded fallback");
        check(MobRewards.tier("minecraft:slime", 1, false).payout(5) == 0
                && MobRewards.tier("minecraft:magma_cube", 2, false).payout(5) == 2, "split farming");
        check(MobRewards.tier("minecraft:creeper", 0, true).payout(5) == 16, "charged creeper");
        Duel d = new Duel(rules(Map.of(LEAD, 0, PASSIVE, 0, MOB, 7, FARM, 15)));
        check(d.game.mob(d.runner, MobRewards.Tier.RANGED) == 10, "rounded scaled payout");
        check(d.game.mob(d.runner, MobRewards.Tier.BOSS) == 5 && d.game.mob(d.runner, MobRewards.Tier.HUNT) == 0,
                "clip to remaining minute budget");
        check(d.game.mob(d.hunter, MobRewards.Tier.BOSS) == 15, "per-player budget");
        advance(d.game, 60);
        check(d.game.mob(d.runner, MobRewards.Tier.HUNT) == 15, "budget renews");
        d.hunter.cp = CAP.def - 1;
        check(d.game.mob(d.hunter, MobRewards.Tier.BOSS) == 1 && d.hunter.bounties == 1, "wallet clips actual earnings");
        Duel none = new Duel(rules(Map.of(MOB, 0)));
        check(none.game.mob(none.runner, MobRewards.Tier.BOSS) == 0 && none.runner.mobs == 1, "stats without income");
    }

    private static void fixedLoadout() {
        for (int id = 0; id <= 5; id++) {
            Match game = new Match();
            Seat runner = join(game, "runner");
            Seat hunter = join(game, "hunter");
            join(game, "hunter");
            start(game, rules(Map.of(LOADOUT, id, PISTOL_TIME, 4)));
            boolean pistol = id == 1 || id == 2;
            check(game.lead == 35 && hunter.cp == 80, "initial time and hunter wallet");
            check(runner.cp == (id == 0 ? 95 : hunter.cp), "uniform equipment means uniform CP");
            check(game.primaryLocked() == pistol, "primary weapon rule while hunters wait");
            advance(game, game.lead + 3);
            check(game.primaryLocked() == pistol, "cannot count head start toward pistol opening");
            game.advance();
            check(!game.primaryLocked(), "primary weapons released exactly on schedule");
        }
        Duel free = new Duel(rules(Map.of(LOADOUT, 1, PISTOL_TIME, 0)));
        check(!free.game.primaryLocked(), "zero disables purchase restriction");
        Duel entire = new Duel(rules(Map.of(LOADOUT, 2, PISTOL_TIME, 30, DURATION, 30)));
        advance(entire.game, 29);
        check(entire.game.primaryLocked(), "pistol opening can last the entire chase");
        entire.game.advance();
        check(!entire.game.primaryLocked(), "purchase restriction cleared at settlement");
    }

    private static void rematch() {
        Duel d = new Duel();
        d.game.down(d.hunter, d.runner);
        d.game.mob(d.runner, MobRewards.Tier.COMMON);
        d.runner.kit = "scout";
        d.runner.sales = 70;
        d.runner.rescueAt = 120;
        d.runner.replacementUsed = true;
        d.game.finish("draw");
        check(!d.game.canStart() && !d.runner.ready && !d.hunter.ready, "ready again after settlement");
        check(d.hunter.returnAt == 0 && d.runner.rescueAt == 0 && d.runner.kills == 1, "clear timers, keep results");
        start(d.game, DEFAULT);
        check(d.game.now == 0 && d.game.winner.isEmpty() && d.runner.kit.equals("scout"), "rematch keeps kit");
        check(d.runner.cp == 80 && d.runner.sales == 0 && d.runner.bounties == 0, "rematch clears wallets and limits");
        check(d.runner.kills == 0 && d.runner.mobs == 0 && d.hunter.deaths == 0, "rematch resets stats");
        check(!d.runner.replacementUsed, "rematch resets the one-off replacement");
        advance(d.game, d.game.lead);
        check(d.game.down(d.hunter, d.runner) == 35, "rematch clears repeat-kill cooldown");
    }
}
