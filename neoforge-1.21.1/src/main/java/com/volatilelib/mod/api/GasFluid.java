package com.volatilelib.mod.api;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;

/**
 * Fluid form of a gas, created for gases built with {@code .fluid()}. It has no block or bucket and only exists in
 * pipes and tanks.
 */
final class GasFluid extends Fluid {
    private final FluidType type;

    GasFluid(FluidType type) {
        this.type = type;
    }

    static FluidType type(RegisteredGas gas) {
        GasBehavior behavior = gas.behavior();
        FluidType.Properties properties = FluidType.Properties.create()
                .density(behavior.density() < 1f ? -1 : 1)
                .viscosity(200)
                .temperature(273 + GasReading.AMBIENT_CELSIUS)
                .canSwim(false)
                .canDrown(false)
                .canPushEntity(false)
                .canConvertToSource(false);
        return new FluidType(properties) {
            // Use the name of the gas block
            @Override
            public Component getDescription() {
                return gas.block().getName();
            }

            @Override
            public Component getDescription(FluidStack stack) {
                return getDescription();
            }

            @Override
            public String getDescriptionId() {
                return gas.block().getDescriptionId();
            }
        };
    }

    @Override
    public FluidType getFluidType() {
        return type;
    }

    @Override
    public Item getBucket() {
        return Items.AIR;
    }

    @Override
    protected boolean canBeReplacedWith(
            FluidState state, BlockGetter level, BlockPos pos, Fluid fluid, Direction direction) {
        return true;
    }

    @Override
    protected Vec3 getFlow(BlockGetter level, BlockPos pos, FluidState state) {
        return Vec3.ZERO;
    }

    @Override
    public int getTickDelay(LevelReader level) {
        return 0;
    }

    @Override
    protected float getExplosionResistance() {
        return 0f;
    }

    @Override
    public float getHeight(FluidState state, BlockGetter level, BlockPos pos) {
        return 0f;
    }

    @Override
    public float getOwnHeight(FluidState state) {
        return 0f;
    }

    @Override
    protected BlockState createLegacyBlock(FluidState state) {
        return Blocks.AIR.defaultBlockState();
    }

    @Override
    public boolean isSource(FluidState state) {
        return true;
    }

    @Override
    public int getAmount(FluidState state) {
        return 8;
    }

    @Override
    public VoxelShape getShape(FluidState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }
}
