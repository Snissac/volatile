package com.volatilelib.mod;

import com.volatilelib.mod.api.GasFiles;
import com.volatilelib.mod.api.GasFluidLooks;
import com.volatilelib.mod.api.GasFluids;
import com.volatilelib.mod.api.GasRegistration;
import com.volatilelib.mod.core.EngineClientConfig;
import com.volatilelib.mod.core.EngineConfig;
import com.volatilelib.mod.core.compat.LivingWindCompat;
import com.volatilelib.mod.core.net.GasNetwork;
import com.volatilelib.mod.core.platform.GeneratedPack;
import com.volatilelib.mod.core.registry.EngineBlockEntities;
import com.volatilelib.mod.core.registry.EngineBlocks;
import com.volatilelib.mod.core.registry.EngineFeatures;
import com.volatilelib.mod.core.registry.EngineSounds;
import com.volatilelib.mod.core.registry.EngineTabs;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;

/** Main class of the mod. Mods that add gases should only use the {@code api} package. */
@Mod(Volatile.MODID)
public final class Volatile {
    public static final String MODID = "volatile_lib";

    public Volatile(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, EngineConfig.CONFIG.spec());
        container.registerConfig(ModConfig.Type.CLIENT, EngineClientConfig.CONFIG.spec());
        GasFiles.useFolder(FMLPaths.CONFIGDIR.get().resolve(MODID).resolve("gases"));
        EngineBlocks.BLOCKS.attach(bus);
        EngineBlockEntities.BLOCK_ENTITIES.attach(bus);
        EngineSounds.SOUNDS.attach(bus);
        EngineFeatures.FEATURES.attach(bus);
        EngineTabs.TABS.attach(bus);
        bus.addListener(GasRegistration::onRegister);
        bus.addListener(GasNetwork::register);
        bus.addListener(Volatile::onConfig);
        bus.addListener(Volatile::commonSetup);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            Client.init(bus);
        }
    }

    private static void onConfig(ModConfigEvent event) {
        EngineConfig.CONFIG.onEvent(event);
        EngineClientConfig.CONFIG.onEvent(event);
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(LivingWindCompat::init);
        GasFiles.checkIds();
        GasFluids.link();
    }

    private static final class Client {
        private Client() {}

        static void init(IEventBus bus) {
            bus.addListener(GeneratedPack::onAddPacks);
            bus.addListener(GasFluidLooks::onRegister);
            bus.addListener(Client::setup);
        }

        private static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(
                    () -> ItemBlockRenderTypes.setRenderLayer(EngineBlocks.GAS_FLAME.get(), RenderType.cutout()));
        }
    }
}
