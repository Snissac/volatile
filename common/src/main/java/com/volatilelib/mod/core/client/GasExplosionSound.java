package com.volatilelib.mod.core.client;

import com.volatilelib.mod.Volatile;
import com.volatilelib.mod.core.platform.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;

/**
 * Replaces the vanilla explosion sound for gas explosions. The server sends the gas sound first, and the vanilla one
 * that follows at the same place is muted.
 */
public final class GasExplosionSound {
    private static final ResourceLocation GAS_EXPLOSION = Platform.id(Volatile.MODID, "gas.explosion");
    private static final ResourceLocation GAME_EXPLOSION = Platform.id("entity.generic.explode");
    private static final double SAME_PLACE_SQUARED = 4.0 * 4.0;
    private static final long WINDOW_TICKS = 3;

    private static double lastX;
    private static double lastY;
    private static double lastZ;
    private static long lastTick = Long.MIN_VALUE;

    private GasExplosionSound() {}

    /** Returns whether the sound should be muted. */
    public static boolean hides(SoundInstance sound) {
        if (sound == null || Minecraft.getInstance().level == null) {
            return false;
        }
        long now = Minecraft.getInstance().level.getGameTime();
        if (GAS_EXPLOSION.equals(sound.getLocation())) {
            lastX = sound.getX();
            lastY = sound.getY();
            lastZ = sound.getZ();
            lastTick = now;
            return false;
        }
        if (GAME_EXPLOSION.equals(sound.getLocation()) && now - lastTick <= WINDOW_TICKS) {
            double dx = sound.getX() - lastX;
            double dy = sound.getY() - lastY;
            double dz = sound.getZ() - lastZ;
            return dx * dx + dy * dy + dz * dz <= SAME_PLACE_SQUARED;
        }
        return false;
    }
}
