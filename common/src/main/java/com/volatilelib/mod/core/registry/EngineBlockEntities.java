package com.volatilelib.mod.core.registry;

import com.volatilelib.mod.core.block.GasBlock;
import com.volatilelib.mod.core.block.entity.GasBlockEntity;
import com.volatilelib.mod.core.platform.Registrar;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

public class EngineBlockEntities {
    public static final Registrar<BlockEntityType<?>> BLOCK_ENTITIES = new Registrar<>(Registries.BLOCK_ENTITY_TYPE);

    /** Shared by all gas blocks, including those of other mods. */
    public static final Supplier<BlockEntityType<GasBlockEntity>> GAS_BLOCK_ENTITY =
            BLOCK_ENTITIES.add("gas_block_entity", () -> BlockEntityType.Builder.of(
                            GasBlockEntity::new,

                            /** Blocks are registered first, so all gas blocks already exist */
                            BuiltInRegistries.BLOCK.stream()
                                    .filter(block -> block instanceof GasBlock)
                                    .toArray(Block[]::new))
                    .build(null));

    private EngineBlockEntities() {}
}
