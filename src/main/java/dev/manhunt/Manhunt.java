package dev.manhunt;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.entity.EntityKineticBullet;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod("taczmanhunt")
public final class Manhunt {
    public Manhunt(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, RulesConfig.SPEC);
        HuntBot.register(modBus);
        modBus.addListener(Wire::register);
        var events = NeoForge.EVENT_BUS;
        events.addListener(Manhunt::commands);
        events.addListener(Manhunt::login);
        events.addListener(Manhunt::logout);
        events.addListener(Manhunt::dimension);
        events.addListener(Manhunt::copyPlayer);
        events.addListener(Manhunt::tick);
        events.addListener(Manhunt::stop);
        events.addListener(Manhunt::gun);
        events.addListener(Manhunt::projectile);
        events.addListener(Manhunt::compass);
        events.addListener(Manhunt::lodestone);
        events.addListener(Manhunt::toss);
        events.addListener(Manhunt::damage);
        events.addListener(EventPriority.LOWEST, Manhunt::death);
    }

    private static void commands(RegisterCommandsEvent e) {
        var root = Commands.literal("mh")
                .executes(c -> {
                    var p = c.getSource().getPlayerOrException();
                    HuntServer.get(p.server).intent(p, "open");
                    return 1;
                })
                .then(Commands.literal("status").executes(c -> {
                    c.getSource().sendSuccess(() -> Component.literal(HuntServer.get(c.getSource().getServer()).status()), false);
                    return 1;
                }));
        for (String action : new String[]{"start", "stop"}) {
            root.then(Commands.literal(action).requires(src -> src.hasPermission(2)).executes(c -> {
                var src = c.getSource();
                var hunt = HuntServer.get(src.getServer());
                String message = hunt.manage(action, src.getPlayer());
                if (!message.isEmpty()) { src.sendFailure(Component.literal(message)); return 0; }
                src.sendSuccess(() -> Component.literal(hunt.status()), true);
                return 1;
            }));
        }
        root.then(Commands.argument("action", StringArgumentType.greedyString()).executes(c -> {
            var p = c.getSource().getPlayerOrException();
            HuntServer.get(p.server).intent(p, StringArgumentType.getString(c, "action"));
            return 1;
        }));
        e.getDispatcher().register(root);
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) HuntServer.get(p.server).login(p);
    }
    private static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) HuntServer.get(p.server).logout(p);
    }
    private static void dimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) HuntServer.get(p.server).loseFix(p);
    }
    private static void copyPlayer(PlayerEvent.Clone e) {
        if (e.getEntity() instanceof ServerPlayer p && e.getOriginal() instanceof ServerPlayer old)
            HuntServer.get(p.server).copyPlayer(old, p);
    }
    private static void tick(ServerTickEvent.Post e) { HuntServer.get(e.getServer()).tick(); }
    private static void stop(ServerStoppedEvent e) { HuntServer.unload(); }

    private static void projectile(EntityJoinLevelEvent e) {
        if (!e.getLevel().isClientSide() && e.getEntity() instanceof EntityKineticBullet bullet
                && bullet.getOwner() instanceof HuntBot bot) {
            if (bot.isRemoved()) e.setCanceled(true);
            else bot.fired(bullet);
        }
    }

    private static void gun(EntityHurtByGunEvent.Pre e) {
        if (e.getLogicalSide().isClient() || !(e.getHurtEntity() instanceof LivingEntity p)
                || !(p instanceof ServerPlayer || p instanceof HuntBot)) return;
        var game = HuntServer.get(p.getServer());
        if (game.blocked(p, e.getAttacker())) e.setCanceled(true);
        else if (game.inRound(p)) {
            var rules = game.rules();
            if (rules.get(Setting.DAMAGE) != 100)
                e.setBaseAmount(e.getBaseAmount() * (float)rules.factor(Setting.DAMAGE));
            if (e.isHeadShot() && rules.get(Setting.HEADSHOT) != 100)
                e.setHeadshotMultiplier(rules.headshot(e.getHeadshotMultiplier()));
        }
    }

    private static void compass(PlayerInteractEvent.RightClickItem e) {
        if (!Tracker.isTracker(e.getItemStack())) return;
        if (e.getEntity() instanceof ServerPlayer p) HuntServer.get(p.server).cycle(p, e.getItemStack());
        e.setCanceled(true);
        e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
    }

    private static void lodestone(PlayerInteractEvent.RightClickBlock e) {
        if (Tracker.isTracker(e.getItemStack()))
            e.setUseItem(net.neoforged.neoforge.common.util.TriState.FALSE);
    }

    private static void toss(ItemTossEvent e) {
        if (e.getPlayer() instanceof ServerPlayer p && Tracker.ownedBy(p, e.getEntity().getItem())
                && HuntServer.get(p.server).returnTracker(p)) e.setCanceled(true);
    }

    private static void damage(LivingIncomingDamageEvent e) {
        LivingEntity p = e.getEntity();
        if (p.level().isClientSide() || !(p instanceof ServerPlayer || p instanceof HuntBot)) return;
        var game = HuntServer.get(p.getServer());
        if (game.blocked(p, e.getSource().getEntity() instanceof LivingEntity src ? src : null)) e.setCanceled(true);
        else if (e.getAmount() > 0) game.hurt(p);
    }

    private static void death(LivingDeathEvent e) {
        if (e.getEntity().level().isClientSide()) return;
        if (HuntServer.get(e.getEntity().getServer()).death(e.getEntity(),
                e.getSource().getEntity() instanceof LivingEntity src ? src : null)) e.setCanceled(true);
    }
}
