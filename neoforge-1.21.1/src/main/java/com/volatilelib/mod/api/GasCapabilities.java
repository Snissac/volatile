package com.volatilelib.mod.api;

import com.volatilelib.mod.Volatile;
import com.volatilelib.mod.core.platform.Platform;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.ItemCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/**
 * Capabilities for blocks and items that store gas. Register them in {@code RegisterCapabilitiesEvent} to let pumps,
 * pipes and machines of any mod fill and drain them.
 */
public final class GasCapabilities {
    /** Gas handler of a block, by side. */
    public static final BlockCapability<GasHandler, Direction> BLOCK =
            BlockCapability.createSided(Platform.id(Volatile.MODID, "gas_handler"), GasHandler.class);

    /** Gas handler of an item. */
    public static final ItemCapability<GasHandler, Void> ITEM =
            ItemCapability.createVoid(Platform.id(Volatile.MODID, "gas_handler"), GasHandler.class);

    private GasCapabilities() {}

    /** Returns the gas handler of the block on the given side, if it has one. */
    public static Optional<GasHandler> at(Level level, BlockPos pos, Direction side) {
        return Optional.ofNullable(level.getCapability(BLOCK, pos, side));
    }

    /** Returns the gas handler of the item, if it has one. */
    public static Optional<GasHandler> in(ItemStack stack) {
        return Optional.ofNullable(stack.getCapability(ITEM));
    }

    /** Registers items that have a {@link GasTank} inside. */
    public static void item(RegisterCapabilitiesEvent event, int volume, float maxPressure, ItemLike... items) {
        event.registerItem(ITEM, (stack, context) -> GasTank.inItem(stack, volume, maxPressure), items);
    }
}
