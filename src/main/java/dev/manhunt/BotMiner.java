package dev.manhunt;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

/** Only exposed coal and iron qualify. A canceled attempt changes neither the block nor the wallet. */
final class BotMiner {
    private final HuntBot bot;
    private final Match game;
    private final Match.Seat seat;
    private final ServerLevel level;
    private BlockPos ore;
    private BlockState original;
    private int nextScan, deadline, progress;

    BotMiner(HuntBot bot, Match game, Match.Seat seat) {
        this.bot = bot;
        this.game = game;
        this.seat = seat;
        level = (ServerLevel)bot.level();
    }

    private int price(BlockState state) {
        if (state.is(Blocks.COAL_ORE) || state.is(Blocks.DEEPSLATE_COAL_ORE)) return Catalog.get("coal").cost();
        if (state.is(Blocks.IRON_ORE) || state.is(Blocks.DEEPSLATE_IRON_ORE)) return Catalog.get("iron").cost();
        return 0;
    }

    private boolean accessible(BlockPos pos) {
        if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                || bot.blockPosition().below().equals(pos)) return false;
        int radius = level.getServer().getSpawnProtectionRadius();
        if (radius > 0 && level.getServer().isDedicatedServer()) {
            BlockPos spawn = level.getSharedSpawnPos();
            if (Math.abs(pos.getX() - spawn.getX()) <= radius && Math.abs(pos.getZ() - spawn.getZ()) <= radius)
                return false;
        }
        var hit = level.clip(new ClipContext(bot.getEyePosition(), Vec3.atCenterOf(pos),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bot));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos);
    }

    private boolean allowed(BlockPos pos, BlockState state) {
        return level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                && EventHooks.canEntityGrief(level, bot) && state.canEntityDestroy(level, pos, bot)
                && game.sellable(seat, price(state), 1) > 0;
    }

    private void search() {
        nextScan = bot.tickCount + 24 + bot.getRandom().nextInt(12);
        if (!level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                || game.sellable(seat, Catalog.get("coal").cost(), 1) == 0) return;
        double best = 36.01;
        for (BlockPos pos : BlockPos.withinManhattan(bot.blockPosition(), 6, 2, 6)) {
            double d = pos.distToCenterSqr(bot.position());
            if (d >= best || !level.hasChunkAt(pos)) continue;
            var state = level.getBlockState(pos);
            if (price(state) == 0 || !accessible(pos) || !allowed(pos, state)) continue;
            best = d;
            ore = pos.immutable();
            original = state;
        }
        deadline = bot.tickCount + 120;
    }

    boolean work() {
        if (!game.rules.enabled(Setting.BOT_MINING)) return false;
        if (ore == null && bot.tickCount >= nextScan) search();
        if (ore == null || bot.tickCount > deadline || !accessible(ore)
                || level.getBlockState(ore) != original) return false;
        Vec3 center = Vec3.atCenterOf(ore);
        if (bot.getEyePosition().distanceToSqr(center) > 3.8 * 3.8) {
            if (progress > 0) return false;
            if (bot.getNavigation().isDone() && !bot.getNavigation().moveTo(center.x, center.y, center.z, .95))
                return false;
            return true;
        }
        bot.getNavigation().stop();
        bot.getLookControl().setLookAt(center.x, center.y, center.z);
        if (progress == 0) bot.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.STONE_PICKAXE));
        if (progress % 6 == 0) bot.swing(InteractionHand.OFF_HAND);
        if (progress % 4 == 0) level.destroyBlockProgress(bot.getId(), ore, progress / 4);
        if (++progress < 40) return true;
        int value = price(original);
        if (allowed(ore, original) && EventHooks.onEntityDestroyBlock(bot, ore, original)
                && level.getBlockState(ore) == original && level.destroyBlock(ore, false, bot))
            seat.sales += game.credit(seat, value);
        cancel();
        nextScan = bot.tickCount + 80;
        return true;
    }

    void cancel() {
        if (ore == null) return;
        nextScan = bot.tickCount + 100;
        if (progress > 0) {
            level.destroyBlockProgress(bot.getId(), ore, -1);
            bot.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        }
        progress = 0;
        ore = null;
        original = null;
    }
}
