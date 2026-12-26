package dev.manhunt;

import java.util.*;

import static dev.manhunt.Setting.*;

/** One server, one round. All clocks are based on game seconds, never client time. */
public final class Match {
    /** Immutable, checked snapshot. A running round never consults the mutable TOML file. */
    public record Rules(List<Integer> values) {
        public Rules {
            String error = Setting.problem(values);
            if (!error.isEmpty()) throw new IllegalArgumentException(error);
            values = List.copyOf(values);
        }
        public int get(Setting key) { return key.get(values); }
        public boolean enabled(Setting key) { return get(key) != 0; }
        public boolean unlimited() { return get(DURATION) == 0; }
        public double factor(Setting key) { return get(key) / 100.0; }

        public int prices(int cp) { return Math.max(1, (cp * get(COST) + 50) / 100); }
        public int gridCenter(int coordinate) {
            int width = get(GRID);
            return Math.floorDiv(coordinate, width) * width + width / 2;
        }
        public float headshot(float original) {
            return (float)Math.max(0, 1 + (original - 1) * factor(HEADSHOT));
        }
    }

    public static final class Seat {
        final UUID id;
        String name, role, kit = "assault";
        boolean bot, ready, online = true, eliminated, replacementUsed;
        int cp, kills, deaths, mobs, returnAt, shieldUntil, rescueAt, lastHit, away;
        int sales, bounties, minute, controlReadyAt;
        private final Map<UUID, Integer> paid = new HashMap<>();

        Seat(UUID id, String name, String role) {
            this.id = id;
            this.name = name;
            this.role = role;
        }

        boolean runner() { return role.equals("runner"); }
        boolean alive() { return online && !eliminated && returnAt == 0; }

        private void reset(int start) {
            cp = start;
            kills = deaths = mobs = returnAt = shieldUntil = rescueAt = away = sales = bounties = minute = 0;
            lastHit = -1000;
            controlReadyAt = 0;
            eliminated = replacementUsed = false;
            ready = bot;
            paid.clear();
        }
    }

    final Map<UUID, Seat> seats = new LinkedHashMap<>();
    String phase = "lobby", winner = "";
    int now, lead;
    Rules rules;
    boolean active() { return phase.equals("headstart") || phase.equals("live"); }
    boolean live() { return phase.equals("live"); }
    boolean primaryLocked() {
        if (!active() || rules.get(PISTOL_TIME) == 0) return false;
        int loadout = rules.get(LOADOUT);
        return (loadout == 1 || loadout == 2) && now < lead + rules.get(PISTOL_TIME);
    }
    boolean playing(Seat s) { return s != null && active() && s.alive() && (live() || s.runner()); }
    /** The head start always counts down. Only untimed chases count up from release. */
    int clockSeconds() {
        if (!active()) return 0;
        if (!live()) return lead - now;
        int elapsed = now - lead;
        return rules.unlimited() ? elapsed : rules.get(DURATION) - elapsed;
    }

    boolean join(UUID id, String name, String role) {
        if (active() || !(role.equals("runner") || role.equals("hunter"))
                || (seats.containsKey(id) && seats.get(id).bot)
                || (!seats.containsKey(id) && seats.size() >= 16)) return false;
        Seat s = seats.computeIfAbsent(id, k -> new Seat(k, name, role));
        s.role = role;
        s.ready = false;
        s.online = true;
        return true;
    }

    int botCount(Rules r) {
        return r.enabled(BOTS) ? r.get(BOT_RUNNERS) + r.get(BOT_HUNTERS) : 0;
    }

    boolean fits(Rules r) {
        return seats.values().stream().filter(s -> !s.bot).count() + botCount(r) <= 16;
    }

    /** A bot has a round identity, never a login, a PlayerList entry or a player save. */
    void configureBots(Rules r) {
        if (active()) throw new IllegalStateException("Cannot replace a live roster");
        seats.values().removeIf(s -> s.bot);
        for (int i = 0; i < botCount(r) && seats.size() < 16; i++) {
            boolean runner = i < r.get(BOT_RUNNERS);
            int slot = runner ? i : i - r.get(BOT_RUNNERS);
            Seat s = new Seat(UUID.randomUUID(), "[BOT] " + (runner ? "R" : "H") + (slot + 1),
                    runner ? "runner" : "hunter");
            s.kit = switch (slot % 3) { case 1 -> "scout"; case 2 -> "support"; default -> "assault"; };
            s.bot = s.ready = true;
            seats.put(s.id, s);
        }
    }

    boolean humanRunner() { return seats.values().stream().anyMatch(s -> !s.bot && s.runner()); }

    boolean canStart() {
        return !active() && seats.values().stream().anyMatch(s -> !s.bot)
                && seats.values().stream().allMatch(s -> s.online && s.ready)
                && seats.values().stream().anyMatch(Seat::runner)
                && seats.values().stream().anyMatch(s -> !s.runner());
    }

    void start(Rules r) {
        if (!canStart() || !fits(r) || (r.unlimited() && !humanRunner())
                || seats.values().stream().filter(s -> s.bot).count() != botCount(r))
            throw new IllegalStateException("Teams not ready");
        rules = r;
        now = 0;
        winner = "";
        int runners = (int) seats.values().stream().filter(Seat::runner).count();
        int extra = Math.min(4, Math.max(0, seats.size() - runners * 2));
        lead = r.get(LEAD) + extra * r.get(EXTRA_LEAD);
        int runnerBonus = r.get(LOADOUT) == 0 ? extra * r.get(EXTRA_CP) : 0;
        seats.values().forEach(s -> s.reset(Math.min(r.get(CAP), r.get(START) + (s.runner() ? runnerBonus : 0))));
        phase = lead == 0 ? "live" : "headstart";
    }

    void finish(String team) {
        if (!active()) return;
        winner = team;
        phase = "end";
        seats.values().forEach(s -> {
            s.ready = s.bot;
            s.returnAt = s.shieldUntil = s.rescueAt = 0;
        });
    }

    void advance() {
        if (!active()) return;
        now++;
        if (now >= lead) phase = "live";
        for (Seat s : seats.values()) {
            if (!s.online && ++s.away >= rules.get(GRACE)) s.eliminated = true;
            if (s.returnAt > 0 && s.returnAt <= now && s.online && !s.eliminated) {
                s.returnAt = 0;
                s.shieldUntil = now + rules.get(s.runner() ? RUNNER_SHIELD : SHIELD);
            }
            if (s.minute != now / 60) {
                s.sales = s.bounties = 0;
                s.minute = now / 60;
            }
            if (live() && (now - lead) > 0 && (now - lead) % 30 == 0 && playing(s))
                credit(s, rules.get(PASSIVE));
        }
        checkVictory();
    }

    private void checkVictory() {
        boolean runner = false, hunter = false, connectedRunner = false, connectedHunter = false;
        for (Seat s : seats.values()) {
            if (s.eliminated) continue;
            if (s.runner()) {
                runner = true;
                connectedRunner |= s.alive();
            } else {
                hunter = true;
                connectedHunter |= s.online;
            }
        }
        if (!runner || !hunter) finish(runner ? "runner" : hunter ? "hunter" : "draw");
        else if (seats.values().stream().noneMatch(s -> !s.bot && !s.eliminated))
            finish("draw");
        else if (rules.unlimited() && seats.values().stream().noneMatch(s -> !s.bot && s.runner() && !s.eliminated))
            finish("hunter");
        else if (!rules.unlimited() && now >= lead + rules.get(DURATION))
            finish(connectedRunner ? "runner" : connectedHunter ? "hunter" : "draw");
    }

    boolean dragonKilled(Seat killer) {
        if (!playing(killer) || !killer.runner() || !rules.enabled(DRAGON)) return false;
        finish("runner");
        return true;
    }

    int credit(Seat s, int amount) {
        int add = Math.min(rules.get(CAP) - s.cp, Math.max(0, amount));
        s.cp += add;
        return add;
    }

    int mob(Seat s, MobRewards.Tier tier) {
        if (!playing(s)) return 0;
        s.mobs++;
        int add = credit(s, Math.min(tier.payout(rules.get(MOB)), rules.get(FARM) - s.bounties));
        s.bounties += add;
        return add;
    }

    int sellable(Seat s, int unit, int stock) {
        if (!playing(s) || unit <= 0) return 0;
        return Math.max(0, Math.min(stock, Math.min(rules.get(CAP) - s.cp, rules.get(SALES) - s.sales) / unit));
    }

    int down(Seat victim, Seat killer) {
        if (!playing(victim)) return 0;
        int bonus = 0;
        if (playing(killer) && killer.runner() != victim.runner()) {
            killer.kills++;
            if (killer.paid.getOrDefault(victim.id, 0) <= now) {
                bonus = credit(killer, rules.get(BOUNTY));
                killer.paid.put(victim.id, now + rules.get(REPEAT));
            }
        }
        victim.deaths++;
        int lives = rules.get(victim.runner() ? RUNNER_LIVES : HUNTER_LIVES);
        if (lives > 0 && victim.deaths >= lives) victim.eliminated = true;
        else victim.returnAt = now + rules.get(victim.runner() ? RUNNER_RESPAWN : RESPAWN);
        if (!victim.runner()) victim.cp -= Math.min(rules.get(FEE_CAP), victim.cp * rules.get(FEE) / 100);
        checkVictory();
        return bonus;
    }
}
