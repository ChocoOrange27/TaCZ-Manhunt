package dev.manhunt;

import java.util.Optional;
import java.util.UUID;

import net.minecraft.ChatFormatting;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.LodestoneTracker;

/** A vanilla compass with a server-assigned owner. Ordinary lodestone compasses have no such tag. */
final class Tracker {
    private static final String OWNER = "taczmanhunt:tracker_owner";
    // A missing component points at spawn. An existing component with no target spins instead.
    private static final LodestoneTracker NO_SIGNAL = new LodestoneTracker(Optional.empty(), false);

    private Tracker() {}

    private static UUID owner(ItemStack item) {
        if (item.isEmpty() || !item.is(Items.COMPASS)) return null;
        var data = item.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(OWNER)) return null;
        var tag = data.copyTag();
        return tag.hasUUID(OWNER) ? tag.getUUID(OWNER) : null;
    }

    static boolean isTracker(ItemStack item) {
        return owner(item) != null;
    }

    static boolean ownedBy(ServerPlayer hunter, ItemStack item) {
        return hunter.getUUID().equals(owner(item));
    }

    private static ItemStack find(ServerPlayer hunter) {
        Inventory inv = hunter.getInventory();
        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            ItemStack item = inv.getItem(slot);
            if (ownedBy(hunter, item)) return item;
        }
        ItemStack cursor = hunter.containerMenu.getCarried();
        return ownedBy(hunter, cursor) ? cursor : ItemStack.EMPTY;
    }

    static boolean issue(ServerPlayer hunter) {
        if (!find(hunter).isEmpty()) return true;
        Inventory inv = hunter.getInventory();
        int slot = hunter.getOffhandItem().isEmpty() ? Inventory.SLOT_OFFHAND : inv.getFreeSlot();
        if (slot < 0) return false;
        ItemStack item = new ItemStack(Items.COMPASS);
        CustomData.update(DataComponents.CUSTOM_DATA, item, tag -> tag.putUUID(OWNER, hunter.getUUID()));
        item.set(DataComponents.MAX_STACK_SIZE, 1);
        update(item, hunter, null, null);
        inv.setItem(slot, item);
        sync(hunter);
        return true;
    }

    static void aim(ServerPlayer hunter, ServerPlayer runner, GlobalPos position) {
        ItemStack item = find(hunter);
        if (!item.isEmpty() && update(item, hunter, runner, position)) sync(hunter);
    }

    private static boolean update(ItemStack item, ServerPlayer hunter, ServerPlayer runner, GlobalPos position) {
        boolean zh = hunter.clientInformation().language().startsWith("zh");
        boolean signal = position != null && position.dimension().equals(hunter.level().dimension())
                && runner != null && runner != hunter && runner.isAlive() && !runner.isSpectator()
                && runner.level() == hunter.level();
        String name = zh ? "追踪指南针" : "Tracker";
        if (runner != null) name += " · " + runner.getGameProfile().getName();
        if (!signal) name += zh ? " · 无信号" : " · No signal";
        Component label = Component.literal(name).withStyle(signal ? ChatFormatting.AQUA : ChatFormatting.GRAY);
        LodestoneTracker target = NO_SIGNAL;
        if (signal) {
            // Disable the vanilla POI check, since the moving target isn't a physical lodestone.
            target = new LodestoneTracker(Optional.of(position), false);
        }
        if (target.equals(item.get(DataComponents.LODESTONE_TRACKER))
                && label.equals(item.get(DataComponents.CUSTOM_NAME))) return false;
        item.set(DataComponents.LODESTONE_TRACKER, target);
        item.set(DataComponents.CUSTOM_NAME, label);
        return true;
    }

    static void remove(ServerPlayer hunter) {
        Inventory inv = hunter.getInventory();
        boolean changed = false;
        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            if (ownedBy(hunter, inv.getItem(slot))) {
                inv.setItem(slot, ItemStack.EMPTY);
                changed = true;
            }
        }
        if (ownedBy(hunter, hunter.containerMenu.getCarried())) {
            hunter.containerMenu.setCarried(ItemStack.EMPTY);
            changed = true;
        }
        if (changed) sync(hunter);
    }

    private static void sync(ServerPlayer hunter) {
        hunter.getInventory().setChanged();
        hunter.inventoryMenu.broadcastChanges();
        if (hunter.containerMenu != hunter.inventoryMenu) hunter.containerMenu.broadcastChanges();
    }
}
