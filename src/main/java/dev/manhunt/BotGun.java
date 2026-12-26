package dev.manhunt;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

/** Server-side trigger control. TaCZ owns the projectiles, ammunition, draw and reload timers. */
final class BotGun {
    private record Skill(int reaction, int burst, int interval, int pause, double spreadDegrees) {}
    private static final Skill[] SKILLS = {
            new Skill(22, 2, 4, 24, 2.1),
            new Skill(14, 3, 3, 18, 1.2),
            new Skill(8, 4, 2, 12, 0.6)
    };

    private final Mob owner;
    private final Skill skill;
    private final int startingReserve;
    private ItemStack drawn = ItemStack.EMPTY;
    private int targetId = -1, shots, nextShot, nextReload, lastContact;

    BotGun(Mob owner, int skill, int reserve) {
        this.owner = owner;
        this.skill = SKILLS[skill];
        this.startingReserve = reserve;
    }

    private static int loaded(IGun gun, ItemStack stack) {
        return gun.getCurrentAmmoCount(stack) + (gun.hasBulletInBarrel(stack) ? 1 : 0);
    }

    boolean reloading() {
        var state = IGunOperator.fromLivingEntity(owner).getDataHolder();
        return state.reloadStateType.isReloading() || state.isBolting;
    }

    boolean needsReload() {
        ItemStack stack = owner.getMainHandItem();
        return stack.getItem() instanceof IGun gun && loaded(gun, stack) <= 3
                && (gun.useDummyAmmo(stack) ? gun.getDummyAmmoAmount(stack) : startingReserve) > 0;
    }

    void pause(int ticks) {
        nextShot = Math.max(nextShot, owner.tickCount + ticks);
    }

    boolean empty() {
        ItemStack stack = owner.getMainHandItem();
        return stack.getItem() instanceof IGun gun && loaded(gun, stack) == 0
                && (gun.useDummyAmmo(stack) ? gun.getDummyAmmoAmount(stack) : startingReserve) == 0;
    }

    /** Supply only the reserve. The next reload still takes the full gun-pack duration. */
    void resupply(int rounds) {
        ItemStack stack = owner.getMainHandItem();
        if (rounds > 0 && empty() && stack.getItem() instanceof IGun gun)
            gun.setDummyAmmoAmount(stack, rounds);
    }

    /** The caller only supplies live, visible opponents in range, or null while out of contact. */
    void tick(LivingEntity target) {
        ItemStack stack = owner.getMainHandItem();
        IGunOperator operator = IGunOperator.fromLivingEntity(owner);
        if (!(stack.getItem() instanceof IGun gun)) {
            if (!drawn.isEmpty()) {
                operator.initialData();
                drawn = ItemStack.EMPTY;
                owner.setAggressive(false);
                targetId = -1;
            }
            return;
        }
        if (drawn != stack) {
            // TaCZ's finite reserve stays on the stack across tool swaps and retained loadouts.
            if (!gun.useDummyAmmo(stack)) gun.setDummyAmmoAmount(stack, startingReserve);
            operator.draw(owner::getMainHandItem);
            drawn = stack;
            targetId = -1;
            shots = 0;
            nextReload = 0;
        }

        int now = owner.tickCount;
        if (target == null) {
            targetId = -1;
        } else {
            lastContact = now;
            owner.getLookControl().setLookAt(target.getX(), target.getY(0.58), target.getZ(), 35, 25);
            if (targetId != target.getId()) {
                targetId = target.getId();
                shots = 0;
                nextShot = Math.max(nextShot, now + skill.reaction + owner.getRandom().nextInt(5));
            }
        }
        int ready = loaded(gun, stack);
        var state = operator.getDataHolder();
        boolean aiming = target != null && ready > 0 && !state.reloadStateType.isReloading();
        if (state.isAiming != aiming) operator.aim(aiming);
        if (owner.isAggressive() != aiming) owner.setAggressive(aiming);
        if (state.reloadStateType.isReloading() || state.isBolting) return;

        // Top up during a lull, never interrupt the last few shots of a firefight.
        if ((ready == 0 || (ready <= 3 && now - lastContact >= 30))
                && now >= nextReload && gun.getDummyAmmoAmount(stack) > 0) {
            operator.reload();
            nextReload = now + 10;
            shots = 0;
            return;
        }
        if (!aiming || now < nextShot) return;

        // Aim at the torso from TaCZ's projectile origin. Add angular error before native spread.
        double dx = target.getX() - owner.getX(), dz = target.getZ() - owner.getZ();
        double dy = target.getY(0.58) - (owner.getEyeY() - 0.1);
        float pitch = (float) (-Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)))
                + owner.getRandom().nextGaussian() * skill.spreadDegrees * 0.65);
        float yaw = (float) (Math.toDegrees(Math.atan2(-dx, dz))
                + owner.getRandom().nextGaussian() * skill.spreadDegrees);
        switch (operator.shoot(() -> pitch, () -> yaw)) {
            case SUCCESS -> {
                if (++shots == skill.burst) {
                    shots = 0;
                    nextShot = now + skill.pause + owner.getRandom().nextInt(5);
                } else nextShot = now + skill.interval;
            }
            case NEED_BOLT -> operator.bolt();
            case NOT_DRAW -> drawn = ItemStack.EMPTY;
            case COOL_DOWN, IS_DRAWING, IS_SPRINTING -> nextShot = now + 1;
            default -> nextShot = now + 5;
        }
    }
}
