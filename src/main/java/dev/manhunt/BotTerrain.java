package dev.manhunt;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** A short, interruptible construction job after ordinary navigation failed. Server thread only. */
final class BotTerrain {
    private static final int LOOK_AHEAD = 5, MAX_GAP = 3, BUDGET = 8;
    private final HuntBot bot;
    private final ServerLevel level;
    private final Match game;
    private final BotLoadout kit;
    private final ArrayDeque<Edit> queue = new ArrayDeque<>();
    private Direction forward;
    private int nextAttempt, expires, spent, resetAt, progress;
    private ItemStack tool = ItemStack.EMPTY;

    // For construction the face points away from the support. Digging has no support face.
    private record Edit(BlockPos stand, BlockPos pos, BlockState before, Direction face) {
        boolean dig() { return face == null; }
    }

    BotTerrain(HuntBot bot, Match game, BotLoadout kit) {
        this.bot = bot;
        this.game = game;
        this.kit = kit;
        level = (ServerLevel)bot.level();
    }

    private static boolean natural(BlockState state) {
        return state.is(Blocks.STONE) || state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK)
                || state.is(Blocks.COARSE_DIRT) || state.is(Blocks.ANDESITE) || state.is(Blocks.DIORITE)
                || state.is(Blocks.GRANITE) || state.is(Blocks.TUFF) || state.is(Blocks.DEEPSLATE);
    }

    /** Vanilla saves don't record who placed stone or dirt. Remember observed placements for this
     * level's lifetime, including before a match. At capacity fail closed instead of evicting builds. */
    @EventBusSubscriber(modid = "taczmanhunt")
    public static final class Builds {
        private static final int LIMIT = 16384;
        private static final Map<ServerLevel, Set<BlockPos>> placed = new WeakHashMap<>();

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void placed(BlockEvent.EntityPlaceEvent event) {
            if (!(event.getLevel() instanceof ServerLevel world) || !(event.getEntity() instanceof Player)) return;
            if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
                for (var snapshot : multi.getReplacedBlockSnapshots()) remember(world, snapshot);
            } else remember(world, event.getBlockSnapshot());
        }

        private static void remember(ServerLevel world, BlockSnapshot snapshot) {
            if (!natural(snapshot.getCurrentState())) return;
            Set<BlockPos> known = placed.computeIfAbsent(world, k -> new HashSet<>());
            if (known.size() < LIMIT) known.add(snapshot.getPos().immutable());
        }

        @SubscribeEvent
        public static void unload(LevelEvent.Unload event) {
            if (event.getLevel() instanceof ServerLevel world) placed.remove(world);
        }

        static boolean protectedAt(ServerLevel world, BlockPos pos) {
            var known = placed.get(world);
            return known != null && (known.size() >= LIMIT || known.contains(pos));
        }
    }

    private boolean editable(BlockPos p) {
        if (level.isOutsideBuildHeight(p) || !level.getWorldBorder().isWithinBounds(p)) return false;
        int radius = level.getServer().getSpawnProtectionRadius();
        if (!level.getServer().isDedicatedServer() || radius <= 0) return true;
        BlockPos spawn = level.getSharedSpawnPos();
        return Math.abs(p.getX() - spawn.getX()) > radius || Math.abs(p.getZ() - spawn.getZ()) > radius;
    }

    private boolean clear(BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.isAir() || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS)
                || state.is(Blocks.FERN);
    }

    private boolean floor(BlockPos pos) {
        var state = level.getBlockState(pos);
        return natural(state) || state.is(Blocks.BEDROCK) || state.is(Blocks.COBBLESTONE);
    }

    private boolean walkable(BlockPos feet) {
        return level.getWorldBorder().isWithinBounds(feet) && floor(feet.below()) && clear(feet) && clear(feet.above());
    }

    private boolean diggable(BlockPos pos) {
        var state = level.getBlockState(pos);
        if (!editable(pos) || !natural(state) || state.hasBlockEntity() || Builds.protectedAt(level, pos)
                || !state.canEntityDestroy(level, pos, bot)) return false;
        // Leave nearby containers, redstone, attached decorations, fluids and falling blocks alone.
        for (var side : Direction.values()) {
            BlockPos adjacent = pos.relative(side);
            if (!clear(adjacent) && !natural(level.getBlockState(adjacent))) return false;
            if (Builds.protectedAt(level, adjacent)) return false;
        }
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(pos.above()),
                e -> !e.isSpectator()).isEmpty();
    }

    private void plan(Vec3 goal) {
        BlockPos here = bot.blockPosition();
        double dx = goal.x - bot.getX(), dz = goal.z - bot.getZ();
        forward = Math.abs(dx) > Math.abs(dz) ? (dx < 0 ? Direction.WEST : Direction.EAST)
                : (dz < 0 ? Direction.NORTH : Direction.SOUTH);
        int range = Math.min(LOOK_AHEAD, (int)Math.round(Math.max(Math.abs(dx), Math.abs(dz))));
        for (int i = 1; i <= range; i++) {
            BlockPos feet = here.relative(forward, i);
            if (walkable(feet)) continue;
            BlockPos stand = feet.relative(forward.getOpposite());
            if (!walkable(stand)) return;
            if (clear(feet) && clear(feet.above())) {
                if (game.rules.enabled(Setting.BOT_BRIDGE)) bridge(stand);
                return;
            }
            boolean dig = game.rules.enabled(Setting.BOT_DIG);
            // A two-block rise needs one intermediate step and space for the jump.
            if (game.rules.enabled(Setting.BOT_BRIDGE) && (!dig || goal.y >= feet.getY() + 1.5)
                    && floor(feet) && floor(feet.above()) && clear(feet.above(2)) && clear(feet.above(3))
                    && level.isEmptyBlock(stand) && clear(stand.above(2)) && editable(stand)) {
                BlockPos approach = stand.relative(forward.getOpposite());
                if (walkable(approach) && kit.blocks() > 0) {
                    queue.add(new Edit(approach, stand, level.getBlockState(stand), Direction.UP));
                    return;
                }
            }
            if (!dig || !floor(feet.below()) || clear(feet.above()) || !diggable(feet.above())) return;
            // Preflight the whole passage. Never open a window and leave an unbreakable lower block.
            boolean lower = !clear(feet);
            if (lower && (!diggable(feet) || spent + 2 > BUDGET)) return;
            queue.add(new Edit(stand, feet.above(), level.getBlockState(feet.above()), null));
            if (lower) queue.add(new Edit(stand, feet, level.getBlockState(feet), null));
            return;
        }
    }

    private void bridge(BlockPos bank) {
        // Require an actual landing and enough supplies before placing the first block.
        for (int i = 1; i <= MAX_GAP + 1; i++) {
            BlockPos feet = bank.relative(forward, i);
            if (walkable(feet)) {
                int width = i - 1;
                if (width + spent > BUDGET || kit.blocks() < width) return;
                for (int j = 1; j <= width; j++) {
                    BlockPos pos = bank.relative(forward, j).below();
                    queue.add(new Edit(bank.relative(forward, j - 1), pos, level.getBlockState(pos), forward));
                }
                return;
            }
            if (!editable(feet.below()) || !level.isEmptyBlock(feet.below()) || !clear(feet)
                    || !clear(feet.above()) || !level.isEmptyBlock(feet.below(2))) return;
        }
    }

    boolean busy() { return !queue.isEmpty(); }

    boolean work(Vec3 goal) {
        int now = bot.tickCount;
        if (!busy() && now < nextAttempt) return false;
        if (goal == null || !bot.isAlive() || !bot.onGround() || !game.active()
                || !level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return abort();
        // Includes all lookahead, landing and neighbor probes, as well as each short ray cast.
        int x = bot.getBlockX(), z = bot.getBlockZ(), radius = LOOK_AHEAD + MAX_GAP + 1;
        if (!level.hasChunksAt(x - radius, z - radius, x + radius, z + radius)) return abort();
        if (!busy()) {
            if (now >= resetAt) { spent = 0; resetAt = now + 400; }
            nextAttempt = now + 8;
            if (spent >= BUDGET || !EventHooks.canEntityGrief(level, bot)) return false;
            plan(goal);
            if (!busy()) return false;
            expires = now + 140;
        }
        Edit job = queue.getFirst();
        BlockPos pos = job.pos();
        if (now > expires || bot.getBlockY() != job.stand().getY() || !pos.closerThan(bot.blockPosition(), 7)
                || !walkable(job.stand()) || !editable(pos) || level.getBlockState(pos) != job.before()
                || !game.rules.enabled(job.dig() ? Setting.BOT_DIG : Setting.BOT_BRIDGE)) return abort();
        bot.getNavigation().stop();
        Vec3 approach = Vec3.atBottomCenterOf(job.stand());
        if (bot.position().distanceToSqr(approach) > .24) {
            if (progress > 0) return abort();
            bot.getMoveControl().setWantedPosition(approach.x, approach.y, approach.z, .83);
            return true;
        }
        Vec3 aim = Vec3.atCenterOf(pos);
        var hit = level.clip(new ClipContext(bot.getEyePosition(), aim, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, bot));
        if (job.dig() ? !hit.getBlockPos().equals(pos) || hit.getType() != HitResult.Type.BLOCK
                : hit.getType() != HitResult.Type.MISS) return abort();
        bot.getLookControl().setLookAt(aim.x, aim.y, aim.z);
        if (progress == 0) {
            if (!bot.getOffhandItem().isEmpty()) return abort();
            tool = new ItemStack(job.dig() ? Items.STONE_PICKAXE : Items.COBBLESTONE);
            bot.setItemSlot(EquipmentSlot.OFFHAND, tool);
        }
        if (progress % 6 == 0) bot.swing(InteractionHand.OFF_HAND);
        if (job.dig() && progress % 3 == 0) level.destroyBlockProgress(bot.getId(), pos, progress / 3);
        if (++progress < (job.dig() ? 30 : 12)) return true;
        if (!commit(job)) return abort();
        spent++;
        clearTool();
        queue.removeFirst();
        if (!busy()) nextAttempt = now + 6;
        return true;
    }

    private boolean commit(Edit job) {
        BlockPos pos = job.pos();
        if (!EventHooks.canEntityGrief(level, bot)) return false;
        if (job.dig()) {
            return diggable(pos) && EventHooks.onEntityDestroyBlock(bot, pos, job.before())
                    && level.getBlockState(pos) == job.before() && level.destroyBlock(pos, false, bot);
        }
        var cobble = Blocks.COBBLESTONE.defaultBlockState();
        if (kit.blocks() <= 0 || !floor(pos.relative(job.face().getOpposite()))
                || !level.isUnobstructed(null, net.minecraft.world.phys.shapes.Shapes.block().move(
                        pos.getX(), pos.getY(), pos.getZ()))
                || EventHooks.onBlockPlace(bot, BlockSnapshot.create(level.dimension(), level, pos), job.face())
                || level.getBlockState(pos) != job.before() || !level.setBlock(pos, cobble, Block.UPDATE_ALL))
            return false;
        kit.useBlock();
        level.gameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Context.of(bot, cobble));
        level.playSound(null, pos, SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 1, .9F);
        return true;
    }

    private void clearTool() {
        if (progress > 0 && queue.getFirst().dig()) level.destroyBlockProgress(bot.getId(), queue.getFirst().pos(), -1);
        if (!tool.isEmpty() && bot.getOffhandItem() == tool) bot.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        progress = 0;
        tool = ItemStack.EMPTY;
    }

    private boolean abort() {
        cancel();
        nextAttempt = bot.tickCount + 20;
        return false;
    }

    void cancel() {
        if (!busy()) return;
        clearTool();
        queue.clear();
    }
}
