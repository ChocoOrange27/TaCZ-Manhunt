package dev.manhunt;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;

/** Find cover using only the last observed firing position. No lookups of a hidden opponent. */
final class BotCover {
    private final HuntBot bot;
    private BlockPos destination;
    private int searchAt, stayUntil, travelUntil;
    private record Candidate(BlockPos pos, double cost) {}

    BotCover(HuntBot bot) { this.bot = bot; }

    static boolean clear(HuntBot bot, Vec3 a, Vec3 b) {
        return bot.level().clip(new ClipContext(a, b, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, bot)).getType() == HitResult.Type.MISS;
    }

    private boolean blocked(Vec3 from, Vec3 feet) {
        return !clear(bot, from, feet.add(0, 1.55, 0)) && !clear(bot, from, feet.add(0, .9, 0));
    }

    static BlockPos floor(HuntBot bot, Vec3 pos) {
        var level = bot.level();
        BlockPos center = BlockPos.containing(pos);
        if (!level.hasChunkAt(center) || !level.getWorldBorder().isWithinBounds(center)) return null;
        for (int dy : new int[]{0, 1, -1}) {
            BlockPos p = center.above(dy);
            var base = level.getBlockState(p.below());
            if (!base.isSolidRender(level, p.below()) || base.is(Blocks.MAGMA_BLOCK)
                    || !level.isEmptyBlock(p) || !level.isEmptyBlock(p.above())) continue;
            return p;
        }
        return null;
    }

    boolean sheltered() { return destination != null && stayUntil > bot.tickCount; }

    /** Keep moving to cover even after crossing the edge of the opponent's vision. */
    boolean take(Vec3 threat, boolean pressure, boolean urgent, boolean reloading) {
        int now = bot.tickCount;
        if (threat == null) {
            destination = null;
            return false;
        }
        Vec3 eye = threat.add(0, 1.55, 0);
        if (destination != null) {
            if (bot.position().distanceToSqr(Vec3.atBottomCenterOf(destination)) < 1.55
                    && blocked(eye, bot.position()) && (stayUntil == 0 || now < stayUntil || reloading)) {
                bot.getNavigation().stop();
                if (stayUntil == 0) stayUntil = now + (urgent ? 36 : 18);
                bot.getLookControl().setLookAt(eye.x, eye.y, eye.z);
                return true;
            }
            // Near the corner, a final step often makes the difference between exposed and safe.
            if (now < travelUntil && !bot.getNavigation().isDone()) return true;
            destination = null;
            searchAt = now + 24;
        }
        if (!pressure || now < searchAt || bot.isInWater() || !bot.onGround()) return false;
        searchAt = now + 20 + bot.getRandom().nextInt(8);
        // At most 36 short ray tests per search and three candidate paths.
        var options = new ArrayList<Candidate>();
        double heading = Math.atan2(threat.z - bot.getZ(), threat.x - bot.getX());
        double distance = bot.position().distanceTo(threat);
        for (int ring = 0; ring < 3; ring++) {
            int radius = 2 + ring * 2;
            for (int i = 0; i < 12; i++) {
                double angle = heading + (i + .5 * (ring % 2)) * Math.PI / 6;
                BlockPos feet = floor(bot, bot.position().add(radius * Math.cos(angle), 0, radius * Math.sin(angle)));
                if (feet == null) continue;
                Vec3 to = Vec3.atBottomCenterOf(feet);
                double separation = to.distanceTo(threat);
                if (separation < Math.min(5, distance) || !blocked(eye, to)) continue;
                // Retreat under pressure. Avoid leaning into a corner with no exit.
                double cost = radius + (distance - separation) * (urgent ? .85 : .35);
                if (bot.level().isEmptyBlock(feet.east()) && bot.level().isEmptyBlock(feet.west())) cost -= .5;
                if (bot.level().isEmptyBlock(feet.north()) && bot.level().isEmptyBlock(feet.south())) cost -= .5;
                options.add(new Candidate(feet, cost));
            }
        }
        options.sort(Comparator.comparingDouble(Candidate::cost));
        for (int i = 0; i < Math.min(3, options.size()); i++) {
            BlockPos point = options.get(i).pos();
            var path = bot.getNavigation().createPath(point, 0);
            if (path == null || !path.canReach() || path.getNodeCount() > 12 || !bot.getNavigation().moveTo(path, 1.25))
                continue;
            destination = point;
            stayUntil = 0;
            travelUntil = now + 44;
            return true;
        }
        return false;
    }
}
