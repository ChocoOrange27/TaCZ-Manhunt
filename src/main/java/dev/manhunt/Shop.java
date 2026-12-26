package dev.manhunt;

import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import dev.manhunt.Catalog.Entry;
import dev.manhunt.Match.Seat;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

import java.util.*;
import java.util.function.Predicate;

/** Only an intent and a key come from the client. Inventory checks and prices are server-owned. */
final class Shop {
    private static final Map<String, Predicate<ItemStack>> BUYBACK = Map.of(
            "logs", s -> s.is(ItemTags.LOGS), "coal", s -> s.is(Items.COAL),
            "iron", s -> s.is(Items.IRON_INGOT), "gold", s -> s.is(Items.GOLD_INGOT),
            "diamond", s -> s.is(Items.DIAMOND), "emerald", s -> s.is(Items.EMERALD));
    private static final Map<String, ItemStack> GEAR = Map.ofEntries(
            Map.entry("flash", flask("flash", Items.SPLASH_POTION, MobEffects.BLINDNESS, 60, 0, 0xffeb93)),
            Map.entry("smoke", flask("smoke", Items.LINGERING_POTION, MobEffects.BLINDNESS, 60, 0, 0x485468)),
            Map.entry("slow", flask("slow", Items.SPLASH_POTION, MobEffects.MOVEMENT_SLOWDOWN, 100, 1, 0x6ba1ee)),
            Map.entry("heal", flask("heal", Items.SPLASH_POTION, MobEffects.HEAL, 1, 1, 0xff5353)),
            Map.entry("speed", flask("speed", Items.SPLASH_POTION, MobEffects.MOVEMENT_SPEED, 300, 0, 0x59dbc1)),
            Map.entry("web", new ItemStack(Items.COBWEB)),
            Map.entry("pearl", new ItemStack(Items.ENDER_PEARL)),
            Map.entry("bread", new ItemStack(Items.BREAD)),
            Map.entry("steak", new ItemStack(Items.COOKED_BEEF)),
            Map.entry("medical", new ItemStack(Items.GOLDEN_APPLE)),
            Map.entry("water", new ItemStack(Items.WATER_BUCKET)),
            Map.entry("blocks", new ItemStack(Items.COBBLESTONE)),
            Map.entry("torches", new ItemStack(Items.TORCH)),
            Map.entry("shield", new ItemStack(Items.SHIELD)),
            Map.entry("fireproof", PotionContents.createItemStack(Items.POTION, Potions.FIRE_RESISTANCE)),
            Map.entry("vision", PotionContents.createItemStack(Items.POTION, Potions.NIGHT_VISION)),
            Map.entry("boat", new ItemStack(Items.OAK_BOAT)),
            Map.entry("ladder", new ItemStack(Items.LADDER)));

    private static ItemStack flask(String key, Item type, Holder<MobEffect> effect, int ticks, int amplifier, int color) {
        ItemStack bottle = new ItemStack(type);
        bottle.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.of(color),
                List.of(new MobEffectInstance(effect, ticks, amplifier))));
        bottle.set(DataComponents.ITEM_NAME, Component.translatable("taczmanhunt.item." + key));
        return bottle;
    }

    static ItemStack make(LivingEntity p, Entry e) {
        return switch (e.category()) {
            case "gun" -> Arsenal.gun(p, e.key());
            case "ammo" -> Arsenal.ammo(e.key(), e.count());
            case "gear" -> e.group().equals("attachment") ? Arsenal.attachment(e.key())
                    : GEAR.getOrDefault(e.key(), ItemStack.EMPTY).copyWithCount(e.count());
            default -> ItemStack.EMPTY;
        };
    }

    private static boolean accepts(String key, ItemStack stack) {
        return !stack.isEmpty() && stack.getComponentsPatch().isEmpty() && BUYBACK.get(key).test(stack);
    }

    private static int stock(ServerPlayer player, String key) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items)
            if (accepts(key, stack)) count += stack.getCount();
        return count;
    }

    // Count loose ammunition and unmounted attachments separately from what is inside a gun.
    private static void count(Map<String, Integer> result, ItemStack stack) {
        if (stack.isEmpty()) return;
        ResourceLocation id = switch (stack.getItem()) {
            case IGun gun -> gun.getGunId(stack);
            case IAmmo ammo -> ammo.getAmmoId(stack);
            case IAttachment attachment -> attachment.getAttachmentId(stack);
            default -> null;
        };
        if (id != null) {
            if ("tacz".equals(id.getNamespace())) result.merge(id.getPath(), stack.getCount(), Integer::sum);
            return;
        }
        for (var pair : GEAR.entrySet()) {
            if (ItemStack.isSameItemSameComponents(stack, pair.getValue())) {
                result.merge(pair.getKey(), stack.getCount(), Integer::sum);
                return;
            }
        }
    }

    private static int price(Match game, Entry e) {
        if (e.sell()) return e.cost();
        if (e.key().equals("decoy")) return game.rules.get(Setting.DECOY);
        return game.rules.prices(e.cost());
    }

    static List<View.Offer> offers(ServerPlayer p, Match game, Seat s, int decoyWait) {
        List<View.Offer> result = new ArrayList<>(Catalog.entries().size());
        Map<String, Integer> owned = new HashMap<>();
        for (ItemStack stack : p.getInventory().items) count(owned, stack);
        count(owned, p.getOffhandItem());
        String starter = Arsenal.ammoFor(Arsenal.starter(s.kit, game.rules));
        String current = Arsenal.heldGun(p.getMainHandItem());
        String first = current.isEmpty() ? starter : Arsenal.ammoFor(current);
        View.Offer heldAmmo = null, starterAmmo = null;
        for (Entry e : Catalog.entries()) {
            if (e.gun() && game.primaryLocked()) continue;
            boolean decoy = e.key().equals("decoy");
            int cost = price(game, e);
            if (decoy && (!game.rules.signals(!s.runner()) || cost <= 0)) continue;
            int quantity = e.sell() ? game.sellable(s, cost, stock(p, e.key())) : owned.getOrDefault(e.key(), 0);
            int cooldown = decoy ? decoyWait : e.control() ? Math.max(0, s.controlReadyAt - game.now) : 0;
            var offer = new View.Offer(e.key(), cost, quantity, cooldown);
            if (e.category().equals("ammo") && e.key().equals(first)) heldAmmo = offer;
            else if (e.category().equals("ammo") && e.key().equals(starter)) starterAmmo = offer;
            else result.add(offer);
        }
        if (starterAmmo != null) result.addFirst(starterAmmo);
        if (heldAmmo != null) result.addFirst(heldAmmo);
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
        Entry t = Catalog.get(key);
        if (!game.playing(seat) || t == null || sell != t.sell() || key.equals("decoy") || p.containerMenu != p.inventoryMenu)
            return say(p, "现在无法交易", "Trade unavailable");
        if (t.gun() && game.primaryLocked())
            return say(p, "公平手枪阶段禁止另购枪械", "Gun purchases locked during the pistol phase");
        int price = price(game, t);
        if (!sell) {
            if (t.control() && seat.controlReadyAt > game.now)
                return say(p, "控场瓶购买冷却 ", "Control flasks ready in ") + (seat.controlReadyAt - game.now) + "s";
            if (seat.cp < price) return say(p, "CP 不足", "Insufficient CP");
            ItemStack item = make(p, t);
            if (item.isEmpty()) return say(p, "枪包缺少此物品", "Missing gun pack entry");
            if (!insert(p, item)) return say(p, "背包已满", "Inventory full");
            seat.cp -= price;
            if (t.control()) seat.controlReadyAt = game.now + Catalog.CONTROL_SECONDS;
            return say(p, t.zh(), t.en()) + "  −" + price + " CP";
        }

        int amount = game.sellable(seat, price, stock(p, key));
        if (amount < 1) return say(p, "无可售物资或已达上限", "No stock or limit reached");
        int left = amount;
        for (ItemStack slot : p.getInventory().items) {
            if (!accepts(key, slot)) continue;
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
        if (!lost && !gun.equals(starter) && ArmsMarket.gun(gun) == null)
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

