package com.volatilelib.mod.core.mc;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A group of moving blocks that contains gas: a Sable body ({@link StoredBody}) or a Create contraption. Its blocks
 * have fixed stored positions and are displayed according to the pose.
 */
public interface MovingBody {
    interface Reader {
        void block(int x, int y, int z, BlockState state);
    }

    UUID id();

    AABB box();

    /**
     * Returns the transform from stored positions, relative to {@code corner}, to the world. The rows are x, y and z,
     * each with three factors and an offset.
     */
    double[] pose(BlockPos corner);

    BlockGetter blocks();

    void eachBlock(Reader reader);

    /** Returns whether the blocks exist in the level at their stored positions, and so can be changed. */
    boolean isStored();

    /** Returns where the center of the block is displayed. */
    default Vec3 centerOf(BlockPos pos) {
        return at(pose(pos), 0.5, 0.5, 0.5);
    }

    static Vec3 at(double[] pose, double x, double y, double z) {
        return new Vec3(
                pose[0] * x + pose[1] * y + pose[2] * z + pose[3],
                pose[4] * x + pose[5] * y + pose[6] * z + pose[7],
                pose[8] * x + pose[9] * y + pose[10] * z + pose[11]);
    }
}
