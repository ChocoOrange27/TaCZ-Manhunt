package dev.manhunt;

import dev.manhunt.Match.Seat;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

import java.util.*;
import java.util.function.Function;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import static dev.manhunt.Setting.*;

/** Owns the temporary entities, not the score. Match remains the only authority on lives and CP. */
final class BotSquad {
    private final Match game;
    private final Function<Seat, LivingEntity> actor;
    private final Map<Seat, Unit> units = new LinkedHashMap<>();
    private ServerLevel level;
    private BlockPos origin;

    private static final class Unit {
        final BotLoadout loadout;
        BlockPos point;
        float hp;
        int nextRally;
        boolean knockedOut;
        BotBrain brain;

        Unit(BotLoadout loadout, BlockPos point, int hp) {
            this.loadout = loadout;
            this.point = point;
            this.hp = hp;
        }
    }

    BotSquad(Match game, Function<Seat, LivingEntity> actor) {
        this.game = game;
        this.actor = actor;
    }

    HuntBot get(Seat s) {
        Unit unit = units.get(s);
        return unit == null || unit.brain == null ? null : unit.brain.bot;
    }

    BlockPos location(Seat s) {
        Unit unit = units.get(s);
        return unit == null ? null : unit.point;
    }

    void begin(ServerLevel level, BlockPos origin, Map<UUID, BlockPos> positions, Map<UUID, List<ItemStack>> kits) {
        this.level = level;
        this.origin = origin;
        for (Seat s : game.seats.values()) {
            if (!s.bot) continue;
            Unit unit = new Unit(new BotLoadout(game, s, kits.get(s.id).getFirst()),
                    positions.getOrDefault(s.id, origin), game.rules.get(HEALTH));
            units.put(s, unit);
            if (game.playing(s)) deploy(s, unit);
        }
    }

    private void deploy(Seat seat, Unit unit) {
        if (!level.hasChunkAt(unit.point)) return;
        HuntBot bot = Objects.requireNonNull(HuntBot.TYPE.get().create(level));
        bot.setUUID(seat.id);
        bot.runner(seat.runner());
        bot.setCustomName(Component.literal(seat.name).withStyle(seat.runner() ? ChatFormatting.AQUA : ChatFormatting.GOLD));
        bot.getAttribute(Attributes.MAX_HEALTH).setBaseValue(game.rules.get(HEALTH));
        bot.setHealth(unit.hp);
        bot.moveTo(unit.point.getX() + .5, unit.point.getY() + .1, unit.point.getZ() + .5,
                seat.runner() ? 0 : 180, 0);
        bot.setItemSlot(EquipmentSlot.MAINHAND, unit.loadout.gun());
        bot.setDropChance(EquipmentSlot.MAINHAND, 0);
        if (!level.addFreshEntity(bot)) throw new IllegalStateException("Cannot spawn " + seat.name);
        unit.brain = new BotBrain(bot, game, seat, actor, origin, unit.loadout);
    }

    void knockout(Seat seat) {
        units.get(seat).knockedOut = true;
        remove(seat);
    }

    private void remove(Seat seat) {
        Unit unit = units.get(seat);
        if (unit == null || unit.brain == null) return;
        unit.brain.close();
        unit.brain = null;
    }

    void clear() {
        units.keySet().forEach(this::remove);
        units.clear();
        level = null;
        origin = null;
    }

    void tick(BiFunction<Seat, BlockPos, BlockPos> signal) {
        for (var entry : units.entrySet()) {
            Unit unit = entry.getValue();
            if (unit.brain == null || !game.playing(entry.getKey())) continue;
            HuntBot bot = unit.brain.bot;
            if (!bot.isAlive() || !level.isPositionEntityTicking(bot.blockPosition())) continue;
            unit.point = bot.blockPosition();
            unit.hp = bot.getHealth();
            unit.brain.tick(signal);
        }
    }

    // No chunk tickets. A stranded hunter may re-enter the simulation from the outskirts
    // of an actual published signal, never from the runner's private live coordinates.
    private void rally(Seat seat, Unit unit, BiFunction<Seat, BlockPos, BlockPos> signal) {
        if (!game.pursuing(seat) || !game.rules.enabled(REINFORCE) || game.now < unit.nextRally
                || game.now - seat.lastHit < 12 || game.now - game.lead < 10) return;
        BlockPos fix = signal.apply(seat, unit.point);
        if (fix == null || Math.hypot(fix.getX() - unit.point.getX(), fix.getZ() - unit.point.getZ()) < 96) return;
        if (level.players().stream().anyMatch(p -> !p.isSpectator() && p.blockPosition().closerThan(unit.point, 96)))
            return;
        unit.nextRally = game.now + 6;
        double a = Math.atan2(unit.point.getZ() - fix.getZ(), unit.point.getX() - fix.getX());
        for (int i = 0; i < 5; i++, a += 1.25) {
            BlockPos center = fix.offset((int)(68 * Math.cos(a)), 0, (int)(68 * Math.sin(a)));
            BlockPos pos = PlayerState.safeSpot(level, center, 6);
            if (pos == null || !level.isPositionEntityTicking(pos) || level.players().stream()
                    .anyMatch(p -> !p.isSpectator() && p.blockPosition().closerThan(pos, 52))) continue;
            unit.nextRally = game.now + 45;
            unit.point = pos;
            if (unit.brain != null) {
                unit.brain.bot.getNavigation().stop();
                unit.brain.bot.teleportTo(pos.getX() + .5, pos.getY() + .1, pos.getZ() + .5);
            }
            return;
        }
    }

    void second(Supplier<BlockPos> reinforcement, BiFunction<Seat, BlockPos, BlockPos> signal) {
        for (var entry : units.entrySet()) {
            Seat s = entry.getKey();
            Unit unit = entry.getValue();
            if (!game.playing(s)) continue;
            HuntBot bot = get(s);
            if (bot != null && bot.isRemoved()) {
                // noSave entities disappear on chunk unload. Recreate only when that area is loaded.
                remove(s);
                bot = null;
            }
            if (unit.knockedOut) {
                unit.knockedOut = false;
                unit.hp = game.rules.get(HEALTH);
                unit.point = game.pursuing(s) && game.rules.enabled(REINFORCE) ? reinforcement.get()
                        : Objects.requireNonNullElse(PlayerState.safeSpot(level, origin, 12), origin);
            } else rally(s, unit, signal);
            if (bot == null) {
                deploy(s, unit);
            } else if (game.now - s.lastHit >= game.rules.get(REST) && game.rules.get(REGEN) > 0
                    && bot.getHealth() < bot.getMaxHealth()) {
                bot.heal(game.rules.get(REGEN));
            }
        }
    }
}
