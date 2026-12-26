package dev.verification;

import com.tacz.guns.api.item.IGun;
import dev.manhunt.HuntBot;
import dev.manhunt.Wire;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static dev.manhunt.Setting.*;

/** Five fresh rounds on one disposable flat world. Never calls AI code, assigns paths or moves the bot. */
final class Terrain extends PanelScenario {
    private final ServerLevel world;
    private final Map<BlockPos, BlockState> before = new LinkedHashMap<>();
    private final List<BlockPos> breaks = new ArrayList<>(), placements = new ArrayList<>();
    private HuntBot pursuer;
    private BlockPos obstacle;
    private Vec3 start;
    private double separation;
    private long revision;
    private List<Integer> settings;
    private boolean griefing, onBridge;
    private int randomTicks, since, hidden;

    Terrain(MinecraftServer server, SimulatedHunter unused) {
        super(server, unused);
        world = server.overworld();
        NeoForge.EVENT_BUS.addListener(this::onDig);
        NeoForge.EVENT_BUS.addListener(this::onPlace);
        configure();
        wall(false);
        wall(true);
        bridge();
        shelter();
        retreat();
        after(2, "Restore world rules", () -> {
            world.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(griefing, server);
            world.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(randomTicks, server);
        });
    }

    private void onDig(LivingDestroyBlockEvent event) {
        if (event.getEntity() == pursuer) {
            breaks.add(event.getPos().immutable());
            log("LivingDestroyBlockEvent " + event.getPos() + " " + event.getState());
        }
    }

    private void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (pursuer != null && event.getEntity() == pursuer) {
            placements.add(event.getPos().immutable());
            log("EntityPlaceEvent " + event.getPos());
        }
    }

    private void configure() {
        after(1, "One human, one hunter bot, no other players", () -> {
            check(bot == null && server.getPlayerCount() == 1 && !server.isPublished(), "Unexpected connection");
            griefing = world.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING);
            randomTicks = world.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
            world.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, server);
            var view = view(runner);
            revision = view.revision();
            var v = new ArrayList<>(view.settings());
            v.set(BOTS.ordinal(), 1);
            v.set(BOT_HUNTERS.ordinal(), 1);
            v.set(BOT_RUNNERS.ordinal(), 0);
            v.set(BOT_DIG.ordinal(), 1);
            v.set(BOT_BRIDGE.ordinal(), 1);
            v.set(BOT_SHOP.ordinal(), 0);
            v.set(BOT_MINING.ordinal(), 0);
            v.set(BOT_SKILL.ordinal(), 0);
            v.set(BLOCKS.ordinal(), 2);
            v.set(SIGNALS.ordinal(), 0);
            v.set(COMPASS.ordinal(), 1);
            v.set(LEAD.ordinal(), 0);
            v.set(REGEN.ordinal(), 0);
            v.set(DAMAGE.ordinal(), 10);
            settings = List.copyOf(v);
        });
        ui("Save settings through the host connection", () -> Wire.saveSettings(revision, settings));
        until("Server accepted the terrain rules", () -> view(runner).settings().equals(settings));
        ui("Open the lobby", this::open);
        click("runner");
        until("Solo runner and ready hunter", () -> view(runner).role().equals("runner")
                && view(runner).members().size() == 2);
    }

    private void begin(String name, boolean allowEdits, Runnable setup) {
        after(1, name + " rules", () ->
                world.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(allowEdits, server));
        click("ready");
        click("start");
        until(name + " initial geometry", () -> {
            if (!phase("live")) return false;
            for (var entity : world.getAllEntities()) {
                if (!(entity instanceof HuntBot actor) || !actor.isAlive()) continue;
                check(pursuer == null && !actor.runner(), "Unexpected second bot");
                pursuer = actor;
            }
            check(pursuer != null && Math.abs(pursuer.getX() - runner.getX()) < .5
                    && pursuer.getZ() - runner.getZ() >= 23, "Expected opposing flat spawn lanes");
            start = pursuer.position();
            obstacle = pursuer.blockPosition().north(3);
            since = server.getTickCount();
            breaks.clear();
            placements.clear();
            log(name + " hunter " + start + ", runner " + runner.position());
            setup.run();
            return true;
        });
    }

    private void end() {
        ui("Host stops the trial", () -> Wire.send("stop"));
        until("Bot retired and host restored", () -> phase("end") && pursuer.isRemoved() && runner.getMaxHealth() == 20);
        after(2, "Undo only the fixture's test area", () -> {
            pursuer = null;
            before.forEach((pos, state) -> world.setBlock(pos, state, Block.UPDATE_ALL));
            before.clear();
        });
        ui("Reopen the lobby if needed", this::open);
    }

    private void set(BlockPos pos, Block block) {
        check(world.hasChunk(pos.getX() >> 4, pos.getZ() >> 4), "Unloaded fixture column " + pos);
        before.putIfAbsent(pos, world.getBlockState(pos));
        world.setBlock(pos, block.defaultBlockState(), Block.UPDATE_ALL);
        check(world.getBlockState(pos).is(block), "Could not construct fixture at " + pos);
    }

    private void photo(String file, float pitch) {
        ui("Frame " + file, () -> {
            mc.options.fov().set(44);
            mc.player.setYRot(0);
            mc.player.setXRot(pitch);
        });
        ui("Capture " + file, () -> capture(file));
    }

    private void deadline(int ticks) {
        check(phase("live") && pursuer.isAlive() && server.getTickCount() - since <= ticks,
                "AI timeout at " + pursuer.position() + " HP " + pursuer.getHealth()
                        + ", breaks " + breaks + ", placements " + placements);
    }

    private void wall(boolean allowed) {
        begin(allowed ? "Stone tunnel" : "Protected stone", allowed, () -> {
            for (int x = -40; x <= 40; x++)
                for (int y = 0; y < 3; y++) set(obstacle.offset(x, y, 0), Blocks.STONE);
            check(!runner.hasLineOfSight(pursuer), "Wall did not hide the runner");
        });
        if (!allowed) {
            photo("01-protected", 1);
            after(100, "mobGriefing off, intact wall and no shots through cover", () -> {
                var stack = pursuer.getMainHandItem();
                var gun = (IGun)stack.getItem();
                check(breaks.isEmpty() && placements.isEmpty() && before.keySet().stream()
                        .allMatch(p -> world.getBlockState(p).is(Blocks.STONE)), "Protected wall changed");
                check(!runner.hasLineOfSight(pursuer) && runner.getHealth() == 100
                        && gun.getCurrentAmmoCount(stack) + (gun.hasBulletInBarrel(stack) ? 1 : 0) == 30,
                        "Unexpected visibility or shot through the wall");
            });
        } else {
            until("Bot carved a two-high passage", () -> {
                deadline(280);
                if (breaks.size() < 2) return false;
                BlockPos lower = breaks.get(1);
                check(breaks.size() == 2 && before.containsKey(lower) && lower.getY() == obstacle.getY()
                        && breaks.getFirst().equals(lower.above()) && world.isEmptyBlock(lower)
                        && world.isEmptyBlock(lower.above()) && world.getBlockState(lower.above(2)).is(Blocks.STONE)
                        && placements.isEmpty(), "Unexpected tunnel geometry");
                return true;
            });
            until("Hunter traversed its opening", () -> {
                deadline(330);
                return pursuer.getZ() < obstacle.getZ() - .2 && pursuer.getBlockY() == obstacle.getY()
                        && pursuer.getOffhandItem().isEmpty();
            });
            photo("02-tunnel", 2);
        }
        end();
    }

    private void bridge() {
        begin("Two-block trench", true, () -> {
            for (int x = -40; x <= 40; x++)
                for (int z = -1; z <= 0; z++)
                    for (int depth = 1; depth <= 4; depth++) set(obstacle.offset(x, -depth, z), Blocks.AIR);
        });
        until("Two actor placements formed a contiguous bridge", () -> {
            deadline(280);
            if (placements.size() < 2) return false;
            BlockPos first = placements.getFirst();
            check(placements.size() == 2 && first.getZ() == obstacle.getZ() && first.getY() == obstacle.getY() - 1
                    && placements.get(1).equals(first.north()) && breaks.isEmpty()
                    && placements.stream().allMatch(p -> before.containsKey(p) && world.getBlockState(p).is(Blocks.COBBLESTONE)),
                    "Unexpected bridge geometry");
            return true;
        });
        until("Hunter stepped onto cobble and crossed without falling", () -> {
            deadline(330);
            return onBridge && pursuer.getZ() < obstacle.getZ() - 1.2 && pursuer.getBlockY() == obstacle.getY()
                    && pursuer.getOffhandItem().isEmpty();
        });
        photo("03-bridge", 4);
        end();
    }

    @Override
    public String tick() {
        if (pursuer != null && pursuer.onGround() && placements.contains(pursuer.blockPosition().below()))
            onBridge = true;
        return super.tick();
    }

    private boolean occluded(double height) {
        var hit = world.clip(new ClipContext(runner.getEyePosition(), pursuer.position().add(0, height, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, runner));
        return hit.getType() == HitResult.Type.BLOCK && before.containsKey(hit.getBlockPos());
    }

    private void movementTrace() {
        int ticks = server.getTickCount() - since;
        if (ticks % 3 != 1) return;
        var nav = pursuer.getNavigation();
        log("Damage +" + ticks + " ticks, position " + pursuer.position() + ", ground " + pursuer.onGround()
                + ", occluded " + (occluded(.9) && occluded(1.55)) + ", path "
                + (nav.isDone() ? "stopped" : nav.getTargetPos()));
    }

    private void injure(float damage, Runnable setup) {
        until("Visible hunter advancing before attributed test damage", () -> {
            deadline(90);
            if (!pursuer.onGround() || pursuer.getZ() > start.z - .4) return false;
            check(runner.hasLineOfSight(pursuer), "No visual contact");
            start = pursuer.position();
            separation = pursuer.distanceTo(runner);
            since = server.getTickCount();
            setup.run();
            check(runner.hasLineOfSight(pursuer), "Central sightline blocked");
            check(pursuer.hurt(runner.damageSources().playerAttack(runner), damage)
                    && pursuer.getHealth() == 100 - damage, "Test damage did not apply");
            log("Player-attributed test damage " + damage + ", hunter at " + start + ", range " + separation);
            return true;
        });
    }

    private void shelter() {
        begin("Cover response", true, () -> {});
        injure(12, () -> {
            BlockPos center = BlockPos.containing(start).north();
            for (int side : new int[]{-1, 1})
                for (int width = 2; width <= 3; width++)
                    for (int y = 0; y < 3; y++) set(center.offset(side * width, y, 0), Blocks.STONE);
        });
        until("Lateral movement put both chest and head behind cover for five ticks", () -> {
            deadline(85);
            movementTrace();
            hidden = Math.abs(pursuer.getX() - start.x) > 1.3 && occluded(.9) && occluded(1.55) ? hidden + 1 : 0;
            if (hidden < 5) return false;
            log("Sheltered behind the fixture at " + pursuer.position());
            return true;
        });
        ui("Capture covered position", () -> capture("04-cover"));
        end();
    }

    private void retreat() {
        begin("Low HP in open terrain", true, () -> {});
        injure(72, () -> {});
        until("Uncovered weak hunter withdrew more than 4.5 blocks", () -> {
            deadline(95);
            movementTrace();
            if (pursuer.distanceTo(runner) < separation + 4.5 || !pursuer.onGround()) return false;
            check(runner.hasLineOfSight(pursuer) && pursuer.getHealth() == 28
                    && breaks.isEmpty() && placements.isEmpty(), "Unexpected exit from retreat");
            log("Hunter retreated to " + pursuer.position() + ", range " + pursuer.distanceTo(runner));
            return true;
        });
        photo("05-retreat", 1);
        end();
    }
}
