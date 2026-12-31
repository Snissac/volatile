package com.volatilelib.mod.core.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** A body whose blocks are stored in distant chunks of the same level. */
public abstract class StoredBody implements MovingBody {
    private final ServerLevel level;

    protected StoredBody(ServerLevel level) {
        this.level = level;
    }

    /**
     * Returns a stored position near the blocks of the body. All of them are within {@code reach} chunks from it.
     * Missing chunks are null.
     */
    public abstract BlockPos center();

    public abstract int reach();

    @Override
    public BlockGetter blocks() {
        return level;
    }

    @Override
    public boolean isStored() {
        return true;
    }

    @Override
    public void eachBlock(Reader reader) {
        int cx = center().getX() >> 4;
        int cz = center().getZ() >> 4;
        int reach = reach();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx + dx, cz + dz);
                if (chunk == null) {
                    continue;
                }
                LevelChunkSection[] sections = chunk.getSections();
                for (int s = 0; s < sections.length; s++) {
                    if (sections[s].hasOnlyAir()) {
                        continue;
                    }
                    int baseY = chunk.getSectionYFromSectionIndex(s) << 4;
                    for (int i = 0; i < 4096; i++) {
                        BlockState state = sections[s].getBlockState(i & 15, i >> 8, i >> 4 & 15);
                        if (!state.isAir()) {
                            reader.block(cx + dx << 4 | i & 15, baseY + (i >> 8), cz + dz << 4 | i >> 4 & 15, state);
                        }
                    }
                }
            }
        }
    }
}
