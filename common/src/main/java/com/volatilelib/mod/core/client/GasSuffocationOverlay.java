package com.volatilelib.mod.core.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.volatilelib.mod.core.platform.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;

/** Darkens the screen as the player suffocates in gas. Replaces the air bubbles, except underwater. */
public final class GasSuffocationOverlay {
    private static final ResourceLocation VIGNETTE = Platform.id("textures/misc/vignette.png");

    private static final int LINGER_TICKS = 200;

    /** The share of the air supply below which the edges darken. */
    private static final float DARKENING_START_AIR = 0.7f;

    /** The point at which the whole screen starts to darken. */
    private static final float BLACKOUT_FROM = 0.5f;

    private static int gasTicks;

    private GasSuffocationOverlay() {}

    private static boolean active(LocalPlayer player) {
        return gasTicks > 0
                && player.getAirSupply() < player.getMaxAirSupply()
                && !player.isEyeInFluid(FluidTags.WATER);
    }

    private static float deficit(LocalPlayer player) {
        float air = Math.max(0, player.getAirSupply()) / (float) player.getMaxAirSupply();
        return Math.min(1f, Math.max(0f, 1f - air));
    }

    public static void tick() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        if (ClientGasGrid.cellAt(player.level(), player.getEyePosition()) != 0) {
            gasTicks = LINGER_TICKS;
        } else if (gasTicks > 0) {
            gasTicks--;
        }
    }

    /** Returns whether the air bubbles should be hidden. */
    public static boolean hidesBubbles() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && active(player);
    }

    public static void draw(GuiGraphics graphics, int width, int height) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !active(player)) {
            return;
        }
        // 0 at DARKENING_START_AIR and 1 without air
        float deficit = Math.max(0f, (deficit(player) - (1f - DARKENING_START_AIR)) / DARKENING_START_AIR);
        if (deficit <= 0f) {
            return;
        }
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
        graphics.setColor(deficit, deficit, deficit, 1f);
        graphics.blit(VIGNETTE, 0, 0, -90, 0f, 0f, width, height, width, height);
        graphics.setColor(1f, 1f, 1f, 1f);
        RenderSystem.defaultBlendFunc();
        if (deficit > BLACKOUT_FROM) {
            float black = Math.min(1f, (deficit - BLACKOUT_FROM) / (1f - BLACKOUT_FROM));
            graphics.fill(0, 0, width, height, Math.round(black * 255f) << 24);
        }
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }
}
