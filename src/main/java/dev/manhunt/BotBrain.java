package dev.manhunt;

import dev.manhunt.Match.Seat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;

import java.util.function.Function;
import java.util.function.BiFunction;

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
    private final BotLoadout loadout;
    private final BotTerrain terrain;
    private final BotCover cover;
    private final boolean pursuing;
    private final int range;
    private LivingEntity target;
    private Vec3 lastSeen, workGoal;
    private int forgetAt, moveAt, scanAt, evadeUntil, nextFlank;
    private float lastHealth;
    private int side;

    BotBrain(HuntBot bot, Match game, Seat self, Function<Seat, LivingEntity> actor, BlockPos home, BotLoadout kit) {
        this.bot = bot;
        this.game = game;
        this.self = self;
        this.actor = actor;
        this.home = home;
        int skill = game.rules.get(BOT_SKILL);
        range = 32 + 6 * skill;
        gun = new BotGun(bot, skill, game.rules.get(AMMO));
        miner = new BotMiner(bot, game, self);
        loadout = kit;
        terrain = new BotTerrain(bot, game, kit);
        cover = new BotCover(bot);
        pursuing = game.pursuing(self);
        lastHealth = bot.getHealth();
        side = bot.getRandom().nextBoolean() ? 1 : -1;
    }

    void close() {
        miner.cancel();
        terrain.cancel();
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

    void tick(BiFunction<Seat, BlockPos, BlockPos> signal) {
        int now = bot.tickCount;
        boolean hit = bot.getHealth() < lastHealth;
        lastHealth = bot.getHealth();
        if (hit) {
            evadeUntil = now + 36;
            moveAt = now;
        }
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

        boolean weak = bot.getHealth() < bot.getMaxHealth() * .36;
        boolean reload = gun.empty() || gun.reloading() || gun.needsReload();
        boolean pressured = reload || weak || now < evadeUntil;
        if (lastSeen != null) miner.cancel();
        boolean takingCover = cover.take(lastSeen, pressured, weak || reload, gun.reloading());
        loadout.tick(bot, gun, lastSeen != null, cover.sheltered());
        if (takingCover) {
            terrain.cancel();
            gun.tick(clearShot() ? target : null);
            moveAt = now;
            return;
        }
        if (terrain.busy()) {
            if (!pressured && terrain.work(workGoal)) {
                gun.tick(null);
                moveAt = now;
                return;
            }
            terrain.cancel();
        }
        if (lastSeen == null && miner.work()) {
            gun.tick(null);
            moveAt = now;
            return;
        }
        miner.cancel();
        gun.tick(clearShot() ? target : null);
        if (now < moveAt) return;
        moveAt = now + 12 + bot.getRandom().nextInt(6);
        if (lastSeen != null) {
            maneuver(weak || reload);
            return;
        }
        BlockPos fix = signal.apply(self, bot.blockPosition());
        if (fix != null) {
            // Pings do not disclose elevation. Follow a short leg along the surface.
            Vec3 direction = new Vec3(fix.getX() + .5 - bot.getX(), 0, fix.getZ() + .5 - bot.getZ());
            if (pursuing && direction.length() > 4) {
                Vec3 next = bot.position().add(direction.normalize().scale(Math.min(24, direction.length())));
                if (approach(next)) return;
            } else if (!pursuing && direction.length() < 25 &&
                    walk(DefaultRandomPos.getPosAway(bot, 12, 5, bot.position().add(direction)), 1.12)) return;
        }
        if (!bot.getNavigation().isDone()) return;
        // Patrol near spawn instead of running out of the simulation during a head start.
        double radius = pursuing ? 28 : 44;
        Vec3 center = Vec3.atCenterOf(home);
        Vec3 patrol = bot.distanceToSqr(center) > radius * radius
                ? DefaultRandomPos.getPosTowards(bot, 12, 5, center, Math.PI / 3)
                : DefaultRandomPos.getPos(bot, 12, 5);
        walk(patrol, pursuing ? .86 : 1.03);
    }

    /** Don't fire into cover or spray through a teammate to reach a visible enemy. */
    private boolean clearShot() {
        if (target == null) return false;
        Vec3 muzzle = bot.getEyePosition().add(0, -.1, 0);
        Vec3 chest = target.position().add(0, target.getBbHeight() * .58, 0);
        if (!BotCover.clear(bot, muzzle, chest)) return false;
        for (Seat teammate : game.seats.values()) {
            if (teammate == self || teammate.runner() != self.runner() || !game.playing(teammate)) continue;
            var other = actor.apply(teammate);
            if (other != null && other.level() == bot.level()
                    && other.getBoundingBox().inflate(.14).clip(muzzle, chest).isPresent()) return false;
        }
        return true;
    }

    private void maneuver(boolean retreat) {
        double distance = bot.distanceToSqr(lastSeen);
        if (retreat || !pursuing && distance < 26 * 26) {
            Vec3 away = bot.position().subtract(lastSeen).multiply(1, 0, 1).normalize();
            BlockPos fallback = BotCover.floor(bot, bot.position().add(away.scale(7)));
            if (fallback != null && walk(Vec3.atBottomCenterOf(fallback), 1.25)) return;
            if (walk(DefaultRandomPos.getPosAway(bot, 12, 5, lastSeen), 1.2)) return;
        } else if (pursuing && (target == null || distance > 15 * 15)) {
            if (approach(lastSeen)) return;
        }
        // Alternate flanks instead of choosing a new random heading every tick.
        if (bot.tickCount >= nextFlank) {
            side = -side;
            nextFlank = bot.tickCount + 23 + bot.getRandom().nextInt(18);
        }
        Vec3 toward = lastSeen.subtract(bot.position()).multiply(1, 0, 1).normalize();
        for (int dir : new int[]{side, -side}) {
            Vec3 offset = new Vec3(-toward.z, 0, toward.x).scale(dir * 3.6);
            Vec3 proposed = bot.position().add(offset).add(toward.scale(distance < 36 ? -3 : .6));
            BlockPos floor = BotCover.floor(bot, proposed);
            if (floor == null) continue;
            Vec3 point = Vec3.atBottomCenterOf(floor);
            if (BotCover.clear(bot, point.add(0, 1.55, 0), lastSeen.add(0, 1, 0)) && walk(point, 1.02)) {
                side = dir;
                return;
            }
        }
        bot.getNavigation().stop();
    }

    private boolean approach(Vec3 goal) {
        if (!bot.level().hasChunkAt(BlockPos.containing(goal))) return false;
        var navigation = bot.getNavigation();
        var path = navigation.createPath(BlockPos.containing(goal), 1);
        // Prefer walking around a wall to damaging it. Use a partial path to get within tool reach.
        if (path != null && path.canReach() && path.getNodeCount() <= bot.position().distanceTo(goal) * 1.9 + 6)
            return navigation.moveTo(path, 1.2);
        if (terrain.work(goal)) {
            workGoal = goal;
            return true;
        }
        return path != null && !path.isDone() && navigation.moveTo(path, 1.18);
    }

    private boolean walk(Vec3 pos, double speed) {
        return pos != null && bot.level().hasChunkAt(BlockPos.containing(pos))
                && bot.getNavigation().moveTo(pos.x, pos.y, pos.z, speed);
    }

}
