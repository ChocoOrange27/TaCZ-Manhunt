package dev.manhunt;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;
import java.util.HashSet;
import java.util.Set;

/** Short-lived match actor. It cannot be summoned, saved, leashed or taken through a portal. */
public final class HuntBot extends PathfinderMob {
    private static final DeferredRegister<EntityType<?>> TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, "taczmanhunt");
    public static final Supplier<EntityType<HuntBot>> TYPE = TYPES.register("bot", () ->
            EntityType.Builder.<HuntBot>of(HuntBot::new, MobCategory.MISC)
                    .sized(0.6F, 1.8F).eyeHeight(1.62F).clientTrackingRange(8).updateInterval(2)
                    .noSave().noSummon().build("taczmanhunt:bot"));
    private static final EntityDataAccessor<Boolean> RUNNER =
            SynchedEntityData.defineId(HuntBot.class, EntityDataSerializers.BOOLEAN);
    private final Set<Entity> shots = new HashSet<>();

    void fired(Entity bullet) {
        shots.removeIf(Entity::isRemoved);
        shots.add(bullet);
    }

    void retire() {
        // A bullet must not lose the bot's team attribution or hit a restored player.
        for (Entity shot : shots) if (!shot.isRemoved()) shot.discard();
        shots.clear();
        if (!isRemoved()) discard();
    }

    static void register(IEventBus bus) {
        TYPES.register(bus);
        bus.addListener(HuntBot::attributes);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(TYPE.get(), createMobAttributes().add(Attributes.MOVEMENT_SPEED, 0.30)
                .add(Attributes.FOLLOW_RANGE, 40).add(Attributes.MAX_HEALTH, 100).build());
    }

    private HuntBot(EntityType<? extends HuntBot> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setCanPickUpLoot(false);
        getNavigation().setCanFloat(true);
    }

    @Override protected void registerGoals() { goalSelector.addGoal(0, new FloatGoal(this)); }
    @Override public int getMaxFallDistance() { return 2; }
    @Override public boolean canUsePortal(boolean passenger) { return false; }
    @Override public boolean canBeLeashed() { return false; }
    @Override protected boolean canRide(Entity vehicle) { return false; }

    @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(RUNNER, false);
    }
    void runner(boolean runner) { entityData.set(RUNNER, runner); }
    public boolean runner() { return entityData.get(RUNNER); }
}
