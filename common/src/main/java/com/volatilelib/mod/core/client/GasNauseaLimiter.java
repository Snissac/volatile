package com.volatilelib.mod.core.client;

import com.volatilelib.mod.core.GasProperties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;

/** Limits the nausea effect to {@code nauseaStrength} inside gas. Potions and portals are not affected. */
public final class GasNauseaLimiter {
    private GasNauseaLimiter() {}

    public static void tick() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !player.hasEffect(MobEffects.CONFUSION)) {
            return;
        }
        if (ClientGasGrid.cellAt(player.level(), player.getEyePosition()) == 0) {
            return;
        }
        float limit = GasProperties.nauseaStrength;
        player.spinningEffectIntensity = Math.min(player.spinningEffectIntensity, limit);
        player.oSpinningEffectIntensity = Math.min(player.oSpinningEffectIntensity, limit);
    }
}
