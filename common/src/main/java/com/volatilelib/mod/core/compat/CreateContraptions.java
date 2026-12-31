package com.volatilelib.mod.core.compat;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.volatilelib.mod.core.mc.GasSources;
import com.volatilelib.mod.core.mc.GasStore;
import com.volatilelib.mod.core.mc.MovingBody;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Tracks the contraptions of Create. The list of Create itself is updated one tick too late, after the blocks were
 * removed from the world.
 */
final class CreateContraptions {
    private static final int REREAD_TICKS = 100;

    /** Each map is only used by the thread of its level. */
    private static final Map<Level, Map<UUID, Contraption>> LOADED = new ConcurrentHashMap<>();

    private CreateContraptions() {}

    static void onJoin(Level level, Entity entity) {
        if (entity instanceof AbstractContraptionEntity contraption) {
            LOADED.computeIfAbsent(level, key -> new HashMap<>()).put(entity.getUUID(), new Contraption(contraption));
        }
    }

    static void onLeave(Level level, Entity entity) {
        Map<UUID, Contraption> loaded = entity instanceof AbstractContraptionEntity ? LOADED.get(level) : null;
        Contraption known = loaded == null ? null : loaded.get(entity.getUUID());
        if (known != null && known.entity == entity) {
            loaded.remove(entity.getUUID());
        }
    }

    static void onUnload(Level level) {
        LOADED.remove(level);
    }

    static void each(Level level, Consumer<MovingBody> visitor) {
        for (Contraption contraption : LOADED.getOrDefault(level, Map.of()).values()) {
            if (contraption.isReady()) {
                visitor.accept(contraption);
            }
        }
    }

    static void eachSource(ServerLevel level, int period, CreateCompat.SourceVisitor visitor) {
        long now = level.getGameTime();
        for (Contraption contraption : LOADED.getOrDefault(level, Map.of()).values()) {
            if ((now + contraption.entity.getId()) % period == 0
                    && contraption.isReady()
                    && level.isPositionEntityTicking(contraption.entity.blockPosition())) {
                contraption.eachSource(now, visitor);
            }
        }
    }

    static boolean covers(Level level, BlockPos cell) {
        Vec3 center = Vec3.atCenterOf(cell);
        for (Contraption contraption : LOADED.getOrDefault(level, Map.of()).values()) {
            if (contraption.isReady() && contraption.box().inflate(1.0).contains(center)) {
                BlockPos pos = BlockPos.containing(contraption.entity.toLocalVector(center, 1f));
                if (GasStore.closes(contraption, pos, contraption.getBlockState(pos))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Uses the local positions of the contraption as stored positions. */
    private static final class Contraption implements MovingBody, BlockGetter {
        final AbstractContraptionEntity entity;
        private List<StructureBlockInfo> sources = List.of();
        private long readAt = Long.MIN_VALUE;

        Contraption(AbstractContraptionEntity entity) {
            this.entity = entity;
        }

        /** The client receives the blocks after the entity. */
        boolean isReady() {
            return !entity.isRemoved() && entity.getContraption() != null;
        }

        @Override
        public UUID id() {
            return entity.getUUID();
        }

        @Override
        public AABB box() {
            return entity.getBoundingBox();
        }

        @Override
        public double[] pose(BlockPos corner) {
            Vec3 from = Vec3.atLowerCornerOf(corner);
            Vec3 at = entity.toGlobalVector(from, 1f);
            Vec3 x = entity.toGlobalVector(from.add(1.0, 0.0, 0.0), 1f).subtract(at);
            Vec3 y = entity.toGlobalVector(from.add(0.0, 1.0, 0.0), 1f).subtract(at);
            Vec3 z = entity.toGlobalVector(from.add(0.0, 0.0, 1.0), 1f).subtract(at);
            return new double[] {x.x, y.x, z.x, at.x, x.y, y.y, z.y, at.y, x.z, y.z, z.z, at.z};
        }

        @Override
        public BlockGetter blocks() {
            return this;
        }

        @Override
        public boolean isStored() {
            return false;
        }

        @Override
        public void eachBlock(Reader reader) {
            for (StructureBlockInfo block : entity.getContraption().getBlocks().values()) {
                if (!block.state().isAir()) {
                    reader.block(
                            block.pos().getX(), block.pos().getY(), block.pos().getZ(), block.state());
                }
            }
        }

        void eachSource(long now, CreateCompat.SourceVisitor visitor) {
            if (now - readAt >= REREAD_TICKS || readAt == Long.MIN_VALUE) {
                readAt = now;
                sources = new ArrayList<>();
                for (StructureBlockInfo block :
                        entity.getContraption().getBlocks().values()) {
                    if (GasSources.sourcesOf(block.state()).length > 0) {
                        sources.add(block);
                    }
                }
            }
            for (StructureBlockInfo block : sources) {
                visitor.source(this, block.pos(), getBlockState(block.pos()));
            }
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            StructureBlockInfo block = entity.getContraption().getBlocks().get(pos);
            return block == null ? Blocks.AIR.defaultBlockState() : block.state();
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public int getHeight() {
            return entity.level().getHeight();
        }

        @Override
        public int getMinBuildHeight() {
            return entity.level().getMinBuildHeight();
        }
    }
}
