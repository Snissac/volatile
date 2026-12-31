package com.volatilelib.mod.core.mc;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A flame on burning gas. Vanilla fire would go out, since it needs a solid block below. This one turns into vanilla
 * fire if it has support, and disappears when the gas is gone.
 */
public class GasFlameBlock extends BaseFireBlock {
    private static final int CHECK_TICKS = 20;

    public GasFlameBlock(Properties properties) {
        super(properties, 1.0F);
    }

    /** Only exists since 1.20.5, so {@code @Override} can't be used. */
    protected MapCodec<GasFlameBlock> codec() {
        return MapCodec.unit(this);
    }

    @Override
    protected boolean canBurn(BlockState state) {
        return true;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return true;
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
        super.onPlace(state, level, pos, oldState, isMoving);
        level.scheduleTick(pos, this, CHECK_TICKS);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (Blocks.FIRE.defaultBlockState().canSurvive(level, pos)) {
            level.setBlockAndUpdate(pos, Blocks.FIRE.defaultBlockState());
            return;
        }
        if (GasStore.of(level).grid.gasAt(pos.getX(), pos.getY() - 1, pos.getZ()) == 0) {
            level.removeBlock(pos, false);
            return;
        }
        level.scheduleTick(pos, this, CHECK_TICKS);
    }
}
