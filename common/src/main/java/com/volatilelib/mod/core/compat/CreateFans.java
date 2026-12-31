package com.volatilelib.mod.core.compat;

import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.volatilelib.mod.api.VolatileApi;
import com.volatilelib.mod.core.GasProperties;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;

/** Makes the fans of Create move gas along their air current, and through the fan itself. */
public final class CreateFans {
    /** Speed at which a fan moves a full block. */
    private static final float FULL_SPEED = 256f;

    /** Smaller amounts disappear in clean air, so they are released less often instead. */
    private static final int MIN_PUFF = 100;

    private CreateFans() {}

    /** Called by {@code AirCurrentMixin} on each tick of a fan. */
    public static void blow(AirCurrent current) {
        if (GasProperties.fanStrength <= 0f
                || current.maxDistance <= 0f
                || !(current.source.getAirCurrentWorld() instanceof ServerLevel level)) {
            return;
        }
        BlockPos fan = current.source.getAirCurrentPos();
        if (Math.floorMod(level.getGameTime() + fan.hashCode(), GasProperties.tickInterval) != 0) {
            return;
        }
        float speed = Math.min(1f, Math.abs(current.source.getSpeed()) / FULL_SPEED * GasProperties.fanStrength);
        int amount = Math.round(speed * GasProperties.maxAmount);
        int puff = Math.max(MIN_PUFF, amount);
        if (level.random.nextInt(puff) >= amount) {
            return;
        }
        Direction front = current.source.getAirflowOriginSide();
        List<BlockPos> path = new ArrayList<>();
        path.add(fan.relative(front.getOpposite()));
        for (int i = 1; i <= Mth.ceil(current.maxDistance); i++) {
            path.add(fan.relative(front, i));
        }
        if (!current.pushing) {
            Collections.reverse(path);
        }
        VolatileApi.push(level, path, puff);
    }
}
