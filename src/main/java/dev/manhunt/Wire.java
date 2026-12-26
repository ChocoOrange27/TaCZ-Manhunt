package dev.manhunt;

import com.google.gson.Gson;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** One short intent in, one personalized read-only snapshot out. Handlers use the main thread. */
public final class Wire {
    private static final Gson JSON = new Gson();
    public static Consumer<View> receiver = v -> {};
    private record Action(String value) implements CustomPacketPayload {
        static final Type<Action> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("taczmanhunt", "action"));
        static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = StreamCodec.of(
                (b, m) -> b.writeUtf(m.value, 48), b -> new Action(b.readUtf(48)));
        public Type<Action> type() { return TYPE; }
    }

    /** Fixed schema. No client-controlled config keys, paths, floating point or array lengths. */
    public record Update(long revision, List<Integer> values) implements CustomPacketPayload {
        private static final int COUNT = Setting.values().length;
        public static final Type<Update> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("taczmanhunt", "settings"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC = StreamCodec.of(
                (b, m) -> {
                    b.writeLong(m.revision);
                    for (int value : m.values) b.writeInt(value);
                }, b -> {
                    long revision = b.readLong();
                    var values = new ArrayList<Integer>(COUNT);
                    for (int i = 0; i < COUNT; i++) values.add(b.readInt());
                    return new Update(revision, values);
                });
        public Update {
            if (values.size() != COUNT) throw new IllegalArgumentException("Settings count");
            values = List.copyOf(values);
        }
        public Type<Update> type() { return TYPE; }
    }

    private record State(View view) implements CustomPacketPayload {
        static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("taczmanhunt", "state"));
        static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of(
                (b, m) -> b.writeUtf(JSON.toJson(m.view), 32767),
                b -> new State(JSON.fromJson(b.readUtf(32767), View.class)));
        public Type<State> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        // Protocol 5 sends only keys and per-player values for the shared market catalog.
        e.registrar("5").playToServer(Update.TYPE, Update.CODEC, (msg, ctx) -> {
            if (ctx.player() instanceof ServerPlayer p)
                HuntServer.get(p.server).updateSettings(p, msg.revision, msg.values);
        }).playToServer(Action.TYPE, Action.CODEC, (msg, ctx) -> {
            if (ctx.player() instanceof ServerPlayer p)
                HuntServer.get(p.server).intent(p, msg.value);
        }).playToClient(State.TYPE, State.CODEC, (msg, ctx) -> receiver.accept(msg.view));
    }

    public static void send(String action) { PacketDistributor.sendToServer(new Action(action)); }
    public static void saveSettings(long revision, List<Integer> values) {
        PacketDistributor.sendToServer(new Update(revision, values));
    }
    static void sync(ServerPlayer p, View v) { PacketDistributor.sendToPlayer(p, new State(v)); }
}
