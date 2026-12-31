package com.example.gasaddon;

import com.volatilelib.mod.api.GasLook;
import com.volatilelib.mod.api.GasType;
import com.volatilelib.mod.api.RegisteredGas;
import com.volatilelib.mod.api.VolatileApi;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Adds a gas, with its source and reaction in {@code data/gasaddon}, a detector and a protection.
 */
@Mod(GasAddon.MODID)
public class GasAddon {
    public static final String MODID = "gasaddon";

    /** Gases have to be registered while the mod is constructed. */
    public static final RegisteredGas SWAMP_GAS = VolatileApi.register(GasType.builder(MODID + ":swamp_gas")
            .name("Swamp Gas")
            .look(GasLook.of(0.55f, 0.65f, 0.25f, 0.4f))
            .density(0.7f)
            .unbreathable()
            .filterable()
            .flammable()
            .canister()
            .build());

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);

    public static final DeferredItem<GasDetectorItem> GAS_DETECTOR =
            ITEMS.registerItem("gas_detector", GasDetectorItem::new, new Item.Properties().stacksTo(1));

    public GasAddon(IEventBus bus) {
        ITEMS.register(bus);
        bus.addListener(GasAddon::addToTabs);
        // A turtle helmet protects from every gas that can be filtered
        VolatileApi.registerProtection((entity, gas) -> gas.behavior().filterable()
                && entity.getItemBySlot(EquipmentSlot.HEAD).is(Items.TURTLE_HELMET));
    }

    private static void addToTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(GAS_DETECTOR);
            event.accept(SWAMP_GAS.canister());
        }
    }
}
