package com.volatilelib.mod.core.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.volatilelib.mod.core.EngineClientConfig;
import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.client.GasClientState;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** The {@code /volatilevisual} client command. */
public class GasClientCommand {
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("volatilevisual")
                .then(Commands.literal("hide").executes(ctx -> setVisible(ctx, false)))
                .then(Commands.literal("show").executes(ctx -> setVisible(ctx, true)))
                .then(Commands.literal("get").executes(GasClientCommand::sendCurrentValues))
                .then(Commands.literal("fogDistance")
                        .then(Commands.argument("value", FloatArgumentType.floatArg(2f, 128f))
                                .executes(ctx -> {
                                    GasProperties.fogDistance = FloatArgumentType.getFloat(ctx, "value");
                                    return feedback(ctx, "fogDistance", GasProperties.fogDistance);
                                })))
                .then(Commands.literal("fogDistanceMin")
                        .then(Commands.argument("value", FloatArgumentType.floatArg(2f, 128f))
                                .executes(ctx -> {
                                    GasProperties.fogDistanceMin = FloatArgumentType.getFloat(ctx, "value");
                                    return feedback(ctx, "fogDistanceMin", GasProperties.fogDistanceMin);
                                })))
                .then(Commands.literal("fogDepthRange")
                        .then(Commands.argument("value", FloatArgumentType.floatArg(1f, 128f))
                                .executes(ctx -> {
                                    GasProperties.fogDepthRange = FloatArgumentType.getFloat(ctx, "value");
                                    return feedback(ctx, "fogDepthRange", GasProperties.fogDepthRange);
                                })))
                .then(Commands.literal("fogDistanceEnabled")
                        .then(Commands.argument("value", BoolArgumentType.bool())
                                .executes(ctx -> {
                                    GasProperties.fogDistanceEnabled = BoolArgumentType.getBool(ctx, "value");
                                    return feedback(ctx, "fogDistanceEnabled", GasProperties.fogDistanceEnabled);
                                })))
                .then(Commands.literal("opacityScale")
                        .then(Commands.argument(
                                        "value", com.mojang.brigadier.arguments.FloatArgumentType.floatArg(0f, 4f))
                                .executes(ctx -> {
                                    GasProperties.opacityScale =
                                            com.mojang.brigadier.arguments.FloatArgumentType.getFloat(ctx, "value");
                                    return feedback(ctx, "opacityScale", GasProperties.opacityScale);
                                })))
                .then(Commands.literal("nauseaStrength")
                        .then(Commands.argument(
                                        "value", com.mojang.brigadier.arguments.FloatArgumentType.floatArg(0f, 1f))
                                .executes(ctx -> {
                                    GasProperties.nauseaStrength =
                                            com.mojang.brigadier.arguments.FloatArgumentType.getFloat(ctx, "value");
                                    return feedback(ctx, "nauseaStrength", GasProperties.nauseaStrength);
                                })))
                .then(Commands.literal("cameraEffectsEnabled")
                        .then(Commands.argument("value", BoolArgumentType.bool())
                                .executes(ctx -> {
                                    GasProperties.cameraEffectsEnabled = BoolArgumentType.getBool(ctx, "value");
                                    return feedback(ctx, "cameraEffectsEnabled", GasProperties.cameraEffectsEnabled);
                                }))));
    }

    private static int setVisible(CommandContext<CommandSourceStack> ctx, boolean visible) {
        GasClientState.showTexture = visible;
        Minecraft.getInstance().levelRenderer.allChanged();
        ctx.getSource().sendSuccess(() -> Component.literal("[Volatile] gas " + (visible ? "shown" : "hidden")), false);
        return 1;
    }

    private static int feedback(CommandContext<CommandSourceStack> ctx, String param, Object value) {
        EngineClientConfig.CONFIG.persist();
        ctx.getSource().sendSuccess(() -> Component.literal("[Volatile] " + param + " = " + value), false);
        return 1;
    }

    private static int sendCurrentValues(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource()
                .sendSuccess(
                        () -> Component.literal(String.format(
                                Locale.ROOT,
                                "[Volatile] fogDistance=%.1f fogDistanceMin=%.1f fogDepthRange=%.1f fogDistanceEnabled=%b opacityScale=%.2f nauseaStrength=%.2f cameraEffectsEnabled=%b",
                                GasProperties.fogDistance,
                                GasProperties.fogDistanceMin,
                                GasProperties.fogDepthRange,
                                GasProperties.fogDistanceEnabled,
                                GasProperties.opacityScale,
                                GasProperties.nauseaStrength,
                                GasProperties.cameraEffectsEnabled)),
                        false);
        return 1;
    }

    private GasClientCommand() {}
}
