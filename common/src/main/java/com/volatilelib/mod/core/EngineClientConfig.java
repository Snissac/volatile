package com.volatilelib.mod.core;

import com.volatilelib.mod.core.platform.ConfigFile;

/** Rendering options, in {@code config/volatile_lib-client.toml}. Changed with {@code /volatilevisual}. */
public final class EngineClientConfig {
    public static final ConfigFile CONFIG = new ConfigFile();

    static {
        CONFIG.decimal(
                "fogDistance",
                "View distance, in blocks, right at the surface of the gas",
                2.0,
                128.0,
                () -> GasProperties.fogDistance,
                value -> GasProperties.fogDistance = value);
        CONFIG.decimal(
                "fogDistanceMin",
                "View distance after going down fogDepthRange blocks into the gas",
                2.0,
                128.0,
                () -> GasProperties.fogDistanceMin,
                value -> GasProperties.fogDistanceMin = value);
        CONFIG.decimal(
                "fogDepthRange",
                "Blocks down into the gas until the view distance reaches fogDistanceMin",
                1.0,
                128.0,
                () -> GasProperties.fogDepthRange,
                value -> GasProperties.fogDepthRange = value);
        CONFIG.flag(
                "fogDistanceEnabled",
                "Gas shortens the view distance while the camera is inside it (needs cameraEffectsEnabled)",
                () -> GasProperties.fogDistanceEnabled,
                value -> GasProperties.fogDistanceEnabled = value);
        CONFIG.flag(
                "cameraEffectsEnabled",
                "Fog and screen tint while the camera is inside gas",
                () -> GasProperties.cameraEffectsEnabled,
                value -> GasProperties.cameraEffectsEnabled = value);
        CONFIG.decimal(
                "nauseaStrength",
                "How much nausea from gas can warp the screen, from 0 to 1 (1 = like vanilla)",
                0.0,
                1.0,
                () -> GasProperties.nauseaStrength,
                value -> GasProperties.nauseaStrength = value);
        CONFIG.decimal(
                "opacityScale",
                "Multiplies the opacity of every gas on screen",
                0.0,
                4.0,
                () -> GasProperties.opacityScale,
                value -> GasProperties.opacityScale = value);
        CONFIG.close();
    }

    private EngineClientConfig() {}
}
