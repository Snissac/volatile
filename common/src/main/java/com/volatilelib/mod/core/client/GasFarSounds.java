package com.volatilelib.mod.core.client;

import com.volatilelib.mod.Volatile;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Plays a muffled version of a sound when it is far away. Used for sounds that have a "name.far" entry in
 * {@code sounds.json}, beyond half of their {@code attenuation_distance}.
 */
public final class GasFarSounds {
    static final String FAR = ".far";
    static final double FAR_FROM = 0.5;

    private GasFarSounds() {}

    static boolean isFar(double distanceSquared, int reach) {
        double from = reach * FAR_FROM;
        return distanceSquared > from * from;
    }

    /** Returns the far version of the sound, or null to keep it. */
    @Nullable
    public static SoundInstance swap(SoundInstance sound, SoundManager manager) {
        if (sound == null || !Volatile.MODID.equals(sound.getLocation().getNamespace()) || sound.isRelative()) {
            return null;
        }
        ResourceLocation farId = sound.getLocation().withSuffix(FAR);
        if (manager.getSoundEvent(farId) == null) {
            return null;
        }
        // The volume and range are only set after resolving the sound
        WeighedSoundEvents near = sound.resolve(manager);
        Vec3 ear = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (near == null
                || !isFar(
                        ear.distanceToSqr(sound.getX(), sound.getY(), sound.getZ()),
                        sound.getSound().getAttenuationDistance())) {
            return null;
        }
        return new SimpleSoundInstance(
                farId,
                sound.getSource(),
                sound.getVolume(),
                sound.getPitch(),
                RandomSource.create(),
                false,
                0,
                SoundInstance.Attenuation.LINEAR,
                sound.getX(),
                sound.getY(),
                sound.getZ(),
                false);
    }
}
