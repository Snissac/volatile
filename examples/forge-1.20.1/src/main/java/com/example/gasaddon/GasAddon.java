package com.example.gasaddon;

import com.volatilelib.mod.api.GasLook;
import com.volatilelib.mod.api.GasType;
import com.volatilelib.mod.api.RegisteredGas;
import com.volatilelib.mod.api.VolatileApi;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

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

    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);

    public static final RegistryObject<Item> GAS_DETECTOR =
            ITEMS.register("gas_detector", () -> new GasDetectorItem(new Item.Properties().stacksTo(1)));

    public GasAddon(FMLJavaModLoadingContext context) {
        IEventBus bus = context.getModEventBus();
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
