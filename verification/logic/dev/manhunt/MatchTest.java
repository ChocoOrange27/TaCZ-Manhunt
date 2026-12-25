package dev.manhunt;

import java.util.UUID;

import dev.manhunt.Match.Rules;
import dev.manhunt.Match.Seat;

/**
 * Standalone Java 21 regression tests. Run from the project root:
 * javac --release 21 -d build/logic src/main/java/dev/manhunt/Match.java verification/logic/dev/manhunt/MatchTest.java
 * java -cp build/logic dev.manhunt.MatchTest
 */
public final class MatchTest {
    private static final Rules DEFAULT = new Rules(1200, 30, 15, 4, 90, 20, 6,
            80, 450, 35, 5, 6, 90, 120, 120, 40, 10, 2);
    private static int checks;

    public static void main(String[] args) {
        lobby();
        teamBalance();
        economy();
        respawnAndRewards();
        disconnects();
        victory();
        rematch();
        System.out.println("PASS MatchTest: 7 scenarios, " + checks + " checks");
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
        checks++;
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

        Duel() {
            start(game, DEFAULT);
            advance(game, game.lead);
        }
    }

    private static void lobby() {
        Match game = new Match();
        check(!game.canStart() && game.remaining() == 0, "empty lobby");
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
        check(game.mob(h) == 0 && game.sellable(h, 2, 5) == 0, "waiting hunters cannot earn CP");
        advance(game, 29);
        check(game.remaining() == 1 && !game.live(), "last second of head start");
        game.advance();
        check(game.remaining() == 1200 && game.playing(h) && game.live(), "release starts full timer");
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
        Rules smallWallet = new Rules(60, 5, 5, 0, 10, 10, 2, 80, 90, 35, 5, 0, 90, 120, 120, 40, 10, 2);
        start(game, smallWallet);
        check(game.lead == 25 && r.cp == 90, "runner bonus respects configured wallet");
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
        for (int i = 0; i < 8; i++) check(game.mob(r) == 5, "monster bounty " + i);
        check(game.mob(r) == 0 && r.mobs == 9 && r.bounties == 40, "mob cap preserves statistics");
        advance(game, 29);
        check(r.cp == 235 && game.mob(r) == 0 && r.sales == 115, "no early income or reset");
        game.advance();
        check(r.cp == 241 && r.sales == 0 && r.bounties == 0, "passive income and minute reset");
        check(game.mob(r) == 5 && game.sellable(r, 10, 20) == 12, "budgets reopen");
        game.credit(r, 201);
        check(r.cp == 447 && game.sellable(r, 2, 10) == 1, "wallet limits whole units");
        check(game.mob(r) == 3 && r.bounties == 8, "only actual payout counts against cap");
        check(r.cp == 450 && game.credit(r, Integer.MAX_VALUE) == 0, "wallet ceiling");
        check(game.sellable(r, 2, 10) == 0 && game.mob(r) == 0, "full wallet");
    }

    private static void respawnAndRewards() {
        Duel d = new Duel();
        Match game = d.game;
        Seat h = d.hunter;
        check(game.down(h, d.runner) == 35 && d.runner.cp == 115, "first PvP reward");
        check(h.cp == 64 && h.returnAt == 45 && !game.playing(h) && game.live(), "death cost and respawn delay");
        check(game.down(h, d.runner) == 0 && h.deaths == 1 && game.mob(h) == 0, "duplicate death ignored");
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
    }

    private static void victory() {
        Duel timeout = new Duel();
        advance(timeout.game, 1199);
        check(timeout.game.live() && timeout.game.remaining() == 1, "last second is playable");
        timeout.game.advance();
        check(timeout.game.winner.equals("runner") && timeout.game.remaining() == 0, "survival victory");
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
        check(group.winner.equals("hunter") && group.mob(h) == 0, "result cannot be overwritten");
    }

    private static void rematch() {
        Duel d = new Duel();
        d.game.down(d.hunter, d.runner);
        d.game.mob(d.runner);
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
