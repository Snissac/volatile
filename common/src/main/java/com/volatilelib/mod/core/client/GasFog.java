package com.volatilelib.mod.core.client;

import com.volatilelib.mod.api.GasLook;
import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.sim.GasRegistry;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Fog and screen overlay inside gas. The effect fades in and out when the camera crosses the border. */
public final class GasFog {
    /**
     * Updated every frame. {@code presence} goes from 0 outside to 1 inside. The last color and level are kept to fade
     * out.
     */
    private static float presence = 0f;

    private static float latchedRatio = 0f;
    private static final float[] gasColor = {0.47f, 0.67f, 0.78f};
    private static long lastNanos = 0L;

    /** Depth below the point where the camera entered the gas. The fog gets closer with depth. */
    private static boolean wasInGas = false;

    private static double entryY = 0.0;
    private static float depthRatio = 0f;

    private static final float EASE_RATE = 12f;

    private static void updateSmoothing() {
        long now = System.nanoTime();
        float dt = lastNanos == 0L ? 0f : Math.min((now - lastNanos) / 1_000_000_000f, 0.1f);
        lastNanos = now;

        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        Vec3 cameraPos = mc.gameRenderer.getMainCamera().getPosition();
        int gas = level != null ? gasAt(level, cameraPos) : 0;
        boolean inGas = gas != 0;
        if (inGas && !wasInGas) {
            entryY = cameraPos.y;
        }
        wasInGas = inGas;

        float target = 0f;
        if (gas != 0) {
            latchedRatio = ClientGasGrid.levelOf(ClientGasGrid.cellAt(level, cameraPos)) / 15f;
            float[] rgb = colorFor(gas);
            gasColor[0] = rgb[0];
            gasColor[1] = rgb[1];
            gasColor[2] = rgb[2];
            // Thin gas has a weaker effect
            target = GasRegistry.behavior(gas).look().fullAt();

            double depth = Math.max(0, entryY - cameraPos.y);
            depthRatio = (float) Math.min(1.0, depth / GasProperties.fogDepthRange);
        }

        // Called several times per frame, which is fine because the step depends on the elapsed time
        float k = 1f - (float) Math.exp(-EASE_RATE * dt);
        presence += (target - presence) * k;
        if (presence < 0.002f) {
            presence = 0f;
        }
    }

    /** Returns the fog color mixed with the color of the gas, or null outside gas. */
    @Nullable
    public static float[] color(float red, float green, float blue) {
        updateSmoothing();
        if (presence <= 0f) {
            return null;
        }
        return new float[] {
            lerp(red, gasColor[0], presence), lerp(green, gasColor[1], presence), lerp(blue, gasColor[2], presence)
        };
    }

    /** Returns the near and far distances of the fog, or null outside gas. */
    @Nullable
    public static float[] distances(float near, float far) {
        updateSmoothing();
        if (presence <= 0f || !GasProperties.fogDistanceEnabled) {
            return null;
        }
        // The fog gets closer with depth
        float gasFar = lerp(GasProperties.fogDistance, GasProperties.fogDistanceMin, depthRatio);
        return new float[] {lerp(near, 0f, presence), lerp(far, gasFar, presence)};
    }

    /** Draws a translucent overlay, like the vanilla one for water. */
    public static void draw(GuiGraphics graphics, int width, int height) {
        updateSmoothing();
        if (presence <= 0f) {
            return;
        }

        // From 10% to 40% opacity. Higher values hide the fog
        float alpha = presence * (0.10f + 0.30f * latchedRatio);
        int a = Math.round(alpha * 255f);
        int color = (a << 24)
                | ((int) (gasColor[0] * 255f) << 16)
                | ((int) (gasColor[1] * 255f) << 8)
                | (int) (gasColor[2] * 255f);

        graphics.fill(0, 0, width, height, color);
    }

    private static float lerp(float from, float to, float t) {
        return from + (to - from) * t;
    }

    private static int gasAt(Level level, Vec3 position) {
        if (!GasProperties.cameraEffectsEnabled) {
            return 0;
        }
        int gas = ClientGasGrid.gasOf(ClientGasGrid.cellAt(level, position));
        // Invisible gas must not give any hint
        return gas != 0 && GasRegistry.behavior(gas).look() != null ? gas : 0;
    }

    private static float[] colorFor(int gas) {
        GasLook look = GasRegistry.behavior(gas).look();
        if (look == null) {
            // Invisible gas is already filtered by gasAt
            return new float[] {0f, 0f, 0f};
        }
        return new float[] {look.fogRed(), look.fogGreen(), look.fogBlue()};
    }

    private GasFog() {}
}
