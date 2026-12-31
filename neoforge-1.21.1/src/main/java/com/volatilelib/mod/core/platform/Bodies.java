package com.volatilelib.mod.core.platform;

import com.volatilelib.mod.core.mc.GasFillable;
import com.volatilelib.mod.core.mc.StoredBody;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Support for Sable bodies, such as ships and falling trees. Sable stores their blocks in the same level, about 20
 * million blocks away, and draws them at the position of the body. Gas only exists at the displayed position, so
 * positions have to be converted.
 *
 * <p>Never call {@code setChunkForced} on a chunk of a body. Releasing it causes an infinite loop in
 * {@code ChunkMap.scheduleUnload}.
 */
public final class Bodies {
    private static final boolean PRESENT = Platform.isLoaded("sablecompanion");

    private Bodies() {}

    /** Returns whether the block belongs to a body. */
    public static boolean holds(Level level, int x, int z) {
        return PRESENT && Sable.at(level, x, z) != null;
    }

    /** Returns the position where the block is displayed, or {@code pos} if it doesn't belong to a body. */
    public static BlockPos inWorld(Level level, BlockPos pos) {
        return PRESENT ? Sable.inWorld(level, pos) : pos;
    }

    /** Returns the point where the center of the block is displayed, or null if it doesn't belong to a body. */
    @Nullable
    public static Vec3 centerInWorld(Level level, BlockPos pos) {
        return PRESENT ? Sable.centerInWorld(level, pos) : null;
    }

    /** Returns whether a body blocks gas in this cell. Unlike {@code GasHulls}, this also works on the client. */
    public static boolean covers(Level level, BlockPos cell) {
        return PRESENT && Sable.covers(level, cell);
    }

    public static void each(ServerLevel level, Consumer<StoredBody> visitor) {
        if (PRESENT) {
            Sable.each(level, visitor);
        }
    }

    /** Separate class, so that Sable is only loaded if it is installed. */
    private static final class Sable {
        private static final BoundingBox3d EVERYWHERE = new BoundingBox3d(-1e8, -1e8, -1e8, 1e8, 1e8, 1e8);

        static SubLevelAccess at(Level level, int x, int z) {
            return SableCompanion.INSTANCE.getContaining(level, x >> 4, z >> 4);
        }

        static Vec3 centerInWorld(Level level, BlockPos pos) {
            SubLevelAccess body = at(level, pos.getX(), pos.getZ());
            return body == null ? null : body.logicalPose().transformPosition(Vec3.atCenterOf(pos));
        }

        static BlockPos inWorld(Level level, BlockPos pos) {
            Vec3 center = centerInWorld(level, pos);
            return center == null ? pos : BlockPos.containing(center);
        }

        static boolean covers(Level level, BlockPos cell) {
            BoundingBox3d box = new BoundingBox3d(
                    cell.getX(), cell.getY(), cell.getZ(), cell.getX() + 1, cell.getY() + 1, cell.getZ() + 1);
            for (SubLevelAccess body : SableCompanion.INSTANCE.getAllIntersecting(level, box)) {
                BlockPos pos = BlockPos.containing(body.logicalPose().transformPositionInverse(Vec3.atCenterOf(cell)));
                if (!GasFillable.isFillable(level, pos, level.getBlockState(pos))) {
                    return true;
                }
            }
            return false;
        }

        static void each(ServerLevel level, Consumer<StoredBody> visitor) {
            for (SubLevelAccess body : SableCompanion.INSTANCE.getAllIntersecting(level, EVERYWHERE)) {
                visitor.accept(new SableBody(level, body));
            }
        }
    }

    private static final class SableBody extends StoredBody {
        private final SubLevelAccess body;

        SableBody(ServerLevel level, SubLevelAccess body) {
            super(level);
            this.body = body;
        }

        @Override
        public UUID id() {
            return body.getUniqueId();
        }

        @Override
        public AABB box() {
            BoundingBox3dc box = body.boundingBox();
            return new AABB(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
        }

        /** Returns the center of mass. */
        @Override
        public BlockPos center() {
            Vector3dc center = body.logicalPose().rotationPoint();
            return BlockPos.containing(center.x(), center.y(), center.z());
        }

        @Override
        public int reach() {
            AABB box = box();
            return (int) Math.sqrt(Mth.lengthSquared(box.getXsize(), box.getYsize(), box.getZsize())) / 16 + 1;
        }

        @Override
        public double[] pose(BlockPos corner) {
            Pose3dc pose = body.logicalPose();
            Vector3d at = pose.transformPosition(new Vector3d(corner.getX(), corner.getY(), corner.getZ()));
            Vector3d x = pose.transformNormal(new Vector3d(1, 0, 0));
            Vector3d y = pose.transformNormal(new Vector3d(0, 1, 0));
            Vector3d z = pose.transformNormal(new Vector3d(0, 0, 1));
            return new double[] {x.x, y.x, z.x, at.x, x.y, y.y, z.y, at.y, x.z, y.z, z.z, at.z};
        }
    }
}
