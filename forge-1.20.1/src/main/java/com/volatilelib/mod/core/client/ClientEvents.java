package com.volatilelib.mod.core.client;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.volatilelib.mod.Volatile;
import com.volatilelib.mod.core.command.GasClientCommand;
import java.io.IOException;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client event handlers. */
@Mod.EventBusSubscriber(modid = Volatile.MODID, value = Dist.CLIENT)
public final class ClientEvents {
    private ClientEvents() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            GasNauseaLimiter.tick();
            GasSuffocationOverlay.tick();
        }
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
            GasVolumeRenderer.captureMatrices(event.getPoseStack().last().pose(), event.getProjectionMatrix());
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            GasVolumeRenderer.captureOpaqueDepth();
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            GasVolumeRenderer.captureTranslucentDepth();
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            GasVolumeRenderer.render(event.getCamera().getPosition(), event.getPartialTick());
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
            // Forge ignores the new distances unless the event is canceled
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        GasFog.draw(
                event.getGuiGraphics(),
                event.getWindow().getGuiScaledWidth(),
                event.getWindow().getGuiScaledHeight());
    }

    @SubscribeEvent
    public static void onOverlay(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay().id().equals(VanillaGuiOverlay.AIR_LEVEL.id()) && GasSuffocationOverlay.hidesBubbles()) {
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
    @Mod.EventBusSubscriber(modid = Volatile.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Setup {
        private Setup() {}

        @SubscribeEvent
        public static void onRegisterShaders(RegisterShadersEvent event) throws IOException {
            event.registerShader(
                    new ShaderInstance(
                            event.getResourceProvider(),
                            new ResourceLocation(Volatile.MODID, "gas_volume"),
                            DefaultVertexFormat.POSITION),
                    GasVolumeRenderer::useShader);
        }

        @SubscribeEvent
        public static void onRegisterOverlays(RegisterGuiOverlaysEvent event) {
            event.registerAboveAll(
                    "gas_suffocation",
                    (gui, graphics, partialTick, width, height) -> GasSuffocationOverlay.draw(graphics, width, height));
        }
    }
}
