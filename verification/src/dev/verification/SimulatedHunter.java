package dev.verification;

import java.util.UUID;
import java.util.function.Consumer;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Mirrors GameTestHelper.makeMockServerPlayerInLevel, with a profile that can reconnect. */
final class SimulatedHunter {
    private final GameProfile profile;
    private EmbeddedChannel channel;
    private Connection connection;
    Consumer<ClientboundCustomPayloadPacket> onPayload = packet -> {};

    SimulatedHunter() { this("CheckHunter"); }
    SimulatedHunter(String name) { profile = new GameProfile(UUID.randomUUID(), name); }

    ServerPlayer join(MinecraftServer server) {
        var info = ClientInformation.createDefault();
        var player = new ServerPlayer(server, server.overworld(), profile, info);
        connection = new Connection(PacketFlow.SERVERBOUND);
        channel = new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        var cookie = new CommonListenerCookie(profile, 0, info, false, ConnectionType.NEOFORGE);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    void leave(MinecraftServer server) {
        server.getPlayerList().remove(server.getPlayerList().getPlayer(profile.getId()));
        channel.finishAndReleaseAll();
        channel = null;
    }

    void send(CustomPacketPayload payload) {
        channel.writeInbound(new ServerboundCustomPayloadPacket(payload));
        channel.checkException();
    }

    void tick() {
        if (channel == null) return;
        connection.tick();
        Object next;
        while ((next = channel.readOutbound()) != null) {
            switch (next) {
                case ClientboundCustomPayloadPacket p -> onPayload.accept(p);
                case ClientboundKeepAlivePacket p -> channel.writeInbound(new ServerboundKeepAlivePacket(p.getId()));
                case ClientboundPlayerPositionPacket p ->
                        channel.writeInbound(new ServerboundAcceptTeleportationPacket(p.getId()));
                case ClientboundChunkBatchFinishedPacket ignored ->
                        channel.writeInbound(new ServerboundChunkBatchReceivedPacket(5));
                default -> ReferenceCountUtil.release(next);
            }
        }
        channel.checkException();
        if (!connection.isConnected()) throw new IllegalStateException("Simulated hunter was disconnected");
    }
}
