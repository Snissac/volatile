package com.volatilelib.mod.core.net;

import com.volatilelib.mod.Volatile;
import com.volatilelib.mod.core.sim.GasRegistry;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Network channel. All packets go from the server to the client. */
public final class GasNetwork {
    /** Cells use numeric gas ids, so both sides must have the same gases. */
    private static String version() {
        return "4-gases-" + Integer.toHexString(GasRegistry.namesFingerprint());
    }

    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(Volatile.MODID, "gas"),
            GasNetwork::version,
            other -> version().equals(other),
            other -> version().equals(other));

    private GasNetwork() {}

    public static void register() {
        CHANNEL.registerMessage(
                0,
                GasCellsPacket.class,
                GasCellsPacket::encode,
                GasCellsPacket::decode,
                onClient(GasCellsPacket::handle));
        CHANNEL.registerMessage(
                1,
                GasCheckPacket.class,
                GasCheckPacket::encode,
                GasCheckPacket::decode,
                onClient(GasCheckPacket::handle));
        CHANNEL.registerMessage(
                2,
                GasEditsPacket.class,
                GasEditsPacket::encode,
                GasEditsPacket::decode,
                onClient(GasEditsPacket::handle));
    }

    private static <T> BiConsumer<T, Supplier<NetworkEvent.Context>> onClient(Consumer<T> handler) {
        return (packet, context) -> {
            context.get()
                    .enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> handler.accept(packet)));
            context.get().setPacketHandled(true);
        };
    }

    public static void send(ServerPlayer player, GasCellsPacket packet) {
        sendTo(player, packet);
    }

    public static void send(ServerPlayer player, GasCheckPacket packet) {
        sendTo(player, packet);
    }

    public static void send(ServerPlayer player, GasEditsPacket packet) {
        sendTo(player, packet);
    }

    private static void sendTo(ServerPlayer player, Object packet) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    public static void sendToTracking(LevelChunk chunk, GasCellsPacket packet) {
        CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> chunk), packet);
    }
}
