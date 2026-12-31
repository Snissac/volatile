package com.volatilelib.mod.core.block;

import com.volatilelib.mod.api.GasBehavior;
import com.volatilelib.mod.core.block.entity.GasBlockEntity;
import com.volatilelib.mod.core.registry.EngineBlockEntities;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Adds gas to the world. The block is replaced by a cell of the simulation on its first tick. See
 * {@link GasBlockEntity}.
 */
public class GasBlock extends Block implements EntityBlock {
    private final GasBehavior behavior;

    public GasBlock(Properties properties, GasBehavior behavior) {
        super(properties);
        this.behavior = behavior;
    }

    /** Creates the block of a gas. */
    public static GasBlock create(GasBehavior behavior) {
        return new GasBlock(
                Properties.of()
                        .mapColor(MapColor.COLOR_GRAY)
                        .noCollission()
                        .strength(100.0F)
                        .noLootTable(),
                behavior);
    }

    @Override
    public MutableComponent getName() {
        String name = behavior.displayName();
        if (name == null) {
            return super.getName();
        }
        return behavior.nameWins()
                ? Component.literal(name)
                : Component.translatableWithFallback(getDescriptionId(), name);
    }

    public GasBehavior getBehavior() {
        return behavior;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public boolean canBeReplaced(BlockState state, BlockPlaceContext useContext) {
        return true;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public PushReaction getPistonPushReaction(BlockState state) {
        return PushReaction.DESTROY;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new GasBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return createTicker(type, EngineBlockEntities.GAS_BLOCK_ENTITY.get(), GasBlockEntity::serverTick);
    }

    @Nullable
    @SuppressWarnings("unchecked")
    private static <T extends BlockEntity, E extends BlockEntity> BlockEntityTicker<T> createTicker(
            BlockEntityType<T> type, BlockEntityType<E> expected, BlockEntityTicker<E> ticker) {
        return type == expected ? (BlockEntityTicker<T>) ticker : null;
    }
}
