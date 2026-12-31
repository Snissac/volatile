package com.volatilelib.mod.core.client;

import com.mojang.logging.LogUtils;
import com.volatilelib.mod.api.GasDataPacks;
import java.util.Map;
import net.minecraft.client.Minecraft;

/** Applies the datapack edits sent by the server. */
public final class GasEdits {
    private GasEdits() {}

    public static void use(Map<String, String> edits) {
        // In single player, the server already edited the same objects
        if (!Minecraft.getInstance().hasSingleplayerServer()) {
            GasDataPacks.useServerEdits(edits);
            LogUtils.getLogger().info("{} gas edits from the server", edits.size());
        }
        ClientGasGrid.redraw();
    }
}
