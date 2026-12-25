package dev.manhunt;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;

import static dev.manhunt.Match.Seat;

/** Immutable catalog. Only the key travels from the client. No creative-mode insertion fallback. */
final class Shop {
    record Product(String key, String category, String zh, String en, int count, int cost,
                   Function<ServerPlayer, ItemStack> make, Predicate<ItemStack> accepts) {
        boolean available(Match game, Seat seat) {
            if (category.equals("gun")) return !game.primaryLocked();
            return !key.equals("45acp") || Arsenal.starter(seat.kit, game.rules).equals("m1911");
        }
        int price(Match game) {
            return accepts != null ? cost : game.rules.prices(cost);
        }
        int stock(ServerPlayer p) {
            return accepts == null ? 0 : p.getInventory().items.stream().filter(accepts).mapToInt(ItemStack::getCount).sum();
        }
    }

    private static final Map<String, Product> catalog = new LinkedHashMap<>();
    static {
        gun("m4a1", "M4A1 · 5.56", 115);
        gun("hk_mp5a5", "MP5A5 · 9 mm", 95);
        gun("ak47", "AK-47 · 7.62×39", 115);
        gun("mk14", "Mk 14 · .308", 155);
        gun("m870", "M870 · 12 GA", 90);
        ammo("556x45", "5.56×45 · M4A1", 30, 15);
        ammo("9mm", "9 mm · MP5A5 / G17", 30, 12);
        ammo("762x39", "7.62×39 · AK-47", 30, 15);
        ammo("308", ".308 · Mk 14", 20, 20);
        ammo("12g", "12 GA · M870", 12, 14);
        ammo("45acp", ".45 ACP · M1911", 14, 8);
        gear("sight_t2", "T2 红点 · 除手枪与 M870", "T2 · except pistols / M870", 1, 32, p -> Arsenal.attachment("sight_t2"));
        gear("grip_vertical_military", "握把 · M4 / MP5 / Mk14", "Grip · M4 / MP5 / Mk14", 1, 28, p -> Arsenal.attachment("grip_vertical_military"));
        gear("medical", "金苹果", "Golden apple", 1, 36, p -> new ItemStack(Items.GOLDEN_APPLE));
        gear("bread", "面包", "Bread", 4, 8, p -> new ItemStack(Items.BREAD, 4));
        gear("steak", "牛排", "Steak", 4, 13, p -> new ItemStack(Items.COOKED_BEEF, 4));
        gear("water", "水桶", "Water bucket", 1, 24, p -> new ItemStack(Items.WATER_BUCKET));
        gear("pearl", "末影珍珠", "Ender pearl", 1, 45, p -> new ItemStack(Items.ENDER_PEARL));
        gear("blocks", "圆石", "Cobblestone", 32, 10, p -> new ItemStack(Items.COBBLESTONE, 32));
        gear("torches", "火把", "Torches", 16, 6, p -> new ItemStack(Items.TORCH, 16));
        gear("shield", "盾牌", "Shield", 1, 30, p -> new ItemStack(Items.SHIELD));
        sell("logs", "原木", "Logs", 2, s -> s.is(ItemTags.LOGS));
        sell("coal", "煤炭", "Coal", 3, s -> s.is(Items.COAL));
        sell("iron", "铁锭", "Iron ingot", 10, s -> s.is(Items.IRON_INGOT));
        sell("gold", "金锭", "Gold ingot", 15, s -> s.is(Items.GOLD_INGOT));
        sell("diamond", "钻石", "Diamond", 48, s -> s.is(Items.DIAMOND));
        sell("emerald", "绿宝石", "Emerald", 16, s -> s.is(Items.EMERALD));
    }

    private static void gun(String key, String name, int price) {
        catalog.put(key, new Product(key, "gun", name, name, 1, price, p -> Arsenal.gun(p, key), null));
    }

    private static void ammo(String key, String name, int count, int price) {
        catalog.put(key, new Product(key, "ammo", name, name, count, price, p -> Arsenal.ammo(key, count), null));
    }

    private static void gear(String key, String zh, String en, int count, int price, Function<ServerPlayer, ItemStack> make) {
        catalog.put(key, new Product(key, "gear", zh, en, count, price, make, null));
    }

    private static void sell(String key, String zh, String en, int price, Predicate<ItemStack> accepts) {
        catalog.put(key, new Product(key, "sell", zh, en, 1, price, null,
                s -> !s.isEmpty() && s.getComponentsPatch().isEmpty() && accepts.test(s)));
    }

    static List<View.Offer> offers(ServerPlayer p, Match game, Seat s) {
        List<View.Offer> result = new ArrayList<>();
        if (s.runner() && game.rules.enabled(Setting.SIGNALS) && game.rules.get(Setting.DECOY) > 0)
            result.add(new View.Offer("decoy", "gear", "信号诱饵", "Signal decoy", 1, game.rules.get(Setting.DECOY), 0));
        for (Product t : catalog.values()) {
            if (!t.available(game, s)) continue;
            int price = t.price(game);
            result.add(new View.Offer(t.key, t.category, t.zh, t.en, t.count, price,
                    game.sellable(s, price, t.stock(p))));
        }
        return result;
    }

    // Reserve all space before changing a single slot. Main inventory only, never drop overflow.
    static boolean insert(ServerPlayer p, ItemStack order) {
        if (order.isEmpty() || order.getCount() > order.getMaxStackSize()) return false;
        var inv = p.getInventory();
        int empty = -1, space = 0;
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack slot = inv.items.get(i);
            if (slot.isEmpty() && empty < 0) empty = i;
            else if (ItemStack.isSameItemSameComponents(slot, order))
                space += Math.max(0, slot.getMaxStackSize() - slot.getCount());
        }
        if (empty < 0 && space < order.getCount()) return false;
        int left = order.getCount();
        for (ItemStack slot : inv.items) {
            if (!ItemStack.isSameItemSameComponents(slot, order)) continue;
            int n = Math.min(left, Math.max(0, slot.getMaxStackSize() - slot.getCount()));
            slot.grow(n);
            left -= n;
            if (left == 0) break;
        }
        if (left > 0) inv.setItem(empty, order.copyWithCount(left));
        inv.setChanged();
        p.inventoryMenu.broadcastChanges();
        return true;
    }

    static String trade(Match game, Seat seat, ServerPlayer p, boolean sell, String key) {
        Product t = catalog.get(key);
        if (!game.playing(seat) || t == null || sell != (t.accepts != null) || p.containerMenu != p.inventoryMenu)
            return say(p, "现在无法交易", "Trade unavailable");
        if (!t.available(game, seat))
            return t.category.equals("gun") ? say(p, "手枪阶段暂不能购买主武器", "Primary weapons unlock after the pistol phase")
                    : say(p, "本局未供应该弹药", "Ammo unavailable this round");
        int price = t.price(game);
        if (!sell) {
            if (seat.cp < price) return say(p, "CP 不足", "Insufficient CP");
            ItemStack item = t.make.apply(p);
            if (item.isEmpty()) return say(p, "枪包缺少此物品", "Missing gun pack entry");
            if (!insert(p, item)) return say(p, "背包已满", "Inventory full");
            seat.cp -= price;
            return say(p, t.zh, t.en) + "  −" + price + " CP";
        }

        int amount = game.sellable(seat, price, t.stock(p));
        if (amount < 1) return say(p, "无可售物资或已达上限", "No stock or limit reached");
        int left = amount;
        for (ItemStack slot : p.getInventory().items) {
            if (!t.accepts.test(slot)) continue;
            int take = Math.min(left, slot.getCount());
            slot.shrink(take);
            left -= take;
            if (left == 0) break;
        }
        int paid = game.credit(seat, (amount - left) * price);
        seat.sales += paid;
        p.getInventory().setChanged();
        p.inventoryMenu.broadcastChanges();
        return say(p, "已出售 ", "Sold ") + (amount - left) + "  +" + paid + " CP";
    }

    static String rescue(Match game, Seat s, ServerPlayer p) {
        if (!game.playing(s) || p.containerMenu != p.inventoryMenu || s.rescueAt > game.now)
            return say(p, "应急补给暂不可用", "Resupply unavailable");
        String gun = Arsenal.heldGun(p.getMainHandItem());
        if (gun.isEmpty()) gun = Arsenal.heldGun(p.getOffhandItem());
        if (gun.isEmpty()) {
            for (ItemStack stack : p.getInventory().items) {
                gun = Arsenal.heldGun(stack);
                if (!gun.isEmpty()) break;
            }
        }
        boolean lost = gun.isEmpty();
        if (lost && !game.rules.enabled(Setting.REPLACEMENT))
            return say(p, "本局关闭了丢枪补发", "Gun replacement disabled");
        if (lost && s.replacementUsed)
            return say(p, "本局已补发过枪械", "Replacement already issued this round");
        String starter = Arsenal.starter(s.kit, game.rules);
        Product product = catalog.get(gun);
        if (!lost && !gun.equals(starter) && (product == null || !product.category.equals("gun")))
            return say(p, "仅支持开局或补给站枪械", "Starter or shop weapons only");
        String id = Arsenal.ammoFor(gun);
        if (!lost && (id.isEmpty() || Arsenal.hasAmmo(p, id)))
            return say(p, "手中枪械仍有可用弹药", "You still have ammunition");
        ItemStack supply = lost ? Arsenal.gun(p, starter) : Arsenal.ammo(id, game.rules.get(Setting.RESCUE_AMMO));
        if (!insert(p, supply)) return say(p, "请检查背包空间和枪包", "Check space and gun pack");
        s.rescueAt = game.now + game.rules.get(Setting.RESCUE);
        if (lost) s.replacementUsed = true;
        return say(p, "应急补给已送达", "Emergency supplies received");
    }

    static String say(ServerPlayer p, String zh, String en) {
        return p.clientInformation().language().startsWith("zh") ? zh : en;
    }
}

