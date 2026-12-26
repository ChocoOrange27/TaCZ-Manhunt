package dev.manhunt;

import com.mojang.logging.LogUtils;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.network.message.ServerMessageSyncBaseTimestamp;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

import static dev.manhunt.Match.Seat;
import static dev.manhunt.Shop.say;
import static dev.manhunt.Setting.*;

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
    private final Set<UUID> awaitingWorld = new HashSet<>();
    private final Map<UUID, Float> offlineHealth = new HashMap<>();
    private final Set<UUID> benched = new HashSet<>();
    private final Map<UUID, Signal> decoys = new HashMap<>();
    private final Map<UUID, Integer> decoyCooldown = new HashMap<>();
    private final List<Signal> pending = new ArrayList<>();
    private List<Signal> signals = List.of();
    private int sampleAt, publishAt, hp;
    private boolean deployed;
    private Match.Rules lobby = RulesConfig.read();
    private long revision = 1;
    private final Map<UUID, Integer> nextUpdate = new HashMap<>();
    private final Map<UUID, UUID> tracked = new HashMap<>();
    private final Map<UUID, GlobalPos> compassFixes = new HashMap<>();
    private final Map<UUID, Integer> nextCycle = new HashMap<>();
    private final Set<UUID> pendingTrackers = new HashSet<>();
    private BlockPos origin;

    private HuntServer(MinecraftServer server) { this.server = server; }
    private Seat seat(ServerPlayer p) { return game.seats.get(p.getUUID()); }
    boolean inRound(ServerPlayer p) { return game.playing(seat(p)); }
    private ServerPlayer player(Seat s) { return server.getPlayerList().getPlayer(s.id); }
    private boolean admin(ServerPlayer p) {
        return server.isSingleplayerOwner(p.getGameProfile()) || p.createCommandSourceStack().hasPermission(2);
    }

    Match.Rules rules() { return deployed ? game.rules : lobby; }

    private void acceptRules(Match.Rules next, ServerPlayer author) {
        lobby = next;
        revision++;
        game.seats.values().forEach(s -> s.ready = false);
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            String message = say(viewer, "追杀规则已更新，请重新准备", "Match rules changed. Ready up again.");
            notes.put(viewer.getUUID(), new Note(message, server.getTickCount() + 80));
            viewer.displayClientMessage(Component.literal(message), true);
            Wire.sync(viewer, view(viewer, false, viewer == author ? "saved" : ""));
        }
    }

    private void refreshRules() {
        if (deployed || !RulesConfig.SPEC.isLoaded()) return;
        Match.Rules current = RulesConfig.read();
        if (!current.equals(lobby)) acceptRules(current, null);
    }

    void updateSettings(ServerPlayer p, long expected, List<Integer> values) {
        int tick = server.getTickCount();
        if (nextUpdate.getOrDefault(p.getUUID(), -1) > tick) {
            if (nextUpdate.get(p.getUUID()) != tick + 10)
                reject(p, say(p, "保存过快，请稍后再试", "Wait a moment before saving again."));
            return;
        }
        nextUpdate.put(p.getUUID(), tick + 10);
        String message;
        if (!admin(p)) message = say(p, "仅房主或管理员可修改规则", "Host or operator only");
        else if (deployed) message = say(p, "对局中规则已锁定", "Rules locked for this round");
        else {
            refreshRules();
            if (revision != expected) message = say(p, "规则已变更，请重新载入", "Reload the latest rules");
            else if (!Setting.problem(values).isEmpty())
                message = say(p, "参数范围或组合无效", "Invalid setting or combination");
            else {
                Match.Rules next = new Match.Rules(values);
                if (next.equals(lobby)) {
                    Wire.sync(p, view(p, false, "saved"));
                    return;
                }
                try {
                    RulesConfig.save(next);
                } catch (RuntimeException ex) {
                    LogUtils.getLogger().error("Could not save match rules", ex);
                    reject(p, say(p, "保存失败，请检查服务器日志", "Save failed. Check server log."));
                    return;
                }
                acceptRules(next, p);
                return;
            }
        }
        reject(p, message);
    }

    private void reject(ServerPlayer p, String message) {
        notes.put(p.getUUID(), new Note(message, server.getTickCount() + 80));
        Wire.sync(p, view(p, false, "error"));
    }

    public View view(ServerPlayer p, boolean open) { return view(p, open, ""); }

    private View view(ServerPlayer p, boolean open, String status) {
        Seat s = seat(p);
        int now = game.now;
        Note note = notes.get(p.getUUID());
        Signal sig = null;
        if (game.live() && game.playing(s) && !s.runner()) {
            double best = Double.MAX_VALUE;
            for (Signal q : signals) {
                Seat target = game.seats.get(q.id);
                if (target == null || !target.alive()) continue;
                double score = Math.hypot(p.getX() - q.x, p.getZ() - q.z)
                        + (q.dimension.equals(p.level().dimension().location().toString()) ? 0 : 1e9);
                if (score < best) { best = score; sig = q; }
            }
        }
        var roster = game.seats.values().stream().map(t -> new View.Member(t.name, t.role, t.kit, t.online,
                t.ready, t.eliminated, t.kills, t.deaths)).toList();
        return new View(open, admin(p), game.phase, game.clockSeconds(), game.winner,
                s == null ? "none" : s.role, s == null ? "assault" : s.kit, s != null && s.ready, s != null && s.eliminated,
                s == null ? 0 : s.cp, s == null ? 0 : s.kills, s == null ? 0 : s.deaths, s == null ? 0 : s.mobs,
                s == null ? 0 : Math.max(0, s.returnAt - now), s == null ? 0 : Math.max(0, s.shieldUntil - now),
                s == null ? 0 : Math.max(0, s.rescueAt - now), Math.max(0, publishAt - now),
                rules().get(DURATION),
                game.active() ? game.lead : rules().get(LEAD),
                sig == null ? "" : sig.name, sig == null ? "" : sig.dimension,
                sig == null ? 0 : sig.x, sig == null ? 0 : sig.z, sig == null ? 0 : now - sig.time,
                roster, game.active() && s != null ? Shop.offers(p, game, s,
                        Math.max(0, decoyCooldown.getOrDefault(s.id, 0) - now)) : List.of(),
                note != null && note.expires > server.getTickCount() ? note.text : "",
                PlayerState.boosted(p), decoys.containsKey(p.getUUID()), revision, rules().values(), status);
    }

    private void sync(ServerPlayer p, boolean open) { Wire.sync(p, view(p, open)); }
    private void broadcast(boolean open) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) sync(p, open && seat(p) != null);
    }

    void login(ServerPlayer p) {
        if (server.isDedicatedServer()) awaitingWorld.add(p.getUUID());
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
        awaitingWorld.remove(p.getUUID());
        notes.remove(p.getUUID());
        cooldown.remove(p.getUUID());
        nextUpdate.remove(p.getUUID());
        nextCycle.remove(p.getUUID());
        loseFix(p);
        if (s == null) return;
        if (game.active()) {
            s.online = false;
            offlineHealth.put(s.id, p.getHealth());
        } else {
            game.seats.remove(s.id);
            // NeoForge fires logout before removing this connection from PlayerList.
            // Lobbies have no periodic snapshots, so notify the remaining viewers now.
            for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
                if (viewer != p) sync(viewer, false);
            }
        }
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
        if (action.equals("world_ready")) {
            // TaCZ's initial timestamp exchange can span the client's gun pack reload.
            // Repeat its normal handshake once, never after firing or on a shop action.
            if (awaitingWorld.remove(p.getUUID()) && p.tickCount < 2400
                    && IGunOperator.fromLivingEntity(p).getDataHolder().shootTimestamp < 0) {
                PacketDistributor.sendToPlayer(p, ServerMessageSyncBaseTimestamp.INSTANCE);
            }
            return;
        }
        if (action.length() > 48 || !action.matches("[a-z0-9_]+( [a-z0-9_]+)?")) return;
        int tick = server.getTickCount();
        if (cooldown.getOrDefault(p.getUUID(), -1) > tick) return;
        cooldown.put(p.getUUID(), tick + 2);
        if (action.equals("open")) { refreshRules(); sync(p, true); return; }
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
        String clock = game.live() && game.rules.unlimited() ? "dragon +" + game.clockSeconds() + "s"
                : game.clockSeconds() + "s";
        return "TaCZ Manhunt | " + game.phase + " | " + clock + " | " + game.winner + " "
                + game.seats.values().stream().map(s -> s.name + "/" + s.role +
                (s.online ? s.ready ? "✓" : "" : " offline") + " " + s.cp + "CP").toList();
    }

    String manage(String action, ServerPlayer op) {
        if (action.equals("stop") && game.active()) {
            game.finish("draw");
            settle();
            return "";
        }
        refreshRules();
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
            var kit = PlayerState.equipment(p, s.kit, lobby);
            if (kit.stream().anyMatch(ItemStack::isEmpty)) return local(op, "请核对 TaCZ 默认枪包", "Check the TaCZ default gun pack");
            kits.put(s.id, kit);
        }
        game.start(lobby);
        revision++;
        deployed = true;
        hp = game.rules.get(HEALTH);
        notes.clear();
        signals = List.of();
        pending.clear();
        sampleAt = Math.max(0, game.lead - game.rules.get(DELAY));
        publishAt = game.rules.enabled(SIGNALS) ? sampleAt + game.rules.get(DELAY) : 0;
        try {
            var positions = game.live() ? simultaneousSpawns() : Map.<UUID, BlockPos>of();
            if (game.live() && positions.size() != game.seats.size()) {
                game.finish("draw");
                settle();
                return local(op, "同时出发需要更开阔的出生点，请设置主世界出生点或增加先行时间",
                        "Simultaneous starts need open terrain. Move world spawn or add a head start.");
            }
            broadcast(false);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                Seat s = seat(p);
                if (s == null) { watch(p); continue; }
                PlayerState.save(p);
                if (game.live()) p.setYRot(s.runner() ? 0 : 180);
                PlayerState.begin(p, kits.get(s.id), positions.getOrDefault(s.id, origin), game.playing(s), hp);
                if (!game.playing(s)) benched.add(s.id);
                if (!s.runner() && game.rules.enabled(COMPASS)) Tracker.issue(p);
            }
            sample();
            if (game.live()) updateTrackers();
            broadcast(false);
        } catch (RuntimeException ex) {
            LogUtils.getLogger().error("Aborting deployment", ex);
            game.finish("draw");
            settle();
            return local(op, "开局失败，请查看服务器日志", "Deployment failed, check log");
        }
        return "";
    }

    /** With no lead, both teams are armed immediately. Keep them on opposite sides of spawn. */
    private Map<UUID, BlockPos> simultaneousSpawns() {
        Map<UUID, BlockPos> positions = new HashMap<>();
        for (Seat s : game.seats.values()) {
            int side = s.runner() ? -1 : 1;
            for (int i = 0; i < 32; i++) {
                int lane = i % 11;
                int dx = (lane % 2 == 0 ? -1 : 1) * ((lane + 1) / 2) * 4;
                BlockPos center = origin.offset(dx, 0, side * (12 + i / 11 * 6));
                BlockPos spot = PlayerState.safeSpot(server.overworld(), center, 6);
                if (spot == null || positions.values().stream().anyMatch(q -> q.closerThan(spot, 3))) continue;
                positions.put(s.id, spot);
                break;
            }
            if (!positions.containsKey(s.id)) break;
        }
        return positions;
    }

    private String local(ServerPlayer op, String zh, String en) { return op == null ? zh + " / " + en : say(op, zh, en); }

    private String decoy(ServerPlayer p, Seat s) {
        int cost = game.rules.get(DECOY);
        if (!game.rules.enabled(SIGNALS) || !s.runner() || cost == 0 || p.containerMenu != p.inventoryMenu)
            return say(p, "诱饵不可用", "Decoy unavailable");
        if (decoys.containsKey(s.id)) return say(p, "诱饵已部署", "Already armed");
        int wait = decoyCooldown.getOrDefault(s.id, 0) - game.now;
        if (wait > 0) return say(p, "诱饵冷却 ", "Cooldown ") + wait + "s";
        if (s.cp < cost) return say(p, "CP 不足", "Insufficient CP");
        decoys.put(s.id, position(s, p, publishAt - game.rules.get(DELAY)));
        decoyCooldown.put(s.id, game.now + game.rules.get(DECOY_REST));
        s.cp -= cost;
        return say(p, "已留下假信号，立即转移", "Decoy placed. Move now!");
    }

    private Signal position(Seat s, ServerPlayer p, int time) {
        return new Signal(s.id, s.name, p.level().dimension().location().toString(),
                game.rules.gridCenter(p.getBlockX()), game.rules.gridCenter(p.getBlockZ()), time);
    }

    private void sample() {
        if (!game.rules.enabled(SIGNALS) || game.now != sampleAt) return;
        pending.clear();
        for (Seat s : game.seats.values()) {
            ServerPlayer p = player(s);
            if (p != null && s.runner() && game.playing(s)) pending.add(position(s, p, game.now));
        }
    }

    private boolean pursuit(Seat s, ServerPlayer p) {
        int distance = game.rules.get(PURSUIT);
        if (distance == 0 || s.runner() || !game.live() || game.now - s.lastHit < game.rules.get(SPRINT_REST)) return false;
        double nearest = signals.stream().filter(q -> q.dimension.equals(p.level().dimension().location().toString())
                        && game.seats.get(q.id).alive())
                .mapToDouble(q -> Math.hypot(p.getX() - q.x, p.getZ() - q.z)).min().orElse(0);
        return nearest > distance;
    }

    private boolean drops(Seat s) {
        return game.rules.enabled(s.runner() ? RUNNER_DROP : HUNTER_DROP);
    }

    // Cycle only through sampled coordinates. No height or between-sample movement leaks via clicks.
    private void updateTrackers() {
        if (!game.rules.enabled(COMPASS)) return;
        if ((game.now - game.lead) % game.rules.get(COMPASS_INTERVAL) == 0) {
            compassFixes.clear();
            for (Seat s : game.seats.values()) {
                if (!s.runner() || !game.playing(s)) continue;
                ServerPlayer p = player(s);
                if (p != null) compassFixes.put(s.id, GlobalPos.of(p.level().dimension(),
                        new BlockPos(p.getBlockX(), 64, p.getBlockZ())));
            }
        }
        for (Seat s : game.seats.values()) {
            if (s.runner() || !game.playing(s)) continue;
            ServerPlayer hunter = player(s);
            if (hunter != null) aim(hunter, false);
        }
    }

    // AbstractContainerMenu clears its carried stack *after* ItemTossEvent. Return it at tick end.
    boolean returnTracker(ServerPlayer p) {
        Seat s = seat(p);
        if (!game.playing(s) || s.runner() || !game.rules.enabled(COMPASS)) return false;
        pendingTrackers.add(s.id);
        return true;
    }

    private void deliverTrackers() {
        for (var it = pendingTrackers.iterator(); it.hasNext();) {
            Seat s = game.seats.get(it.next());
            if (s == null || s.eliminated) { it.remove(); continue; }
            if (!game.playing(s)) continue;
            ServerPlayer p = player(s);
            if (p != null && Tracker.issue(p)) {
                it.remove();
                aim(p, false);
            }
        }
    }

    void cycle(ServerPlayer p, ItemStack item) {
        Seat s = seat(p);
        int tick = server.getTickCount();
        if (!game.live() || !game.playing(s) || s.runner() || !game.rules.enabled(COMPASS)
                || !Tracker.ownedBy(p, item) || nextCycle.getOrDefault(s.id, -1) > tick) return;
        nextCycle.put(s.id, tick + 6);
        aim(p, true);
    }

    void loseFix(ServerPlayer p) {
        if (!game.live() || !game.rules.enabled(COMPASS)) return;
        UUID id = p.getUUID();
        compassFixes.remove(id);
        if (tracked.remove(id) != null) Tracker.aim(p, null, null);
        for (Seat hunter : game.seats.values()) {
            if (hunter.runner() || !id.equals(tracked.get(hunter.id))) continue;
            tracked.remove(hunter.id);
            ServerPlayer owner = player(hunter);
            if (owner != null) Tracker.aim(owner, null, null);
        }
    }

    private void aim(ServerPlayer hunter, boolean cycle) {
        var targets = game.seats.values().stream().filter(s -> s.runner() && game.playing(s))
                .filter(s -> compassFixes.containsKey(s.id)
                        && compassFixes.get(s.id).dimension().equals(hunter.level().dimension()))
                .map(this::player).filter(p -> p != null && p.level() == hunter.level())
                .toList();
        UUID owner = hunter.getUUID();
        UUID previous = tracked.get(owner);
        ServerPlayer target = targets.stream().filter(p -> p.getUUID().equals(previous)).findFirst().orElse(null);
        if (target == null) {
            target = targets.stream().min(Comparator.comparingDouble(p -> {
                BlockPos pos = compassFixes.get(p.getUUID()).pos();
                return Math.hypot(hunter.getX() - pos.getX(), hunter.getZ() - pos.getZ());
            })).orElse(null);
        } else if (cycle && targets.size() > 1) {
            target = targets.get((targets.indexOf(target) + 1) % targets.size());
        }
        if (target == null) tracked.remove(owner);
        else tracked.put(owner, target.getUUID());
        Tracker.aim(hunter, target, target == null ? null : compassFixes.get(target.getUUID()));
        if (cycle) hunter.displayClientMessage(Component.literal(target == null
                ? say(hunter, "当前维度无目标", "No target in this dimension")
                : say(hunter, "正在追踪  ·  ", "Tracking  ·  ") + target.getGameProfile().getName()), true);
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
            if (!pendingTrackers.isEmpty()) deliverTrackers();
            for (UUID id : benched) {
                Seat s = game.seats.get(id);
                if (s == null || !s.online || s.eliminated || game.playing(s)) continue;
                ServerPlayer p = player(s);
                if (p != null) PlayerState.anchor(p, origin);
            }
        }
        if (server.getTickCount() % 20 != 0) return;
        if (!game.active()) { refreshRules(); return; }
        game.advance();
        if (!game.active()) { settle(); return; }
        sample();
        if (game.now == publishAt) {
            signals = pending.stream().map(q -> decoys.getOrDefault(q.id, q)).toList();
            decoys.clear();
            publishAt += game.rules.get(PING);
            sampleAt = publishAt - game.rules.get(DELAY);
        }
        for (Seat s : game.seats.values()) {
            ServerPlayer p = player(s);
            if (p == null || !s.online) continue;
            if (s.eliminated) continue;
            PlayerState.boost(p, game.playing(s) && pursuit(s, p) ? game.rules.factor(SPEED) : 0);
            if (!game.playing(s)) continue;
            if (benched.remove(s.id)) {
                boolean forward = s.deaths > 0 && !s.runner() && game.rules.enabled(REINFORCE);
                PlayerState.deploy(p, forward ? reinforcement()
                        : Objects.requireNonNullElse(PlayerState.safeSpot(server.overworld(), origin, 12), origin));
                if (s.deaths > 0 && drops(s) && game.rules.enabled(REISSUE))
                    PlayerState.rearm(p, s.kit, game.rules);
                if (!s.runner() && game.rules.enabled(COMPASS)) Tracker.issue(p);
            } else if (game.now - s.lastHit >= game.rules.get(REST) && p.getHealth() < p.getMaxHealth()
                    && game.rules.get(REGEN) > 0 && p.getFoodData().getFoodLevel() >= game.rules.get(HUNGER)) {
                p.heal(game.rules.get(REGEN));
            }
        }
        if (game.live()) updateTrackers();
        broadcast(false);
    }

    private void settle() {
        if (!deployed) return;
        deployed = false;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) PlayerState.restore(p);
        revision++;
        tracked.clear();
        compassFixes.clear();
        nextCycle.clear();
        benched.clear();
        pendingTrackers.clear();
        decoys.clear();
        decoyCooldown.clear();
        offlineHealth.clear();
        notes.clear();
        signals = List.of();
        pending.clear();
        LogUtils.getLogger().info("TaCZ Manhunt result: {}", status());
        game.seats.values().removeIf(s -> !s.online);
        refreshRules();
        broadcast(true);
    }

    boolean blocked(ServerPlayer victim, LivingEntity source) {
        if (!game.active()) return false;
        Seat target = seat(victim);
        if (!game.playing(target) || target.shieldUntil > game.now) return true;
        if (source instanceof ServerPlayer p && p != victim) {
            Seat attacker = seat(p);
            if (!game.playing(attacker)) return true;
            if (!game.rules.enabled(FRIENDLY) && attacker.runner() == target.runner()) return true;
            attacker.shieldUntil = 0;
            attacker.lastHit = game.now;
            PlayerState.boost(p, 0);
        }
        return false;
    }

    void hurt(ServerPlayer victim) {
        Seat target = seat(victim);
        if (game.playing(target)) {
            target.lastHit = game.now;
            PlayerState.boost(victim, 0);
        }
    }

    boolean death(LivingEntity entity, LivingEntity source) {
        if (!game.active()) return false;
        Seat killer = source instanceof ServerPlayer p ? seat(p) : null;
        if (entity instanceof ServerPlayer p) {
            Seat victim = seat(p);
            if (victim == null) return false;
            // Vanilla menu cleanup drops carried/crafting stacks for dead players. This is
            // a round knockout, so close menus as a living player before applying our drop rule.
            p.setHealth(p.getMaxHealth());
            if (game.playing(victim)) {
                if (drops(victim)) PlayerState.dropGear(p);
                loseFix(p);
                decoys.remove(victim.id);
                pending.removeIf(q -> q.id.equals(victim.id));
                signals = signals.stream().filter(q -> !q.id.equals(victim.id)).toList();
                int bonus = game.down(victim, killer);
                for (ServerPlayer watcher : server.getPlayerList().getPlayers()) {
                    String text = killer == null || killer == victim ? victim.name + say(watcher, " 倒下了", " fell")
                            : killer.name + "  ›  " + victim.name;
                    if (bonus > 0 && seat(watcher) == killer) text += "   +" + bonus + " CP";
                    watcher.sendSystemMessage(Component.literal(text));
                }
            }
            bench(p);
            if (game.active()) sync(p, false);
            return true;
        }
        if (game.playing(killer)) {
            if (entity instanceof EnderDragon && game.dragonKilled(killer)) return false;
            if (entity instanceof Enemy && source instanceof ServerPlayer p) {
                var tier = MobRewards.tier(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString(),
                        entity instanceof Slime slime ? slime.getSize() : 0,
                        entity instanceof Creeper creeper && creeper.isPowered());
                int paid = game.mob(killer, tier);
                if (paid > 0) p.displayClientMessage(entity.getType().getDescription().copy()
                        .append("  +" + paid + " CP"), true);
            }
        }
        return false;
    }
}
