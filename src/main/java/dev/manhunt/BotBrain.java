package dev.manhunt;

import dev.manhunt.Match.Seat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;

import java.util.function.Function;

import static dev.manhunt.Setting.*;

/** One decision loop per active bot. Vanilla navigation owns collisions, steps and path costs. */
final class BotBrain {
    final HuntBot bot;
    private final Match game;
    private final Seat self;
    private final Function<Seat, LivingEntity> actor;
    private final BlockPos home;
    private final BotGun gun;
    private final BotMiner miner;
    private final int range;
    private LivingEntity target;
    private Vec3 lastSeen;
    private int forgetAt, moveAt, scanAt;

    BotBrain(HuntBot bot, Match game, Seat self, Function<Seat, LivingEntity> actor, BlockPos home) {
        this.bot = bot;
        this.game = game;
        this.self = self;
        this.actor = actor;
        this.home = home;
        int skill = game.rules.get(BOT_SKILL);
        range = 32 + 6 * skill;
        gun = new BotGun(bot, skill, game.rules.get(AMMO));
        miner = new BotMiner(bot, game, self);
    }

    void close() {
        miner.cancel();
        bot.retire();
    }

    private boolean visible(LivingEntity other) {
        return other != null && other.isAlive() && other.level() == bot.level() && !other.isSpectator()
                && !other.isInvisible() && !bot.hasEffect(MobEffects.BLINDNESS)
                && bot.distanceToSqr(other) <= range * range && bot.hasLineOfSight(other)
                && game.playing(game.seats.get(other.getUUID()));
    }

    private LivingEntity acquire() {
        LivingEntity best = null;
        double distance = Double.MAX_VALUE;
        for (Seat s : game.seats.values()) {
            if (s.runner() == self.runner() || !game.playing(s)) continue;
            LivingEntity other = actor.apply(s);
            if (!visible(other)) continue;
            double d = bot.distanceToSqr(other);
            if (d < distance) { best = other; distance = d; }
        }
        return best;
    }

    void tick(Function<BlockPos, BlockPos> signal) {
        int now = bot.tickCount;
        if (target != null && !visible(target)) {
            target = null;
            moveAt = now;
        }
        if (target == null && now >= scanAt) {
            scanAt = now + 5;
            target = acquire();
            if (target != null) moveAt = now;
        }
        if (target != null) {
            lastSeen = target.position();
            forgetAt = now + 100;
        } else if (now >= forgetAt || lastSeen != null && bot.distanceToSqr(lastSeen) < 3) {
            lastSeen = null;
        }

        if (gun.empty() && now % 10 == 0) resupply();
        if (lastSeen == null && miner.work()) {
            gun.tick(null);
            moveAt = now;
            return;
        }
        miner.cancel();
        gun.tick(target);
        if (now < moveAt) return;
        moveAt = now + 12 + bot.getRandom().nextInt(6);
        if (lastSeen != null) {
            maneuver();
            return;
        }
        BlockPos fix = self.runner() ? null : signal.apply(bot.blockPosition());
        if (fix != null && Math.hypot(bot.getX() - fix.getX(), bot.getZ() - fix.getZ()) > 5) {
            // Pings do not disclose elevation. Follow a short leg along the surface.
            Vec3 direction = new Vec3(fix.getX() + .5 - bot.getX(), 0, fix.getZ() + .5 - bot.getZ());
            Vec3 next = bot.position().add(direction.normalize().scale(Math.min(18, direction.length())));
            if (walk(next, 1.22)) return;
        }
        if (!bot.getNavigation().isDone()) return;
        // Patrol near spawn instead of running out of the simulation during a head start.
        double radius = self.runner() ? 44 : 28;
        Vec3 center = Vec3.atCenterOf(home);
        Vec3 patrol = bot.distanceToSqr(center) > radius * radius
                ? DefaultRandomPos.getPosTowards(bot, 12, 5, center, Math.PI / 3)
                : DefaultRandomPos.getPos(bot, 12, 5);
        walk(patrol, self.runner() ? 1.03 : .86);
    }

    private void maneuver() {
        double distance = bot.distanceToSqr(lastSeen);
        boolean retreat = self.runner() || gun.empty() || bot.getHealth() < bot.getMaxHealth() * .24;
        if (retreat && distance < 28 * 28) {
            if (walk(DefaultRandomPos.getPosAway(bot, 12, 5, lastSeen), 1.18)) return;
        } else if (!self.runner() && (target == null || distance > 15 * 15)) {
            if (walk(lastSeen, 1.18)) return;
        }
        // Reposition between bursts. A close pursuer leaves room for the other side to react.
        if (distance < 5 * 5 && walk(DefaultRandomPos.getPosAway(bot, 6, 3, lastSeen), .92)) return;
        if (bot.getRandom().nextBoolean() && walk(DefaultRandomPos.getPos(bot, 4, 2), .83)) return;
        bot.getNavigation().stop();
    }

    private boolean walk(Vec3 pos, double speed) {
        return pos != null && bot.level().hasChunkAt(BlockPos.containing(pos))
                && bot.getNavigation().moveTo(pos.x, pos.y, pos.z, speed);
    }

    private void resupply() {
        Catalog.Entry ammo = Catalog.get(Arsenal.ammoFor(Arsenal.starter(self.kit, game.rules)));
        if (ammo != null && self.cp >= game.rules.prices(ammo.cost())) {
            self.cp -= game.rules.prices(ammo.cost());
            gun.resupply(ammo.count());
        } else if (self.rescueAt <= game.now) {
            self.rescueAt = game.now + game.rules.get(RESCUE);
            gun.resupply(game.rules.get(RESCUE_AMMO));
        }
    }
}
