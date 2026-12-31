package com.volatilelib.mod.api;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.ApiStatus;

/**
 * Capability for blocks and items that store gas. Return {@link #HANDLER} from {@code getCapability} to let pumps,
 * pipes and machines of any mod fill and drain them.
 */
public final class GasCapabilities {
    /** The gas handler capability. */
    public static final Capability<GasHandler> HANDLER = CapabilityManager.get(new CapabilityToken<>() {});

    private GasCapabilities() {}

    /** Called by the library on the mod event bus. */
    @ApiStatus.Internal
    public static void onRegister(RegisterCapabilitiesEvent event) {
        event.register(GasHandler.class);
    }

    /** Returns the gas handler of the block on the given side, if it has one. */
    public static Optional<GasHandler> at(Level level, BlockPos pos, Direction side) {
        BlockEntity entity = level.getBlockEntity(pos);
        return entity == null
                ? Optional.empty()
                : entity.getCapability(HANDLER, side).resolve();
    }

    /** Returns the gas handler of the item, if it has one. */
    public static Optional<GasHandler> in(ItemStack stack) {
        return stack.getCapability(HANDLER).resolve();
    }

    /**
     * Creates a capability provider for an item with a {@link GasTank} inside, to return from
     * {@code Item.initCapabilities}.
     */
    public static ICapabilityProvider item(ItemStack stack, int volume, float maxPressure) {
        // The game replaces the NBT of the stack after creating the capability, so the tank can't be cached
        return new ICapabilityProvider() {
            @Override
            public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
                return HANDLER.orEmpty(capability, LazyOptional.of(() -> GasTank.inItem(stack, volume, maxPressure)));
            }
        };
    }
}
