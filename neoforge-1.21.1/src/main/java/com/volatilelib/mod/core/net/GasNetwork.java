package com.volatilelib.mod.core.net;

import com.volatilelib.mod.Volatile;
import com.volatilelib.mod.core.platform.Platform;
import com.volatilelib.mod.core.sim.GasRegistry;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Network channel. All packets go from the server to the client. */
public final class GasNetwork {
    private static final CustomPacketPayload.Type<Payload<GasCellsPacket>> CELLS = type("cells");
    private static final CustomPacketPayload.Type<Payload<GasCheckPacket>> CHECK = type("check");
    private static final CustomPacketPayload.Type<Payload<GasEditsPacket>> EDITS = type("edits");

    private record Payload<T>(CustomPacketPayload.Type<Payload<T>> type, T packet) implements CustomPacketPayload {}

    private GasNetwork() {}

    private static <T> CustomPacketPayload.Type<Payload<T>> type(String name) {
        return new CustomPacketPayload.Type<>(Platform.id(Volatile.MODID, name));
    }

    /** Cells use numeric gas ids, so both sides must have the same gases. */
    private static String version() {
        return "4-gases-" + Integer.toHexString(GasRegistry.namesFingerprint());
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(version());
        onClient(registrar, CELLS, GasCellsPacket::encode, GasCellsPacket::decode, GasCellsPacket::handle);
        onClient(registrar, CHECK, GasCheckPacket::encode, GasCheckPacket::decode, GasCheckPacket::handle);
        onClient(registrar, EDITS, GasEditsPacket::encode, GasEditsPacket::decode, GasEditsPacket::handle);
    }

    private static <T> void onClient(
            PayloadRegistrar registrar,
            CustomPacketPayload.Type<Payload<T>> type,
            BiConsumer<T, FriendlyByteBuf> encode,
            Function<FriendlyByteBuf, T> decode,
            Consumer<T> handler) {
        StreamCodec<RegistryFriendlyByteBuf, Payload<T>> codec = StreamCodec.of(
                (buffer, payload) -> encode.accept(payload.packet(), buffer),
                buffer -> new Payload<>(type, decode.apply(buffer)));
        registrar.playToClient(type, codec, (payload, context) -> handler.accept(payload.packet()));
    }

    public static void send(ServerPlayer player, GasCellsPacket packet) {
        PacketDistributor.sendToPlayer(player, new Payload<>(CELLS, packet));
    }

    public static void send(ServerPlayer player, GasCheckPacket packet) {
        PacketDistributor.sendToPlayer(player, new Payload<>(CHECK, packet));
    }

    public static void send(ServerPlayer player, GasEditsPacket packet) {
        PacketDistributor.sendToPlayer(player, new Payload<>(EDITS, packet));
    }

    public static void sendToTracking(LevelChunk chunk, GasCellsPacket packet) {
        PacketDistributor.sendToPlayersTrackingChunk(
                (ServerLevel) chunk.getLevel(), chunk.getPos(), new Payload<>(CELLS, packet));
    }
}
