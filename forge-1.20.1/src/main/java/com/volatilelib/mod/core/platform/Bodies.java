package com.volatilelib.mod.core.platform;

import com.volatilelib.mod.core.mc.StoredBody;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Sable doesn't exist for 1.20.1, so no block belongs to a body here. */
public final class Bodies {
    private Bodies() {}

    public static boolean holds(Level level, int x, int z) {
        return false;
    }

    public static BlockPos inWorld(Level level, BlockPos pos) {
        return pos;
    }

    @Nullable
    public static Vec3 centerInWorld(Level level, BlockPos pos) {
        return null;
    }

    public static boolean covers(Level level, BlockPos cell) {
        return false;
    }

    public static void each(ServerLevel level, Consumer<StoredBody> visitor) {}
}
