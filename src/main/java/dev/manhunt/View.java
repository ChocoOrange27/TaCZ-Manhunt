package dev.manhunt;

import java.util.List;

/** Personalized server snapshot. Field units are seconds, blocks and CP. */
public record View(
        boolean open, boolean admin, String phase, int seconds, String winner,
        String role, String kit, boolean ready, boolean eliminated, int cp, int kills, int deaths, int mobs,
        int respawn, int protection, int rescue, int nextPing, int duration, int lead,
        String target, String dimension, int x, int z, int age,
        List<Member> members, List<Offer> offers, String message, boolean sprint, boolean decoy,
        long revision, List<Integer> settings, String saveStatus, int alertTier, int alertBearing
) {
    public boolean unlimited() { return duration == 0; }
    public boolean counter() { return Setting.COUNTER.get(settings) != 0; }
    public boolean released() {
        return !role.equals("none") && !eliminated && respawn == 0 &&
                (phase.equals("live") || phase.equals("headstart") && role.equals("runner") != counter());
    }
    public boolean signals() {
        return role.equals("runner") ? (Setting.REVERSE_TRACK.get(settings) & 1) != 0 :
                role.equals("hunter") && Setting.SIGNALS.get(settings) != 0;
    }
    public boolean compass() {
        return role.equals("runner") ? (Setting.REVERSE_TRACK.get(settings) & 2) != 0 :
                role.equals("hunter") && Setting.COMPASS.get(settings) != 0;
    }

    /** Live snapshots count down in survival mode and up in dragon mode. */
    public int chaseElapsed() {
        if (!phase.equals("live")) return 0;
        return unlimited() ? seconds : duration - seconds;
    }

    public int elapsed() {
        return switch (phase) {
            case "headstart" -> lead - seconds;
            case "live" -> lead + chaseElapsed();
            default -> 0;
        };
    }

    public boolean pistolsOnly() {
        int kitId = Setting.LOADOUT.get(settings);
        return (kitId == 1 || kitId == 2) && !unlimited() && Setting.PISTOL_TIME.get(settings) >= duration;
    }

    public record Member(String name, String role, String kit, boolean online, boolean ready,
                         boolean eliminated, int kills, int deaths, boolean bot) {}
    /** The two language strings, purchase quantity and tooltip are static across clients. */
    public record Offer(String key, int price, int owned, int cooldown) {
        private Catalog.Entry entry() { return Catalog.get(key); }
        public String category() { return entry().category(); }
        public String group() { return entry().group(); }
        public String zh() { return entry().zh(); }
        public String en() { return entry().en(); }
        public int count() { return entry().count(); }
        public String tipZh() { return entry().tipZh(); }
        public String tipEn() { return entry().tipEn(); }
    }
}
