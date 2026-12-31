package com.volatilelib.mod.core.mc;

import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.sim.GasRegistry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/** Lets burning entities ignite the gas around them. */
public final class GasIgnition {
    public static void tick(ServerLevel level) {
        if (level.getGameTime() % GasProperties.tickInterval != 0) {
            return;
        }

        // Copied because explosions may change the entities
        List<Entity> burning = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity.isOnFire()) {
                burning.add(entity);
            }
        }
        if (burning.isEmpty()) {
            return;
        }

        GasStore store = GasStore.of(level);
        int range = Math.max(1, GasProperties.volatility);
        for (Entity entity : burning) {
            if (entity.isRemoved()) {
                continue;
            }
            AABB box = entity.getBoundingBox().inflate(range);
            for (BlockPos pos : BlockPos.betweenClosed(
                    Mth.floor(box.minX),
                    Mth.floor(box.minY),
                    Mth.floor(box.minZ),
                    Mth.floor(box.maxX),
                    Mth.floor(box.maxY),
                    Mth.floor(box.maxZ))) {
                int gas = store.grid.gasAt(pos.getX(), pos.getY(), pos.getZ());
                if (gas != 0
                        && GasRegistry.behavior(gas).flammable()
                        && store.sim.igniteAt(pos.getX(), pos.getY(), pos.getZ())) {
                    break;
                }
            }
        }
    }

    private GasIgnition() {}
}
