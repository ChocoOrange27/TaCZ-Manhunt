package dev.manhunt;

import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;

import java.util.List;

import static dev.manhunt.Setting.*;

/** A seat keeps the same equipment and purchase timers across deaths and chunk unloads. */
final class BotLoadout {
    private static final List<String> MODS = List.of("light_extended_mag_1", "grip_vertical_military",
            "sight_t2", "muzzle_silencer_knight_qd");
    private final Match game;
    private final Match.Seat seat;
    private ItemStack weapon;
    private int blocks, nextUpgrade, nextFlask;
    private boolean needsBlocks, upgraded;

    BotLoadout(Match game, Match.Seat seat, ItemStack starter) {
        this.game = game;
        this.seat = seat;
        weapon = starter;
        blocks = game.rules.get(BLOCKS);
        nextUpgrade = game.lead + (game.rules.get(START) < 100 ? 30 : 10);
    }

    ItemStack gun() { return weapon; }

    // An unsuccessful attempt to build requests supplies. Unused blocks do not cost CP.
    int blocks() {
        if (blocks == 0) needsBlocks = true;
        return blocks;
    }

    void useBlock() {
        if (blocks > 0) blocks--;
    }

    private int price(String key) {
        return game.rules.prices(Catalog.get(key).cost());
    }

    void tick(HuntBot bot, BotGun gun, boolean fighting, boolean sheltered) {
        if (bot.tickCount % 10 != 0 || !game.playing(seat) || !bot.isAlive()
                || bot.getMainHandItem() != weapon || gun.reloading()) return;
        if (gun.empty()) {
            resupply(bot, gun);
            return;
        }
        if (!game.rules.enabled(BOT_SHOP)) return;
        if (needsBlocks && game.rules.enabled(BOT_BRIDGE) && seat.cp >= price("blocks")) {
            var stack = Shop.make(bot, Catalog.get("blocks"));
            if (!stack.isEmpty()) {
                blocks = stack.getCount();
                needsBlocks = false;
                seat.cp -= price("blocks");
                return;
            }
        }
        if (game.now >= nextFlask && bot.onGround() && bot.getOffhandItem().isEmpty()) {
            float fraction = bot.getHealth() / bot.getMaxHealth();
            if (fraction <= .70 && (!fighting || sheltered || fraction <= .35)) {
                if (splash(bot, gun, "heal")) return;
            } else if (!game.pursuing(seat) && fighting && !sheltered && fraction > .70
                    && game.now >= game.lead + 30 && seat.cp >= price("speed") + price("heal")
                    && splash(bot, gun, "speed")) return;
        }
        if (!game.live() || fighting || game.primaryLocked() || game.now < nextUpgrade
                || game.now - seat.lastHit < 4 || !bot.getOffhandItem().isEmpty()) return;
        nextUpgrade = game.now + 5;
        String current = Arsenal.heldGun(weapon);
        if (current.isEmpty() || (!upgraded && replace(bot, current))) return;
        // Keep enough money for one compatible pack and an emergency heal before accessorizing.
        var ammo = ArmsMarket.ammo(Arsenal.ammoFor(current));
        if (ammo == null) return;
        int budget = seat.cp - price(ammo.key()) - price("heal");
        for (String key : MODS) {
            if (budget >= price(key) && ArmsMarket.attachment(key).guns().contains(current)
                    && install(bot, key)) return;
        }
    }

    private void resupply(HuntBot bot, BotGun gun) {
        String id = Arsenal.ammoFor(Arsenal.heldGun(weapon));
        if (ArmsMarket.ammo(id) == null) return;
        boolean buy = seat.cp >= price(id);
        if (!buy && seat.rescueAt > game.now) return;
        ItemStack rounds = buy ? Shop.make(bot, Catalog.get(id)) : Arsenal.rescueAmmo(id, game.rules.get(RESCUE_AMMO));
        if (rounds.isEmpty()) return;
        gun.resupply(rounds.getCount());
        if (gun.empty()) return;
        if (buy) seat.cp -= price(id);
        else seat.rescueAt = game.now + game.rules.get(RESCUE);
    }

    /** One primary upgrade per round. Retire the old gun and keep only same-caliber loose rounds. */
    private boolean replace(HuntBot bot, String current) {
        String key = switch (current) {
            case "glock_17" -> "hk_mp5a5";
            case "m1911" -> "ump45";
            case "hk_mp5a5" -> "p90";
            case "m4a1" -> "m249";
            case "ak47" -> "rpk";
            default -> "";
        };
        var next = ArmsMarket.gun(key);
        if (next == null || seat.cp < price(key) + price(next.ammo()) + price("heal")
                || !next.ammo().equals(Arsenal.ammoFor(key))) return false;
        ItemStack replacement = Shop.make(bot, Catalog.get(key));
        if (replacement.isEmpty() || !(replacement.getItem() instanceof IGun gun)) return false;
        IGun old = (IGun)weapon.getItem();
        int reserve = old.useDummyAmmo(weapon) ? old.getDummyAmmoAmount(weapon) : game.rules.get(AMMO);
        // Even zero must be explicit or BotGun will grant the starting reserve again.
        gun.setDummyAmmoAmount(replacement, next.ammo().equals(Arsenal.ammoFor(current)) ? reserve : 0);
        equip(bot, replacement, key);
        upgraded = true;
        return true;
    }

    private boolean install(HuntBot bot, String key) {
        IGun gun = (IGun)weapon.getItem();
        if (gun.hasAttachmentLock(weapon)) return false;
        ItemStack part = Shop.make(bot, Catalog.get(key));
        if (part.isEmpty() || !(part.getItem() instanceof IAttachment mod)) return false;
        var slot = mod.getType(part);
        if (!gun.allowAttachmentType(weapon, slot) || !gun.allowAttachment(weapon, part)
                || !DefaultAssets.isEmptyAttachmentId(gun.getAttachmentId(weapon, slot))) return false;
        ItemStack changed = weapon.copy();
        gun.installAttachment(bot.registryAccess(), changed, part);
        if (!mod.getAttachmentId(part).equals(gun.getAttachmentId(changed, slot))) return false;
        equip(bot, changed, key);
        return true;
    }

    private void equip(HuntBot bot, ItemStack stack, String key) {
        // A new stack makes BotGun draw again and rebuild TaCZ's attachment cache.
        bot.setItemSlot(EquipmentSlot.MAINHAND, stack);
        weapon = stack;
        seat.cp -= price(key);
    }

    private boolean splash(HuntBot bot, BotGun gun, String key) {
        if (seat.cp < price(key) || !bot.level().getEntitiesOfClass(LivingEntity.class,
                bot.getBoundingBox().inflate(4), e -> {
                    var other = game.seats.get(e.getUUID());
                    return game.playing(other) && other.runner() != seat.runner();
                }).isEmpty()) return false;
        ItemStack stack = Shop.make(bot, Catalog.get(key));
        if (stack.isEmpty()) return false;
        ThrownPotion potion = new ThrownPotion(bot.level(), bot);
        potion.setItem(stack);
        potion.setDeltaMovement(0, -1, 0);
        if (!bot.level().addFreshEntity(potion)) return false;
        bot.fired(potion);
        bot.swing(InteractionHand.OFF_HAND);
        bot.level().playSound(null, bot.blockPosition(), SoundEvents.SPLASH_POTION_THROW, SoundSource.HOSTILE, .5F, 1F);
        seat.cp -= price(key);
        nextFlask = game.now + (key.equals("heal") ? 15 : 30);
        gun.pause(8);
        return true;
    }
}
