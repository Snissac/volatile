package com.volatilelib.mod;

import com.volatilelib.mod.api.GasCapabilities;
import com.volatilelib.mod.api.GasFiles;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLPaths;

/** Main class of the mod. Mods that add gases should only use the {@code api} package. */
@Mod(Volatile.MODID)
public final class Volatile {
    public static final String MODID = "volatile_lib";

    /** Early Forge 47.x builds don't pass a context to the constructor. */
    @SuppressWarnings("removal")
    public Volatile() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, EngineConfig.CONFIG.spec());
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, EngineClientConfig.CONFIG.spec());
        GasFiles.useFolder(FMLPaths.CONFIGDIR.get().resolve(MODID).resolve("gases"));
        EngineBlocks.BLOCKS.attach(bus);
        EngineBlockEntities.BLOCK_ENTITIES.attach(bus);
        EngineSounds.SOUNDS.attach(bus);
        EngineFeatures.FEATURES.attach(bus);
        EngineTabs.TABS.attach(bus);
        bus.addListener(GasRegistration::onRegister);
        bus.addListener(GasCapabilities::onRegister);
        bus.addListener(Volatile::onConfig);
        bus.addListener(Volatile::commonSetup);
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> Client.init(bus));
    }

    private static void onConfig(ModConfigEvent event) {
        EngineConfig.CONFIG.onEvent(event);
        EngineClientConfig.CONFIG.onEvent(event);
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(GasNetwork::register);
        event.enqueueWork(LivingWindCompat::init);
        GasFiles.checkIds();
        GasFluids.link();
    }

    private static final class Client {
        private Client() {}

        static void init(IEventBus bus) {
            bus.addListener(GeneratedPack::onAddPacks);
            bus.addListener(Client::setup);
        }

        private static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(
                    () -> ItemBlockRenderTypes.setRenderLayer(EngineBlocks.GAS_FLAME.get(), RenderType.cutout()));
        }
    }
}
