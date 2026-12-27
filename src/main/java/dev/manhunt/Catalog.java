package dev.manhunt;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Pure catalog shared by the two sides. Prices and eligibility are resolved on the server only. */
final class Catalog {
    private Catalog() {}

    record Entry(String key, String category, String group, String zh, String en, int count, int cost,
                 String tipZh, String tipEn) {
        boolean control() { return key.equals("flash") || key.equals("smoke") || key.equals("slow"); }
        boolean sell() { return category.equals("sell"); }
        boolean gun() { return category.equals("gun"); }
    }

    static final int CONTROL_SECONDS = 12;
    private static final Map<String, Entry> ITEMS = new LinkedHashMap<>();
    static Entry get(String key) { return ITEMS.get(key); }
    static Collection<Entry> entries() { return ENTRIES; }

    private static void put(Entry entry) {
        if (ITEMS.putIfAbsent(entry.key(), entry) != null) throw new IllegalStateException(entry.key());
    }

    private static void gear(String key, String group, String zh, String en, int count, int price,
                             String help, String hint) {
        var e = new Entry(key, "gear", group, zh, en, count, price, help, hint);
        if (e.control()) {
            e = new Entry(key, "gear", group, zh, en, count, price,
                    help + "\n会影响自己和队友。控场瓶共享 " + CONTROL_SECONDS + " 秒购买冷却。",
                    hint + "\nAffects allies and you. Control flasks share a " + CONTROL_SECONDS + "s buy cooldown.");
        }
        put(e);
    }

    private static void sell(String key, String zh, String en, int price) {
        put(new Entry(key, "sell", "sell", zh, en, 1, price, "", ""));
    }

    static {
        for (var gun : ArmsMarket.GUNS) {
            var label = gun.name() + " · " + ArmsMarket.ammo(gun.ammo()).name();
            put(new Entry(gun.key(), "gun", gun.group(), label, label, 1, gun.cost(),
                    "满弹 " + gun.loaded() + " 发，备弹另购。\n" + gun.zh(),
                    gun.loaded() + " loaded. Buy spares separately.\n" + gun.en()));
        }
        for (var ammo : ArmsMarket.AMMO) {
            String guns = ArmsMarket.GUNS.stream().filter(g -> g.ammo().equals(ammo.key()))
                    .map(ArmsMarket.Gun::name).collect(Collectors.joining(" / "));
            var label = ammo.name() + " · " + guns;
            put(new Entry(ammo.key(), "ammo", "ammo", label, label, ammo.count(), ammo.cost(),
                    "散装弹药，关闭商店后按 R 装填。", "Loose rounds. Close the shop and press R to reload."));
        }
        for (var mod : ArmsMarket.ATTACHMENTS) {
            var models = ArmsMarket.GUNS.stream().filter(g -> mod.guns().contains(g.key()))
                    .map(ArmsMarket.Gun::name).toList();
            // Vanilla wraps tooltips at 170 px. Keep the purchase and fit status on screen.
            String guns = String.join(" / ", models.subList(0, Math.min(6, models.size())));
            boolean more = models.size() > 6;
            put(new Entry(mod.key(), "attachment", mod.group(), mod.zh(), mod.en(), 1, mod.cost(),
                    mod.tipZh() + "\n持枪按 Z 安装。适配 " + guns + (more ? " 等 " + models.size() + " 款" : ""),
                    mod.tipEn() + "\nHold gun, press Z. Fits " + guns + (more ? " and " + (models.size() - 6) + " more" : "")));
        }
        // Decoy is an immediate action and uses its own configured price.
        gear("decoy", "tactical", "信号诱饵", "Signal decoy", 1, 0,
                "立即在脚下留下假信号，无法误导指南针。", "Leave a false ping here. Does not affect compasses.");
        gear("flash", "tactical", "闪光瓶", "Flash flask", 1, 26,
                "投掷后短暂致盲，直接命中约 3 秒。", "Splash blindness for up to 3s.");
        gear("smoke", "tactical", "障眼云瓶", "Veil flask", 1, 38,
                "投出滞留药云，进入者短暂失明。适合封路。", "A lingering cloud briefly blinds players inside it.");
        gear("slow", "tactical", "缓速瓶", "Slow flask", 1, 24,
                "喷溅迟缓 II，直接命中约 5 秒。", "Splash Slowness II for up to 5s.");
        gear("heal", "tactical", "急救瓶", "Med flask", 1, 18,
                "喷溅瞬间治疗 II，落点附近敌我都能恢复。", "Splash Healing II. Also heals enemies near impact.");
        gear("speed", "tactical", "冲刺瓶", "Sprint flask", 1, 28,
                "喷溅迅捷，直接命中约 15 秒，队友可共享。", "Splash Speed for up to 15s. Share it with your team.");
        gear("web", "tactical", "蜘蛛网", "Cobweb", 2, 22,
                "减慢穿过的玩家，适合封锁窄路。", "Slow movement through a narrow passage.");
        gear("pearl", "tactical", "末影珍珠", "Ender pearl", 1, 45,
                "越过障碍，传送会受伤。", "Teleport past cover at a small health cost.");

        gear("bread", "survival", "面包", "Bread", 4, 8, "便宜的口粮。", "Budget rations.");
        gear("steak", "survival", "牛排", "Steak", 4, 13, "长途奔跑前补充饱食度。", "Food for a long sprint.");
        gear("medical", "survival", "金苹果", "Golden apple", 1, 36,
                "短暂生命恢复与伤害吸收。", "Regeneration and absorption.");
        gear("water", "survival", "水桶", "Water bucket", 1, 24, "灭火或缓冲下落。", "Extinguish fires or break a fall.");
        gear("blocks", "survival", "圆石", "Cobblestone", 32, 10, "搭桥、修建掩体。", "Bridge gaps or build cover.");
        gear("torches", "survival", "火把", "Torches", 16, 6, "照亮和标记路线。", "Mark and light a route.");
        gear("shield", "survival", "盾牌", "Shield", 1, 30, "防御近战和箭矢。", "Defend against melee and arrows.");
        gear("fireproof", "survival", "抗火药水", "Fire Resistance", 1, 42,
                "饮用后可短时抵御熔岩与火。", "Drink to withstand lava and fire.");
        gear("vision", "survival", "夜视药水", "Night Vision", 1, 26,
                "饮用后看清黑暗区域。", "Drink to see in dark areas.");
        gear("boat", "survival", "橡木船", "Oak boat", 1, 16, "穿过河流，可载一名队友。", "Cross water with a teammate.");
        gear("ladder", "survival", "梯子", "Ladder", 12, 9, "攀登崖壁，留下队友也能用的路线。", "Make a climbable route for your team.");

        sell("logs", "原木", "Logs", 2);
        sell("coal", "煤炭", "Coal", 3);
        sell("iron", "铁锭", "Iron ingot", 10);
        sell("gold", "金锭", "Gold ingot", 15);
        sell("diamond", "钻石", "Diamond", 48);
        sell("emerald", "绿宝石", "Emerald", 16);
    }

    private static final List<Entry> ENTRIES = List.copyOf(ITEMS.values());
}
