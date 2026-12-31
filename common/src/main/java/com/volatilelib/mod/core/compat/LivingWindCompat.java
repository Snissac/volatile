package com.volatilelib.mod.core.compat;

import com.mojang.logging.LogUtils;
import com.volatilelib.mod.api.VolatileApi;
import com.volatilelib.mod.core.platform.Platform;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Uses the wind of Living Wind 1.4.0 or later. Called by reflection because the mod is closed source. */
public final class LivingWindCompat {
    private static final String MOD = "livingwind";

    /** The wind of Living Wind has no unit. Its average is 0.47 in clear weather, 0.88 in rain and 1.49 in storms. */
    private static final double BLOCKS_PER_SECOND = 2.0;

    private LivingWindCompat() {}

    /** Called during common setup. Does nothing if another mod already registered a wind. */
    public static void init() {
        if (!Platform.isLoaded(MOD) || VolatileApi.wind() != null) {
            return;
        }
        try {
            Class<?> snapshot = Class.forName("com.macatmovie.livingwind.wind.WindSnapshot");
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodHandle at = lookup.findStatic(
                            Class.forName("com.macatmovie.livingwind.api.WindApi"),
                            "getAt",
                            MethodType.methodType(snapshot, ServerLevel.class, BlockPos.class))
                    .asType(MethodType.methodType(Object.class, ServerLevel.class, BlockPos.class));
            MethodType number = MethodType.methodType(float.class, Object.class);
            MethodHandle x = lookup.findVirtual(snapshot, "windX", MethodType.methodType(float.class))
                    .asType(number);
            MethodHandle z = lookup.findVirtual(snapshot, "windZ", MethodType.methodType(float.class))
                    .asType(number);
            VolatileApi.useWind((level, pos) -> read(at, x, z, level, pos));
            LogUtils.getLogger().info("Wind from Living Wind carries gas outdoors");
        } catch (ReflectiveOperationException | LinkageError e) {
            LogUtils.getLogger()
                    .warn(
                            "This version of Living Wind has no wind API that Volatile knows: its wind will not carry gas",
                            e);
        }
    }

    private static Vec3 read(MethodHandle at, MethodHandle x, MethodHandle z, ServerLevel level, BlockPos pos) {
        try {
            Object wind = (Object) at.invokeExact(level, pos);
            return new Vec3(
                    (float) x.invokeExact(wind) * BLOCKS_PER_SECOND,
                    0.0,
                    (float) z.invokeExact(wind) * BLOCKS_PER_SECOND);
        } catch (Throwable e) {
            LogUtils.getLogger().warn("Living Wind failed: its wind will not carry gas until the game restarts", e);
            VolatileApi.useWind(null);
            return Vec3.ZERO;
        }
    }
}
