package com.volatilelib.mod.core.registry;

import com.volatilelib.mod.core.mc.GasFlameBlock;
import com.volatilelib.mod.core.platform.Registrar;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

public class EngineBlocks {
    public static final Registrar<Block> BLOCKS = new Registrar<>(Registries.BLOCK);

    public static final Supplier<Block> GAS_FLAME = BLOCKS.add(
            "gas_flame",
            () -> new GasFlameBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.FIRE)
                    .replaceable()
                    .noCollission()
                    .instabreak()
                    .lightLevel(state -> 15)
                    .noLootTable()));

    private EngineBlocks() {}
}
