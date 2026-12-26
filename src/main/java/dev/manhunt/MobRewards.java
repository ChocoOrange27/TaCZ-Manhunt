package dev.manhunt;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Shared by the server and the read-only bounty guide. No client-provided reward values. */
public final class MobRewards {
    private MobRewards() {}

    public enum Tier {
        NONE(0, "最小型史莱姆和岩浆怪、末影龙", "Tiny slimes/cubes, Ender Dragon", "ender_dragon"),
        SMALL(2, "蠹虫、末影螨、恼鬼、中大型史莱姆和岩浆怪", "Silverfish, vexes, larger slimes/cubes…",
                "silverfish", "endermite", "vex", "slime", "magma_cube"),
        COMMON(5, "僵尸、蜘蛛及其他敌怪", "Zombies, spiders, other hostiles"),
        RANGED(7, "骷髅、流浪者、沼骸、溺尸、掠夺者、洞穴蜘蛛、猪灵", "Skeletons, drowned, pillagers…",
                "skeleton", "stray", "bogged", "drowned", "pillager", "cave_spider", "piglin"),
        DANGER(9, "苦力怕、女巫、幻翼、守卫者、僵尸疣猪兽", "Creepers, witches, phantoms…",
                "creeper", "witch", "phantom", "guardian", "zoglin"),
        HUNT(12, "烈焰人、末影人、恶魂、凋灵骷髅、疣猪兽、旋风人", "Blazes, endermen, ghasts…",
                "blaze", "enderman", "ghast", "wither_skeleton", "hoglin", "breeze"),
        ELITE(16, "卫道士、猪灵蛮兵、潜影贝、闪电苦力怕", "Charged creepers, brutes, shulkers…",
                "vindicator", "piglin_brute", "shulker"),
        RAID(24, "唤魔者、劫掠兽、远古守卫者、幻术师", "Evokers, ravagers, elder guardians…",
                "evoker", "ravager", "elder_guardian", "illusioner"),
        BOSS(40, "监守者、凋灵", "Wardens, withers", "warden", "wither");

        private final int points;
        private final String zh, en;
        private final List<String> ids;
        Tier(int points, String zh, String en, String... ids) {
            this.points = points;
            this.zh = zh;
            this.en = en;
            this.ids = List.of(ids);
        }

        public String description(boolean chinese) { return chinese ? zh : en; }

        public int payout(int base) {
            if (base <= 0 || points == 0) return 0;
            return Math.max(1, (base * points + 2) / 5);
        }
    }

    private static final Map<String, Tier> TYPES = new HashMap<>();
    static {
        for (Tier tier : Tier.values()) {
            for (String id : tier.ids) {
                if (TYPES.put("minecraft:" + id, tier) != null) throw new IllegalStateException(id);
            }
        }
    }

    /** Call only for entities implementing Enemy. Derive size and powered state on the server. */
    static Tier tier(String type, int slimeSize, boolean charged) {
        if (slimeSize == 1) return Tier.NONE;
        if (charged) return Tier.ELITE;
        return TYPES.getOrDefault(type, Tier.COMMON);
    }

}
