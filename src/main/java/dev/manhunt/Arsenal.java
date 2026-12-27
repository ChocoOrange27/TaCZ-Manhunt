package dev.manhunt;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IAmmoBox;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.AttachmentItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import com.tacz.guns.util.DefaultGunAttachments;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Server-side bridge to TaCZ. Resolve the current gun pack at use time, including after a reload. */
public final class Arsenal {
    private Arsenal() {}

    public static String starter(String kit) {
        return switch (kit) {
            case "scout" -> "hk_mp5a5";
            case "support" -> "ak47";
            default -> "m4a1";
        };
    }

    public static String starter(String kit, Match.Rules rules) {
        return switch (rules.get(Setting.LOADOUT)) {
            case 1 -> "glock_17";
            case 2 -> "m1911";
            case 3 -> "m4a1";
            case 4 -> "hk_mp5a5";
            case 5 -> "ak47";
            default -> starter(kit);
        };
    }

    private static ResourceLocation key(String id) {
        return id == null || id.isBlank() ? null : ResourceLocation.tryBuild("tacz", id);
    }

    public static ItemStack gun(ServerPlayer player, String id) {
        return gun((LivingEntity) player, id);
    }

    static ItemStack gun(LivingEntity buyer, String id) {
        var key = key(id);
        if (key == null) return ItemStack.EMPTY;
        var index = TimelessAPI.getCommonGunIndex(key).orElse(null);
        if (index == null) return ItemStack.EMPTY;
        var data = index.getGunData();
        if (data.getFireModeSet().isEmpty() || TimelessAPI.getCommonAmmoIndex(data.getAmmoId()).isEmpty()) {
            return ItemStack.EMPTY;
        }
        // Match an empty reload in survival. Closed/manual actions move one round into the chamber.
        boolean chambered = data.getBolt() != Bolt.OPEN_BOLT;
        return GunItemBuilder.create()
                .setId(key)
                .setFireMode(data.getFireModeSet().getFirst())
                .setAmmoCount(data.getAmmoAmount() - (chambered ? 1 : 0))
                .setAmmoInBarrel(chambered)
                .putAllVirtualAttachment(DefaultGunAttachments.defaults(key))
                .build(buyer.registryAccess());
    }

    /** Reject invalid or oversized purchases instead of silently clamping the order. */
    public static ItemStack ammo(String id, int count) {
        var key = key(id);
        if (key == null || count < 1) return ItemStack.EMPTY;
        var index = TimelessAPI.getCommonAmmoIndex(key).orElse(null);
        if (index == null || count > index.getStackSize()) return ItemStack.EMPTY;
        return AmmoItemBuilder.create().setId(key).setCount(count).build();
    }

    /** Heavy sniper rounds have a smaller emergency allowance for both players and bots. */
    static ItemStack rescueAmmo(String id, int rounds) {
        return ammo(id, "338".equals(id) || "50bmg".equals(id) ? Math.min(5, rounds) : rounds);
    }

    public static ItemStack attachment(String id) {
        var key = key(id);
        if (key == null || TimelessAPI.getCommonAttachmentIndex(key).isEmpty()) return ItemStack.EMPTY;
        return AttachmentItemBuilder.create().setId(key).build();
    }

    public static String ammoFor(String gunId) {
        var key = key(gunId);
        if (key == null) return "";
        return TimelessAPI.getCommonGunIndex(key)
                .map(index -> index.getGunData().getAmmoId())
                .filter(ammo -> ammo.getNamespace().equals("tacz"))
                .map(ResourceLocation::getPath)
                .orElse("");
    }

    public static String heldGun(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof IGun gun)) return "";
        var id = gun.getGunId(stack);
        return id.getNamespace().equals("tacz") && TimelessAPI.getCommonGunIndex(id).isPresent()
                ? id.getPath() : "";
    }

    /** Check loose rounds, boxes and all loaded guns of this caliber, including the off hand. */
    public static boolean hasAmmo(ServerPlayer player, String ammoId) {
        var id = key(ammoId);
        if (id == null) return false;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) continue;
            if (stack.getItem() instanceof IAmmo ammo && id.equals(ammo.getAmmoId(stack))) return true;
            if (stack.getItem() instanceof IAmmoBox box && (box.isAllTypeCreative(stack)
                    || (id.equals(box.getAmmoId(stack)) && box.getAmmoCount(stack) > 0))) return true;
            if (stack.getItem() instanceof IGun gun
                    && (gun.hasBulletInBarrel(stack) || gun.getCurrentAmmoCount(stack) > 0
                    || (gun.useDummyAmmo(stack) && gun.getDummyAmmoAmount(stack) > 0))
                    && TimelessAPI.getCommonGunIndex(gun.getGunId(stack))
                            .map(index -> id.equals(index.getGunData().getAmmoId())).orElse(false)) return true;
        }
        return false;
    }
}
