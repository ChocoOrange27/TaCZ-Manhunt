package dev.manhunt;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

import java.util.*;

import static dev.manhunt.Match.Seat;
import static dev.manhunt.Shop.say;

/** Server-thread coordinator. This class is never loaded from a client tick. */
public final class HuntServer {
    private static HuntServer instance;
    public static HuntServer get(MinecraftServer server) {
        if (instance == null || instance.server != server) instance = new HuntServer(server);
        return instance;
    }
    static void unload() { instance = null; }

    private record Note(String text, int expires) {}
    private record Signal(UUID id, String name, String dimension, int x, int z, int time) {}
    private final MinecraftServer server;
    private final Match game = new Match();
    private final Map<UUID, Note> notes = new HashMap<>();
    private final Map<UUID, Integer> cooldown = new HashMap<>();
    private final Map<UUID, Float> offlineHealth = new HashMap<>();
    private final Set<UUID> benched = new HashSet<>();
    private final Map<UUID, Signal> decoys = new HashMap<>();
    private final Map<UUID, Integer> decoyCooldown = new HashMap<>();
    private final List<Signal> pending = new ArrayList<>();
    private List<Signal> signals = List.of();
    private int sampleAt, publishAt, hp;
    private boolean deployed;
    private BlockPos origin;

    private HuntServer(MinecraftServer server) { this.server = server; }
    private Seat seat(ServerPlayer p) { return game.seats.get(p.getUUID()); }
    boolean inRound(ServerPlayer p) { return game.playing(seat(p)); }
    private ServerPlayer player(Seat s) { return server.getPlayerList().getPlayer(s.id); }
    private boolean admin(ServerPlayer p) {
        return server.isSingleplayerOwner(p.getGameProfile()) || p.createCommandSourceStack().hasPermission(2);
    }

    public View view(ServerPlayer p, boolean open) {
        Seat s = seat(p);
        int now = game.now;
        Note note = notes.get(p.getUUID());
        Signal sig = null;
        if (game.live() && s != null && !s.runner() && !s.eliminated) {
            double best = Double.MAX_VALUE;
            for (Signal q : signals) {
                Seat target = game.seats.get(q.id);
                if (target == null || target.eliminated) continue;
                double score = Math.hypot(p.getX() - q.x, p.getZ() - q.z)
                        + (q.dimension.equals(p.level().dimension().location().toString()) ? 0 : 1e9);
                if (score < best) { best = score; sig = q; }
            }
        }
        var roster = game.seats.values().stream().map(t -> new View.Member(t.name, t.role, t.kit, t.online,
                t.ready, t.eliminated, t.kills, t.deaths)).toList();
        return new View(open, admin(p), game.phase, game.remaining(), game.winner,
                s == null ? "none" : s.role, s == null ? "assault" : s.kit, s != null && s.ready,
                s == null ? 0 : s.cp, s == null ? 0 : s.kills, s == null ? 0 : s.deaths, s == null ? 0 : s.mobs,
                s == null ? 0 : Math.max(0, s.returnAt - now), s == null ? 0 : Math.max(0, s.shieldUntil - now),
                s == null ? 0 : Math.max(0, s.rescueAt - now), Math.max(0, publishAt - now),
                game.active() ? game.rules.duration() : RulesConfig.DURATION.get(),
                game.active() ? game.lead : RulesConfig.LEAD.get(),
                sig == null ? "" : sig.name, sig == null ? "" : sig.dimension,
                sig == null ? 0 : sig.x, sig == null ? 0 : sig.z, sig == null ? 0 : now - sig.time,
                roster, game.active() && s != null ? Shop.offers(p, game, s) : List.of(),
                note != null && note.expires > server.getTickCount() ? note.text : "",
                PlayerState.boosted(p), decoys.containsKey(p.getUUID()));
    }

    private void sync(ServerPlayer p, boolean open) { Wire.sync(p, view(p, open)); }
    private void broadcast(boolean open) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) sync(p, open && seat(p) != null);
    }

    void login(ServerPlayer p) {
        Seat s = seat(p);
        if (s != null) {
            s.online = true;
            s.away = 0;
            s.name = p.getGameProfile().getName();
        }
        if (!game.active()) PlayerState.restore(p);
        else if (s == null || !p.getPersistentData().contains(PlayerState.BACKUP)) {
            if (s != null) s.eliminated = true;
            watch(p);
        } else {
            PlayerState.applyHealth(p, hp);
            p.setHealth(offlineHealth.getOrDefault(s.id, p.getHealth()));
            if (!game.playing(s)) bench(p);
            else p.setGameMode(GameType.SURVIVAL);
        }
        p.sendSystemMessage(Component.literal(say(p, "枪械追杀  ·  按 B 打开面板  /mh", "TaCZ Manhunt  ·  Press B or /mh")));
        sync(p, false);
    }

    void logout(ServerPlayer p) {
        Seat s = seat(p);
        notes.remove(p.getUUID());
        cooldown.remove(p.getUUID());
        if (s == null) return;
        if (game.active()) {
            s.online = false;
            offlineHealth.put(s.id, p.getHealth());
        } else game.seats.remove(s.id);
    }

    void copyPlayer(ServerPlayer old, ServerPlayer p) {
        if (!old.getPersistentData().contains(PlayerState.BACKUP)) return;
        p.getPersistentData().put(PlayerState.BACKUP, old.getPersistentData().getCompound(PlayerState.BACKUP).copy());
        if (game.active() && seat(p) != null) {
            PlayerState.applyHealth(p, hp);
            p.setHealth(Math.max(1, old.getHealth()));
        }
    }

    private void watch(ServerPlayer p) {
        if (!p.getPersistentData().contains(PlayerState.BACKUP)) PlayerState.save(p);
        p.setGameMode(GameType.SPECTATOR);
    }

    private void bench(ServerPlayer p) {
        benched.add(p.getUUID());
        PlayerState.bench(p, origin);
    }

    /** Commands and UI share the same validation and seller accounting. */
    void intent(ServerPlayer p, String action) {
        if (action.length() > 48 || !action.matches("[a-z0-9_]+( [a-z0-9_]+)?")) return;
        int tick = server.getTickCount();
        if (cooldown.getOrDefault(p.getUUID(), -1) > tick) return;
        cooldown.put(p.getUUID(), tick + 2);
        if (action.equals("open")) { sync(p, true); return; }
        String result = act(p, action);
        if (!result.isEmpty()) {
            notes.put(p.getUUID(), new Note(result, tick + 56));
            p.displayClientMessage(Component.literal(result), true);
        } else notes.remove(p.getUUID());
        if (game.active()) sync(p, false);
        else broadcast(false);
    }

    private String act(ServerPlayer p, String action) {
        UUID id = p.getUUID();
        Seat s = seat(p);
        if (action.equals("start") || action.equals("stop")) {
            if (!admin(p)) return say(p, "仅管理员可操作", "Admin only");
            return manage(action, p);
        }
        if (game.active()) {
            if (p.isAlive() && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && game.playing(s)) {
                if (action.equals("rescue")) return Shop.rescue(game, s, p);
                if (action.equals("buy decoy")) return decoy(p, s);
                if (action.startsWith("buy ") || action.startsWith("sell "))
                    return Shop.trade(game, s, p, action.startsWith("sell "), action.substring(action.indexOf(' ') + 1));
            }
            return say(p, "当前阶段不可操作", "Unavailable in this phase");
        }
        if (action.startsWith("join ")) {
            if (!game.join(id, p.getGameProfile().getName(), action.substring(5)))
                return say(p, "队伍已满或阵营无效", "Invalid or full team");
            return "";
        }
        if (s == null) return say(p, "请先选择阵营", "Select a team first");
        if (action.equals("leave")) game.seats.remove(id);
        else if (action.equals("ready")) s.ready = !s.ready;
        else if (Set.of("kit assault", "kit scout", "kit support").contains(action)) {
            s.kit = action.substring(4);
            s.ready = false;
        } else return say(p, "请按 B 使用面板", "Use the B panel");
        return "";
    }

    String status() {
        return "TaCZ Manhunt | " + game.phase + " | " + game.remaining() + "s | " + game.winner + " "
                + game.seats.values().stream().map(s -> s.name + "/" + s.role +
                (s.online ? s.ready ? "✓" : "" : " offline") + " " + s.cp + "CP").toList();
    }

    String manage(String action, ServerPlayer op) {
        if (action.equals("stop") && game.active()) {
            game.finish("draw");
            settle();
            return "";
        }
        if (!action.equals("start") || deployed || !game.canStart())
            return local(op, "请在大厅两方各至少一人，全部准备后开始", "Both teams must join and ready up");
        ServerPlayer first = player(game.seats.values().iterator().next());
        var level = server.overworld();
        BlockPos spawn = level.getSharedSpawnPos();
        level.getChunkAt(spawn);
        origin = PlayerState.safeSpot(level, spawn, 24);
        if (origin == null && first != null && first.level() == level)
            origin = PlayerState.safeSpot(level, first.blockPosition(), 16);
        if (origin == null) return local(op, "找不到安全起点，请设置主世界出生点", "Set a safe overworld spawn");
        Map<UUID, List<ItemStack>> kits = new HashMap<>();
        for (Seat s : game.seats.values()) {
            ServerPlayer p = player(s);
            if (p == null || !p.isAlive() || p.isSleeping() || p.getPersistentData().contains(PlayerState.BACKUP))
                return local(op, "有玩家未就绪", "A player is unavailable");
            var kit = PlayerState.equipment(p, s.kit);
            if (kit.stream().anyMatch(ItemStack::isEmpty)) return local(op, "请核对 TaCZ 默认枪包", "Check the TaCZ default gun pack");
            kits.put(s.id, kit);
        }
        game.start(RulesConfig.read());
        deployed = true;
        hp = RulesConfig.HEALTH.get();
        notes.clear();
        signals = List.of();
        pending.clear();
        sampleAt = Math.max(0, game.lead - game.rules.delay());
        publishAt = sampleAt + game.rules.delay();
        try {
            broadcast(false);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                Seat s = seat(p);
                if (s == null) { watch(p); continue; }
                PlayerState.save(p);
                PlayerState.begin(p, kits.get(s.id), origin, s.runner(), hp);
                if (!s.runner()) benched.add(s.id);
            }
            sample();
            broadcast(false);
        } catch (RuntimeException ex) {
            LogUtils.getLogger().error("Aborting deployment", ex);
            game.finish("draw");
            settle();
            return local(op, "开局失败，请查看服务器日志", "Deployment failed, check log");
        }
        return "";
    }

    private String local(ServerPlayer op, String zh, String en) { return op == null ? zh + " / " + en : say(op, zh, en); }

    private String decoy(ServerPlayer p, Seat s) {
        int cost = RulesConfig.DECOY.get();
        if (!s.runner() || cost == 0 || p.containerMenu != p.inventoryMenu)
            return say(p, "诱饵不可用", "Decoy unavailable");
        if (decoys.containsKey(s.id)) return say(p, "诱饵已部署", "Already armed");
        int wait = decoyCooldown.getOrDefault(s.id, 0) - game.now;
        if (wait > 0) return say(p, "诱饵冷却 ", "Cooldown ") + wait + "s";
        if (s.cp < cost) return say(p, "CP 不足", "Insufficient CP");
        decoys.put(s.id, position(s, p, publishAt - game.rules.delay()));
        decoyCooldown.put(s.id, game.now + 100);
        s.cp -= cost;
        return say(p, "已留下假信号，立即转移", "Decoy placed. Move now!");
    }

    private Signal position(Seat s, ServerPlayer p, int time) {
        return new Signal(s.id, s.name, p.level().dimension().location().toString(),
                Math.floorDiv(p.getBlockX(), 16) * 16 + 8, Math.floorDiv(p.getBlockZ(), 16) * 16 + 8, time);
    }

    private void sample() {
        if (game.now != sampleAt) return;
        pending.clear();
        for (Seat s : game.seats.values()) {
            ServerPlayer p = player(s);
            if (p != null && s.runner() && game.playing(s)) pending.add(position(s, p, game.now));
        }
    }

    private boolean pursuit(Seat s, ServerPlayer p) {
        int distance = RulesConfig.PURSUIT.get();
        if (distance == 0 || s.runner() || !game.live() || game.now - s.lastHit < 10) return false;
        double nearest = signals.stream().filter(q -> q.dimension.equals(p.level().dimension().location().toString())
                        && !game.seats.get(q.id).eliminated)
                .mapToDouble(q -> Math.hypot(p.getX() - q.x, p.getZ() - q.z)).min().orElse(0);
        return nearest > distance;
    }

    private BlockPos reinforcement() {
        // Avoid forcing the generation of remote chunks on a server tick.
        var level = server.overworld();
        for (Seat s : game.seats.values()) {
            ServerPlayer target = player(s);
            if (!s.runner() || !s.alive() || target == null || target.level() != level ||
                    target.blockPosition().closerThan(origin, 150)) continue;
            double angle = level.random.nextDouble() * Math.PI * 2;
            for (int i = 0; i < 5; i++, angle += 1.25) {
                BlockPos point = target.blockPosition().offset((int)(88*Math.cos(angle)), 0, (int)(88*Math.sin(angle)));
                BlockPos safe = PlayerState.safeSpot(level, point, 10);
                if (safe != null && game.seats.values().stream().filter(o -> o.runner() && o.alive())
                        .map(this::player).filter(Objects::nonNull).noneMatch(r -> r.blockPosition().closerThan(safe, 64)))
                    return safe;
            }
        }
        return Objects.requireNonNullElse(PlayerState.safeSpot(level, origin, 12), origin);
    }

    void tick() {
        if (deployed && !game.active()) { settle(); return; }
        if (game.active()) {
            for (UUID id : benched) {
                Seat s = game.seats.get(id);
                if (s == null || !s.online || s.eliminated || game.playing(s)) continue;
                ServerPlayer p = player(s);
                if (p != null) PlayerState.anchor(p, origin);
            }
        }
        if (server.getTickCount() % 20 != 0) return;
        if (!game.active()) return;
        boolean wasLive = game.live();
        game.advance();
        if (!game.active()) { settle(); return; }
        sample();
        if (game.now == publishAt) {
            signals = pending.stream().map(q -> decoys.getOrDefault(q.id, q)).toList();
            decoys.clear();
            publishAt += Math.max(game.rules.ping(), game.rules.delay() + 1);
            sampleAt = publishAt - game.rules.delay();
        }
        for (Seat s : game.seats.values()) {
            ServerPlayer p = player(s);
            if (p == null || !s.online) continue;
            if (s.eliminated) continue;
            PlayerState.boost(p, game.playing(s) && pursuit(s, p));
            if (!game.playing(s)) continue;
            if (benched.remove(s.id)) {
                PlayerState.deploy(p, wasLive ? reinforcement() : origin);
            } else if (game.now - s.lastHit >= game.rules.healAfter() && p.getHealth() < p.getMaxHealth()
                    && game.rules.healRate() > 0 && p.getFoodData().getFoodLevel() >= 6) {
                p.heal(game.rules.healRate());
            }
        }
        broadcast(false);
    }

    private void settle() {
        if (!deployed) return;
        deployed = false;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) PlayerState.restore(p);
        benched.clear();
        decoys.clear();
        decoyCooldown.clear();
        offlineHealth.clear();
        notes.clear();
        signals = List.of();
        pending.clear();
        LogUtils.getLogger().info("TaCZ Manhunt result: {}", status());
        game.seats.values().removeIf(s -> !s.online);
        broadcast(true);
    }

    boolean blocked(ServerPlayer victim, LivingEntity source) {
        if (!game.active()) return false;
        Seat target = seat(victim);
        if (!game.playing(target) || target.shieldUntil > game.now) return true;
        if (source instanceof ServerPlayer p && p != victim) {
            Seat attacker = seat(p);
            if (!game.playing(attacker)) return true;
            if (!RulesConfig.FRIENDLY.get() && attacker.runner() == target.runner()) return true;
            attacker.shieldUntil = 0;
            attacker.lastHit = game.now;
            PlayerState.boost(p, false);
        }
        return false;
    }

    void hurt(ServerPlayer victim) {
        Seat target = seat(victim);
        if (game.playing(target)) {
            target.lastHit = game.now;
            PlayerState.boost(victim, false);
        }
    }

    boolean death(LivingEntity entity, LivingEntity source) {
        if (!game.active()) return false;
        Seat killer = source instanceof ServerPlayer p ? seat(p) : null;
        if (entity instanceof ServerPlayer p) {
            Seat victim = seat(p);
            if (victim == null) return false;
            if (game.playing(victim)) {
                int bonus = game.down(victim, killer);
                for (ServerPlayer watcher : server.getPlayerList().getPlayers()) {
                    String text = killer == null || killer == victim ? victim.name + say(watcher, " 倒下了", " fell")
                            : killer.name + "  ›  " + victim.name;
                    if (bonus > 0 && seat(watcher) == killer) text += "   +" + bonus + " CP";
                    watcher.sendSystemMessage(Component.literal(text));
                }
            }
            bench(p);
            return true;
        }
        if (game.playing(killer)) {
            if (entity instanceof EnderDragon && killer.runner()) game.finish("runner");
            else if (entity instanceof Enemy) game.mob(killer);
        }
        return false;
    }
}
