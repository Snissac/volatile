package com.volatilelib.mod.core.client;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.volatilelib.mod.Volatile;
import com.volatilelib.mod.core.command.GasClientCommand;
import com.volatilelib.mod.core.platform.Platform;
import java.io.IOException;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Client event handlers. */
@EventBusSubscriber(modid = Volatile.MODID, value = Dist.CLIENT)
public final class ClientEvents {
    private ClientEvents() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        GasNauseaLimiter.tick();
        GasSuffocationOverlay.tick();
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel().isClientSide() && event.getChunk() instanceof LevelChunk chunk) {
            ClientGasGrid.onChunkLoad(chunk.getPos());
        }
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel().isClientSide() && event.getChunk() instanceof LevelChunk chunk) {
            ClientGasGrid.onChunkUnload(chunk.getPos());
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            ClientGasGrid.clear();
            GasVolumeRenderer.clear();
        }
    }

    /**
     * The camera matrices are captured at AFTER_SKY and the gas is drawn at AFTER_LEVEL. The depth is copied before and
     * after the translucent blocks, to draw gas behind glass.
     */
    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            GasVolumeRenderer.captureMatrices(event.getModelViewMatrix(), event.getProjectionMatrix());
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            GasVolumeRenderer.captureOpaqueDepth();
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            GasVolumeRenderer.captureTranslucentDepth();
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            GasVolumeRenderer.render(
                    event.getCamera().getPosition(), event.getPartialTick().getGameTimeDeltaPartialTick(false));
        }
    }

    @SubscribeEvent
    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        float[] color = GasFog.color(event.getRed(), event.getGreen(), event.getBlue());
        if (color != null) {
            event.setRed(color[0]);
            event.setGreen(color[1]);
            event.setBlue(color[2]);
        }
    }

    @SubscribeEvent
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        float[] distances = GasFog.distances(event.getNearPlaneDistance(), event.getFarPlaneDistance());
        if (distances != null) {
            event.setNearPlaneDistance(distances[0]);
            event.setFarPlaneDistance(distances[1]);
            event.setFogShape(FogShape.SPHERE);
            // NeoForge ignores the new distances unless the event is canceled
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        GasFog.draw(
                event.getGuiGraphics(),
                event.getGuiGraphics().guiWidth(),
                event.getGuiGraphics().guiHeight());
    }

    @SubscribeEvent
    public static void onGuiLayer(RenderGuiLayerEvent.Pre event) {
        if (event.getName().equals(VanillaGuiLayers.AIR_LEVEL) && GasSuffocationOverlay.hidesBubbles()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onExplosionSound(PlaySoundEvent event) {
        if (GasExplosionSound.hides(event.getOriginalSound())) {
            event.setSound(null);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDistantSound(PlaySoundEvent event) {
        SoundInstance far = GasFarSounds.swap(event.getSound(), event.getEngine().soundManager);
        if (far != null) {
            event.setSound(far);
        }
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        GasClientCommand.register(event.getDispatcher());
    }

    /** Mod bus event handlers. */
    @EventBusSubscriber(modid = Volatile.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Setup {
        private Setup() {}

        @SubscribeEvent
        public static void onRegisterShaders(RegisterShadersEvent event) throws IOException {
            event.registerShader(
                    new ShaderInstance(
                            event.getResourceProvider(),
                            Platform.id(Volatile.MODID, "gas_volume"),
                            DefaultVertexFormat.POSITION),
                    GasVolumeRenderer::useShader);
        }

        @SubscribeEvent
        public static void onRegisterLayers(RegisterGuiLayersEvent event) {
            event.registerAboveAll(
                    Platform.id(Volatile.MODID, "gas_suffocation"),
                    (graphics, partialTick) ->
                            GasSuffocationOverlay.draw(graphics, graphics.guiWidth(), graphics.guiHeight()));
        }
    }
}
