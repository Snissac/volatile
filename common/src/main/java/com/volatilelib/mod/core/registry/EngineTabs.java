package com.volatilelib.mod.core.registry;

import com.volatilelib.mod.api.GasFiles;
import com.volatilelib.mod.api.RegisteredGas;
import com.volatilelib.mod.core.platform.Registrar;
import java.util.stream.Stream;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

/** Creative tab for the canisters of gases created by config files. It is hidden if there are none. */
public final class EngineTabs {
    public static final Registrar<CreativeModeTab> TABS = new Registrar<>(Registries.CREATIVE_MODE_TAB);

    static {
        TABS.add("modpack_gases", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.volatile_lib"))
                .icon(() -> canisters().findFirst().orElse(ItemStack.EMPTY))
                .displayItems((parameters, output) -> canisters().forEach(output::accept))
                .build());
    }

    private static Stream<ItemStack> canisters() {
        return GasFiles.created().stream().filter(RegisteredGas::hasCanister).map(gas -> gas.canister()
                .getDefaultInstance());
    }

    private EngineTabs() {}
}
