package dev.manhunt;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Store the return inventory in the same player save as the temporary inventory.
 * If the process stops, the next login restores the original without replaying a round. */
final class PlayerState {
    static final String BACKUP = "taczmanhunt:before_round";
    private static final ResourceLocation HP = ResourceLocation.fromNamespaceAndPath("taczmanhunt", "round_hp");
    private static final ResourceLocation SPEED = ResourceLocation.fromNamespaceAndPath("taczmanhunt", "pursuit");

    static boolean boosted(ServerPlayer p) {
        return p.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(SPEED);
    }

    static void boost(ServerPlayer p, double multiplier) {
        boolean enabled = multiplier > 0;
        if (boosted(p) == enabled) return;
        var speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (enabled) speed.addTransientModifier(new AttributeModifier(SPEED, multiplier, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        else speed.removeModifier(SPEED);
    }

    static List<ItemStack> equipment(ServerPlayer p, String kit, Match.Rules rules) {
        String id = Arsenal.starter(kit, rules);
        List<ItemStack> gear = new ArrayList<>();
        gear.add(Arsenal.gun(p, id));
        // Keep the first magazine on the hotbar. Further stacks go behind the tools.
        int ammo = rules.get(Setting.AMMO);
        if (ammo > 0) gear.add(Arsenal.ammo(Arsenal.ammoFor(id), Math.min(60, ammo)));
        gear.add(new ItemStack(Items.STONE_PICKAXE));
        gear.add(new ItemStack(Items.STONE_AXE));
        int steaks = rules.get(Setting.STEAK);
        if (steaks > 0) gear.add(new ItemStack(Items.COOKED_BEEF, steaks));
        int blocks = rules.get(Setting.BLOCKS);
        if (blocks > 0) gear.add(new ItemStack(Items.COBBLESTONE, blocks));
        gear.add(new ItemStack(Items.TORCH, 12));
        gear.add(new ItemStack(Items.CRAFTING_TABLE));
        if (rules.get(Setting.LOADOUT) == 0 && rules.enabled(Setting.BONUS_KIT)) gear.add(new ItemStack(switch (kit) {
            case "scout" -> Items.ENDER_PEARL;
            case "support" -> Items.GOLDEN_APPLE;
            default -> Items.WATER_BUCKET;
        }));
        for (int remaining = ammo - 60; remaining > 0; remaining -= 60)
            gear.add(Arsenal.ammo(Arsenal.ammoFor(id), Math.min(60, remaining)));
        return gear;
    }

    static void save(ServerPlayer p) {
        if (p.getPersistentData().contains(BACKUP)) throw new IllegalStateException("Unrestored inventory");
        p.closeContainer();
        p.stopRiding();
        p.stopUsingItem();
        CompoundTag tag = new CompoundTag();
        tag.put("items", p.getInventory().save(new ListTag()));
        tag.put("ender", p.getEnderChestInventory().createTag(p.registryAccess()));
        tag.putInt("slot", p.getInventory().selected);
        tag.putInt("mode", p.gameMode.getGameModeForPlayer().getId());
        tag.putFloat("hp", p.getHealth());
        tag.putFloat("absorb", p.getAbsorptionAmount());
        tag.putInt("level", p.experienceLevel);
        tag.putInt("total", p.totalExperience);
        tag.putFloat("xp", p.experienceProgress);
        tag.putString("dim", p.level().dimension().location().toString());
        tag.putDouble("x", p.getX());
        tag.putDouble("y", p.getY());
        tag.putDouble("z", p.getZ());
        tag.putFloat("yaw", p.getYRot());
        tag.putFloat("pitch", p.getXRot());
        p.getFoodData().addAdditionalSaveData(tag);
        ListTag effects = new ListTag();
        p.getActiveEffects().forEach(effect -> effects.add(effect.save()));
        tag.put("effects", effects);
        p.getPersistentData().put(BACKUP, tag);
    }

    private static void clear(ServerPlayer p) {
        p.stopUsingItem();
        p.stopRiding();
        p.closeContainer();
        p.setCamera(p);
        p.removeAllEffects();
        p.clearFire();
        p.setTicksFrozen(0);
        p.setAirSupply(p.getMaxAirSupply());
        p.setAbsorptionAmount(0);
        p.getInventory().clearContent();
        p.getEnderChestInventory().clearContent();
        p.setDeltaMovement(0, 0, 0);
        p.resetFallDistance();
    }

    static void dropGear(ServerPlayer p) {
        p.stopUsingItem();
        Tracker.remove(p);
        p.closeContainer();
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (Tracker.isTracker(item) || EnchantmentHelper.has(item, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP))
                inv.setItem(i, ItemStack.EMPTY);
        }
        inv.dropAll();
        p.inventoryMenu.broadcastChanges();
    }

    static void rearm(ServerPlayer p, String kit, Match.Rules rules) {
        String id = Arsenal.starter(kit, rules);
        Shop.insert(p, Arsenal.gun(p, id));
        int ammo = Math.min(30, rules.get(Setting.AMMO));
        int food = Math.min(2, rules.get(Setting.STEAK));
        if (ammo > 0) Shop.insert(p, Arsenal.ammo(Arsenal.ammoFor(id), ammo));
        if (food > 0) Shop.insert(p, new ItemStack(Items.COOKED_BEEF, food));
        p.getInventory().selected = 0;
        p.connection.send(new ClientboundSetCarriedItemPacket(0));
        p.inventoryMenu.broadcastChanges();
    }

    static void begin(ServerPlayer p, List<ItemStack> kit, BlockPos origin, boolean deployNow, int hp) {
        clear(p);
        p.setGameMode(GameType.SURVIVAL);
        p.getInventory().selected = 0;
        p.connection.send(new ClientboundSetCarriedItemPacket(0));
        for (int i = 0; i < kit.size(); i++) p.getInventory().setItem(i, kit.get(i));
        p.inventoryMenu.broadcastChanges();
        p.experienceLevel = p.totalExperience = 0;
        p.experienceProgress = 0;
        p.connection.send(new ClientboundSetExperiencePacket(0, 0, 0));
        applyHealth(p, hp);
        deploy(p, origin);
        if (!deployNow) bench(p, origin);
    }

    static void applyHealth(ServerPlayer p, int hp) {
        var max = p.getAttribute(Attributes.MAX_HEALTH);
        max.removeModifier(HP);
        max.addTransientModifier(new AttributeModifier(HP, hp - max.getBaseValue(), AttributeModifier.Operation.ADD_VALUE));
    }

    static void bench(ServerPlayer p, BlockPos origin) {
        boost(p, 0);
        p.stopUsingItem();
        p.stopRiding();
        p.closeContainer();
        p.clearFire();
        p.removeAllEffects();
        p.setHealth(p.getMaxHealth());
        p.setGameMode(GameType.SPECTATOR);
        anchor(p, origin);
    }

    static void anchor(ServerPlayer p, BlockPos origin) {
        if (p.getCamera() != p) p.setCamera(p);
        if (p.level() != p.server.overworld() || !p.blockPosition().closerThan(origin, 4))
            p.teleportTo(p.server.overworld(), origin.getX()+.5, origin.getY()+1, origin.getZ()+.5, p.getYRot(), 0);
    }

    static void deploy(ServerPlayer p, BlockPos pos) {
        deploy(p, p.server.overworld(), Vec3.atBottomCenterOf(pos).add(0, .1, 0), p.getYRot());
    }

    // Knockouts bypass vanilla death. Resolve the current bed only when the wait ends,
    // so moving or obstructing the bed during the countdown is respected.
    static boolean deployAtBed(ServerPlayer p) {
        BlockPos spawn = p.getRespawnPosition();
        if (spawn == null) return false;
        ServerLevel level = p.server.getLevel(p.getRespawnDimension());
        if (level == null || !level.getWorldBorder().isWithinBounds(spawn)
                || !(level.getBlockState(spawn).getBlock() instanceof BedBlock)) return false;
        DimensionTransition target = p.findRespawnPositionAndUseSpawnBlock(false, DimensionTransition.DO_NOTHING);
        if (target.missingRespawnBlock() || target.newLevel() != level
                || !level.getWorldBorder().isWithinBounds(BlockPos.containing(target.pos()))) return false;
        deploy(p, level, target.pos(), target.yRot());
        return true;
    }

    private static void deploy(ServerPlayer p, ServerLevel level, Vec3 feet, float yaw) {
        p.setCamera(p);
        p.teleportTo(level, feet.x, feet.y, feet.z, yaw, 0);
        p.setGameMode(GameType.SURVIVAL);
        p.setDeltaMovement(0, 0, 0);
        p.resetFallDistance();
        p.clearFire();
        p.setHealth(p.getMaxHealth());
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(5);
    }

    /** Stay in generated terrain. Reject damaging surfaces, fluids and low ceilings. */
    static BlockPos safeSpot(ServerLevel level, BlockPos at, int radius) {
        for (int i = 0; i < 32; i++) {
            double angle = i * 2.4;
            int d = i == 0 ? 0 : 2 + (i * (radius - 2) / 32);
            int x = at.getX() + (int) Math.round(Math.cos(angle) * d);
            int z = at.getZ() + (int) Math.round(Math.sin(angle) * d);
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            BlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
            if (pos.getY() <= level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight() - 1
                    || !level.getWorldBorder().isWithinBounds(pos) || !level.isEmptyBlock(pos)
                    || !level.isEmptyBlock(pos.above())) continue;
            var below = level.getBlockState(pos.below());
            if (below.isSolidRender(level, pos.below()) && !below.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK))
                return pos;
        }
        return null;
    }

    static void restore(ServerPlayer p) {
        if (!p.getPersistentData().contains(BACKUP, Tag.TAG_COMPOUND)) return;
        CompoundTag t = p.getPersistentData().getCompound(BACKUP);
        if (!t.contains("items", Tag.TAG_LIST) || !t.contains("ender", Tag.TAG_LIST) ||
                !t.contains("hp", Tag.TAG_FLOAT) || ResourceLocation.tryParse(t.getString("dim")) == null)
            throw new IllegalStateException("Invalid return snapshot for " + p.getUUID());
        clear(p);
        p.getAttribute(Attributes.MAX_HEALTH).removeModifier(HP);
        boost(p, 0);
        p.setGameMode(GameType.byId(t.getInt("mode")));
        p.getInventory().load(t.getList("items", Tag.TAG_COMPOUND));
        p.getInventory().selected = t.getInt("slot");
        p.connection.send(new ClientboundSetCarriedItemPacket(p.getInventory().selected));
        p.getEnderChestInventory().fromTag(t.getList("ender", Tag.TAG_COMPOUND), p.registryAccess());
        p.getFoodData().readAdditionalSaveData(t);
        for (Tag e : t.getList("effects", Tag.TAG_COMPOUND)) {
            var effect = MobEffectInstance.load((CompoundTag)e);
            if (effect != null) p.addEffect(effect);
        }
        p.setHealth(Math.max(1, t.getFloat("hp")));
        p.setAbsorptionAmount(t.getFloat("absorb"));
        p.experienceLevel = t.getInt("level");
        p.totalExperience = t.getInt("total");
        p.experienceProgress = t.getFloat("xp");
        p.connection.send(new ClientboundSetExperiencePacket(p.experienceProgress, p.totalExperience, p.experienceLevel));
        var level = p.server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.getString("dim"))));
        if (level != null) p.teleportTo(level, t.getDouble("x"), t.getDouble("y"), t.getDouble("z"),
                t.getFloat("yaw"), t.getFloat("pitch"));
        p.inventoryMenu.broadcastChanges();
        p.getPersistentData().remove(BACKUP);
    }
}
