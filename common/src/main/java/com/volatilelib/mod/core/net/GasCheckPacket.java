package com.volatilelib.mod.core.net;

import com.volatilelib.mod.api.GasType;
import com.volatilelib.mod.core.client.GasCheckMessage;
import com.volatilelib.mod.core.sim.GasRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.network.FriendlyByteBuf;

/** Sent on login with the {@link GasType#fingerprint} of each gas, to warn about different config files. */
public record GasCheckPacket(Map<String, Integer> gases) {
    public static GasCheckPacket ours() {
        Map<String, Integer> gases = new TreeMap<>();
        for (int id = 1; id < GasRegistry.count(); id++) {
            if (GasRegistry.behavior(id) instanceof GasType type) {
                gases.put(GasRegistry.name(id), type.fingerprint());
            }
        }
        return new GasCheckPacket(gases);
    }

    public List<String> different(GasCheckPacket other) {
        List<String> names = new ArrayList<>();
        gases.forEach((name, fingerprint) -> {
            if (!fingerprint.equals(other.gases.get(name))) {
                names.add(name);
            }
        });
        return names;
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeMap(gases, FriendlyByteBuf::writeUtf, FriendlyByteBuf::writeInt);
    }

    public static GasCheckPacket decode(FriendlyByteBuf buffer) {
        return new GasCheckPacket(buffer.readMap(FriendlyByteBuf::readUtf, FriendlyByteBuf::readInt));
    }

    public void handle() {
        List<String> different = different(ours());
        if (!different.isEmpty()) {
            GasCheckMessage.show(different);
        }
    }
}
