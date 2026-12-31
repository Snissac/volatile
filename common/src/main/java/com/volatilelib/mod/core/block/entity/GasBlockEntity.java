package com.volatilelib.mod.core.block.entity;

import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.block.GasBlock;
import com.volatilelib.mod.core.mc.GasStore;
import com.volatilelib.mod.core.platform.SavedBlockEntity;
import com.volatilelib.mod.core.registry.EngineBlockEntities;
import com.volatilelib.mod.core.sim.GasRegistry;
import com.volatilelib.mod.core.sim.GasWorld;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * Moves the gas of a block to the simulation on the first tick of the chunk.
 *
 * <p>World generation can't access the simulation because the chunk is not loaded yet, so it places gas blocks instead.
 * They also support {@code /fill}.
 */
public class GasBlockEntity extends SavedBlockEntity {
    private int amount = GasProperties.maxAmount;

    public GasBlockEntity(BlockPos pos, BlockState state) {
        super(EngineBlockEntities.GAS_BLOCK_ENTITY.get(), pos, state);
    }

    public int getAmount() {
        return amount;
    }

    /** Sets the volume. Used by world generation. */
    public void setAmount(int amount) {
        this.amount = amount;
        setChanged();
    }

    /**
     * Returns the block entity at this position, or null.
     *
     * <p>{@code WorldGenRegion} leaves the "DUMMY" marker of the block entity in the chunk. If the gas is moved to the
     * simulation before the chunk is finished, the game logs "Tried to load a DUMMY block entity" for each block.
     * Setting the block entity again clears the marker.
     */
    @Nullable
    public static GasBlockEntity find(LevelAccessor level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof GasBlockEntity gas)) {
            return null;
        }
        if (level instanceof WorldGenRegion region) {
            ChunkAccess chunk = region.getChunk(pos);
            if (chunk.getBlockEntityNbt(pos) != null) {
                chunk.removeBlockEntity(pos);
                chunk.setBlockEntity(gas);
            }
        }
        return gas;
    }

    @Override
    protected void write(CompoundTag tag) {
        tag.putInt("Amount", amount);
    }

    @Override
    protected void read(CompoundTag tag) {
        amount = tag.contains("Amount") ? tag.getInt("Amount") + tag.getInt("PendingDelta") : GasProperties.maxAmount;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, GasBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel) || !(state.getBlock() instanceof GasBlock gasBlock)) {
            return;
        }
        int volume = be.amount;
        // Skip neighbor updates, since thousands of blocks may be replaced at once
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        GasStore store = GasStore.of(serverLevel);
        // On a Sable body, the gas goes to the displayed position
        BlockPos shown = store.shown(pos);
        if (shown != pos && store.kind(shown.getX(), shown.getY(), shown.getZ()) == GasWorld.BLOCKED) {
            return;
        }
        pos = shown;
        if (volume > 0) {
            store.grid.give(pos.getX(), pos.getY(), pos.getZ(), GasRegistry.id(gasBlock.getBehavior()), volume, 0);
        }
    }
}
