package dev.manhunt;

import java.util.*;

/** One server, one round. All clocks are based on game seconds, never client time. */
public final class Match {
    public record Rules(int duration, int lead, int respawn, int shield, int grace, int ping, int delay,
                        int starting, int cap, int reward, int mob, int passive, int rescue,
                        int sellerCap, int killCooldown, int mobCap, int healAfter, int healRate) {
        public Rules {
            if (duration < 1 || lead < 1 || ping < 1 || delay < 1 || respawn < 1 || grace < 1
                    || cap < starting || starting < 0) throw new IllegalArgumentException("invalid rules");
        }
    }

    public static final class Seat {
        final UUID id;
        String name, role, kit = "assault";
        boolean ready, online = true, eliminated, replacementUsed;
        int cp, kills, deaths, mobs, returnAt, shieldUntil, rescueAt, lastHit, away;
        int sales, bounties, minute;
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
            eliminated = ready = replacementUsed = false;
            paid.clear();
        }
    }

    final Map<UUID, Seat> seats = new LinkedHashMap<>();
    String phase = "lobby", winner = "";
    int now, lead;
    Rules rules;
    boolean active() { return phase.equals("headstart") || phase.equals("live"); }
    boolean live() { return phase.equals("live"); }
    boolean playing(Seat s) { return s != null && active() && s.alive() && (live() || s.runner()); }
    int remaining() { return active() ? lead + (live() ? rules.duration : 0) - now : 0; }

    boolean join(UUID id, String name, String role) {
        if (active() || !(role.equals("runner") || role.equals("hunter"))
                || (!seats.containsKey(id) && seats.size() >= 16)) return false;
        Seat s = seats.computeIfAbsent(id, k -> new Seat(k, name, role));
        s.role = role;
        s.ready = false;
        s.online = true;
        return true;
    }

    boolean canStart() {
        return !active() && seats.values().stream().allMatch(s -> s.online && s.ready)
                && seats.values().stream().anyMatch(Seat::runner)
                && seats.values().stream().anyMatch(s -> !s.runner());
    }

    void start(Rules r) {
        if (!canStart()) throw new IllegalStateException("Teams not ready");
        rules = r;
        now = 0;
        winner = "";
        int runners = (int) seats.values().stream().filter(Seat::runner).count();
        int extra = Math.min(4, Math.max(0, seats.size() - runners * 2));
        lead = r.lead + extra * 5;
        seats.values().forEach(s -> s.reset(Math.min(r.cap, r.starting + (s.runner() ? extra * 15 : 0))));
        phase = "headstart";
    }

    void finish(String team) {
        if (!active()) return;
        winner = team;
        phase = "end";
        seats.values().forEach(s -> {
            s.ready = false;
            s.returnAt = s.shieldUntil = s.rescueAt = 0;
        });
    }

    void advance() {
        if (!active()) return;
        now++;
        if (now >= lead) phase = "live";
        for (Seat s : seats.values()) {
            if (!s.online && ++s.away >= rules.grace) s.eliminated = true;
            if (s.returnAt > 0 && s.returnAt <= now && s.online && !s.eliminated) {
                s.returnAt = 0;
                s.shieldUntil = now + rules.shield;
            }
            if (s.minute != now / 60) {
                s.sales = s.bounties = 0;
                s.minute = now / 60;
            }
            if (live() && (now - lead) > 0 && (now - lead) % 30 == 0 && playing(s))
                credit(s, rules.passive);
        }
        checkVictory();
    }

    private void checkVictory() {
        boolean runner = false, hunter = false, connectedRunner = false, connectedHunter = false;
        for (Seat s : seats.values()) {
            if (s.eliminated) continue;
            if (s.runner()) {
                runner = true;
                connectedRunner |= s.online;
            } else {
                hunter = true;
                connectedHunter |= s.online;
            }
        }
        if (!runner || !hunter) finish(runner ? "runner" : hunter ? "hunter" : "draw");
        else if (now >= lead + rules.duration)
            finish(connectedRunner ? "runner" : connectedHunter ? "hunter" : "draw");
    }

    int credit(Seat s, int amount) {
        int add = Math.min(rules.cap - s.cp, Math.max(0, amount));
        s.cp += add;
        return add;
    }

    int mob(Seat s) {
        if (!playing(s)) return 0;
        s.mobs++;
        int add = credit(s, Math.min(rules.mob, rules.mobCap - s.bounties));
        s.bounties += add;
        return add;
    }

    int sellable(Seat s, int unit, int stock) {
        if (!playing(s) || unit <= 0) return 0;
        return Math.max(0, Math.min(stock, Math.min(rules.cap - s.cp, rules.sellerCap - s.sales) / unit));
    }

    int down(Seat victim, Seat killer) {
        if (!playing(victim)) return 0;
        int bonus = 0;
        if (playing(killer) && killer.runner() != victim.runner()) {
            killer.kills++;
            if (killer.paid.getOrDefault(victim.id, 0) <= now) {
                bonus = credit(killer, rules.reward);
                killer.paid.put(victim.id, now + rules.killCooldown);
            }
        }
        victim.deaths++;
        if (victim.runner()) victim.eliminated = true;
        else {
            victim.returnAt = now + rules.respawn;
            victim.cp -= Math.min(20, victim.cp / 5);
        }
        checkVictory();
        return bonus;
    }
}
