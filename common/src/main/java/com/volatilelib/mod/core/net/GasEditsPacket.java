package com.volatilelib.mod.core.net;

import com.volatilelib.mod.core.client.GasEdits;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Sends the datapack edits to the client, which needs the look and name of the gases. An empty packet reverts the edits
 * of the previous server.
 */
public record GasEditsPacket(Map<String, String> edits) {
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeMap(edits, (out, gas) -> out.writeUtf(gas), (out, json) -> out.writeUtf(json));
    }

    public static GasEditsPacket decode(FriendlyByteBuf buffer) {
        return new GasEditsPacket(buffer.readMap(in -> in.readUtf(), in -> in.readUtf()));
    }

    public void handle() {
        GasEdits.use(edits);
    }
}
