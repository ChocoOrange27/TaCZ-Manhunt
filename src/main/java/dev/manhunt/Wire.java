package dev.manhunt;

import com.google.gson.Gson;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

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

    private record State(View view) implements CustomPacketPayload {
        static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("taczmanhunt", "state"));
        static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of(
                (b, m) -> b.writeUtf(JSON.toJson(m.view), 32767),
                b -> new State(JSON.fromJson(b.readUtf(32767), View.class)));
        public Type<State> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        e.registrar("1").playToServer(Action.TYPE, Action.CODEC, (msg, ctx) -> {
            if (ctx.player() instanceof ServerPlayer p)
                HuntServer.get(p.server).intent(p, msg.value);
        }).playToClient(State.TYPE, State.CODEC, (msg, ctx) -> receiver.accept(msg.view));
    }

    public static void send(String action) { PacketDistributor.sendToServer(new Action(action)); }
    static void sync(ServerPlayer p, View v) { PacketDistributor.sendToPlayer(p, new State(v)); }
}
