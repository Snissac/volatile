package com.volatilelib.mod.core.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.volatilelib.mod.api.RegisteredGas;
import com.volatilelib.mod.api.VolatileApi;
import com.volatilelib.mod.core.EngineConfig;
import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.mc.GasSpawner;
import com.volatilelib.mod.core.mc.GasStore;
import com.volatilelib.mod.core.sim.GasSection;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** The {@code /volatile} command. */
public final class GasCommand {
    private GasCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("volatile")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("get").executes(GasCommand::sendCurrentValues))
                .then(Commands.literal("set")
                        .then(intSetting("maxAmount", 1, Integer.MAX_VALUE, v -> GasProperties.maxAmount = v))
                        .then(intSetting("minAmount", 0, Integer.MAX_VALUE, v -> GasProperties.minAmount = v))
                        .then(floatSetting("diffusionRate", 0f, 5f, v -> GasProperties.diffusionRate = v))
                        .then(intSetting(
                                "dissipationRate", 0, Integer.MAX_VALUE, v -> GasProperties.dissipationRate = v))
                        .then(intSetting("openPocketRarity", 1, 100000, v -> GasProperties.openPocketRarity = v))
                        .then(intSetting("sealedPocketRarity", 1, 100000, v -> GasProperties.sealedPocketRarity = v))
                        .then(intSetting("sealedRadiusMin", 1, 15, v -> GasProperties.sealedRadiusMin = v))
                        .then(intSetting("sealedRadiusMax", 1, 15, v -> GasProperties.sealedRadiusMax = v))
                        .then(intSetting("sealedPressureMin", 1, 100000, v -> GasProperties.sealedPressureMin = v))
                        .then(intSetting("sealedPressureMax", 1, 100000, v -> GasProperties.sealedPressureMax = v))
                        .then(intSetting("geodeMinAmount", 1, Integer.MAX_VALUE, v -> GasProperties.geodeMinAmount = v))
                        .then(intSetting("geodeMaxAmount", 1, Integer.MAX_VALUE, v -> GasProperties.geodeMaxAmount = v))
                        .then(intSetting("emissionInterval", 1, 72000, v -> GasProperties.emissionInterval = v))
                        .then(intSetting("emissionSamples", 0, 4096, v -> GasProperties.emissionSamples = v))
                        .then(intSetting("chunkGasCap", 0, Integer.MAX_VALUE, v -> GasProperties.chunkGasCap = v))
                        .then(intSetting("autoIgnitionHeat", 1, 3000, v -> GasProperties.autoIgnitionHeat = v))
                        .then(floatSetting("daySwing", 0f, 50f, v -> GasProperties.daySwing = v))
                        .then(floatSetting("dayVariation", 0f, 50f, v -> GasProperties.dayVariation = v))
                        .then(floatSetting("shadeCooling", 0f, 50f, v -> GasProperties.shadeCooling = v))
                        .then(floatSetting("windStrength", 0f, 10f, v -> GasProperties.windStrength = v))
                        .then(floatSetting("fanStrength", 0f, 10f, v -> GasProperties.fanStrength = v))
                        .then(intSetting("heatCoolingShift", 1, 14, v -> GasProperties.heatCoolingShift = v))
                        .then(intSetting("maxFeltHeat", 0, 3000, v -> GasProperties.maxFeltHeat = v))
                        .then(intSetting("asphyxiaMinPercent", 0, 100, v -> GasProperties.asphyxiaMinPercent = v))
                        .then(intSetting("nauseaMinPercent", 0, 100, v -> GasProperties.nauseaMinPercent = v))
                        .then(boolSetting("emissionEnabled", v -> GasProperties.emissionEnabled = v))
                        .then(intSetting("tickInterval", 1, Integer.MAX_VALUE, v -> GasProperties.tickInterval = v))
                        .then(floatSetting("particles", 0f, 1f, v -> GasProperties.particleIntensity = v))
                        .then(boolSetting("worldGenEnabled", v -> GasProperties.worldGenEnabled = v))
                        .then(intSetting(
                                "worldGenMinAmount", 1, Integer.MAX_VALUE, v -> GasProperties.worldGenMinAmount = v))
                        .then(intSetting(
                                "worldGenMaxAmount", 1, Integer.MAX_VALUE, v -> GasProperties.worldGenMaxAmount = v))
                        .then(intSetting("drainRange", 0, 16, v -> GasProperties.drainSearchRange = v))
                        .then(boolSetting("mobEffectsEnabled", v -> GasProperties.mobEffectsEnabled = v))
                        .then(boolSetting("evenSpreadEnabled", v -> GasProperties.evenSpreadEnabled = v))
                        .then(boolSetting(
                                "proportionalSpreadEnabled", v -> GasProperties.proportionalSpreadEnabled = v))
                        .then(boolSetting("stratificationEnabled", v -> GasProperties.stratificationEnabled = v))
                        .then(intSetting("volatility", 1, 6, v -> GasProperties.volatility = v))
                        .then(intSetting("explosionThreshold", 0, 1000, v -> GasProperties.explosionThreshold = v)))
                .then(Commands.literal("spawn")
                        .then(Commands.argument("gas", ResourceLocationArgument.id())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(
                                        VolatileApi.gases().stream().map(RegisteredGas::blockId), builder))
                                .then(Commands.argument("amount", IntegerArgumentType.integer(1))
                                        .executes(GasCommand::spawnGas))))
                .then(Commands.literal("chunk").executes(GasCommand::describeChunk))
                .then(Commands.literal("total")
                        .executes(ctx -> countTotal(ctx, 16))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 64))
                                .executes(ctx -> countTotal(ctx, IntegerArgumentType.getInteger(ctx, "radius"))))));
    }

    private static int countTotal(CommandContext<CommandSourceStack> ctx, int radius) {
        CommandSourceStack source = ctx.getSource();
        try {
            ServerPlayer player = source.getPlayerOrException();
            ServerLevel level = source.getLevel();
            BlockPos center = player.blockPosition();
            BlockPos min = center.offset(-radius, -radius, -radius);
            BlockPos max = center.offset(radius, radius, radius);

            long total = 0;
            int cells = 0;
            GasStore store = GasStore.of(level);
            for (BlockPos checkPos : BlockPos.betweenClosed(min, max)) {
                GasSection section = store.grid.section(checkPos.getX(), checkPos.getY(), checkPos.getZ());
                int cellTotal =
                        section == null ? 0 : store.grid.cellTotal(checkPos.getX(), checkPos.getY(), checkPos.getZ());
                if (cellTotal > 0) {
                    total += cellTotal;
                    cells++;
                }
            }

            long finalTotal = total;
            int finalCells = cells;
            source.sendSuccess(
                    () -> Component.literal(
                            "[Volatile] radius " + radius + ": " + finalTotal + " gas in " + finalCells + " block(s)"),
                    false);
        } catch (Exception e) {
            source.sendFailure(Component.literal("This command must be run by a player."));
        }
        return 1;
    }

    private static int describeChunk(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        BlockPos pos = BlockPos.containing(source.getPosition());
        for (String line : GasStore.of(source.getLevel()).describeChunk(pos.getX(), pos.getY(), pos.getZ())) {
            source.sendSuccess(() -> Component.literal("[Volatile] " + line), false);
        }
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> intSetting(
            String name, int min, int max, IntConsumer apply) {
        return Commands.literal(name)
                .then(Commands.argument("value", IntegerArgumentType.integer(min, max))
                        .executes(ctx -> {
                            int value = IntegerArgumentType.getInteger(ctx, "value");
                            apply.accept(value);
                            return feedback(ctx.getSource(), name, value);
                        }));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> floatSetting(
            String name, float min, float max, Consumer<Float> apply) {
        return Commands.literal(name)
                .then(Commands.argument("value", FloatArgumentType.floatArg(min, max))
                        .executes(ctx -> {
                            float value = FloatArgumentType.getFloat(ctx, "value");
                            apply.accept(value);
                            return feedback(ctx.getSource(), name, value);
                        }));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> boolSetting(String name, Consumer<Boolean> apply) {
        return Commands.literal(name)
                .then(Commands.argument("value", BoolArgumentType.bool()).executes(ctx -> {
                    boolean value = BoolArgumentType.getBool(ctx, "value");
                    apply.accept(value);
                    return feedback(ctx.getSource(), name, value);
                }));
    }

    private static int feedback(CommandSourceStack source, String param, Object value) {
        EngineConfig.CONFIG.persist();
        source.sendSuccess(() -> Component.literal("[Volatile] " + param + " = " + value), true);
        return 1;
    }

    private static int sendCurrentValues(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.literal("[Volatile] " + EngineConfig.CONFIG.values()), false);

        try {
            ServerPlayer player = source.getPlayerOrException();
            BlockPos pos = player.blockPosition();
            int finalAmountHere = GasStore.of(source.getLevel()).grid.cellTotal(pos.getX(), pos.getY(), pos.getZ());
            source.sendSuccess(
                    () -> Component.literal("[Volatile] gas at " + pos.toShortString() + " = " + finalAmountHere),
                    false);
        } catch (Exception ignored) {
            // Not a player, so there is no position
        }
        return 1;
    }

    private static int spawnGas(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        ResourceLocation name = ResourceLocationArgument.getId(ctx, "gas");
        RegisteredGas gas = VolatileApi.gases().stream()
                .filter(registered -> registered.blockId().equals(name))
                .findFirst()
                .orElse(null);
        if (gas == null) {
            source.sendFailure(Component.literal("There is no gas '" + name + "'"));
            return 0;
        }
        BlockPos origin = BlockPos.containing(source.getPosition());
        GasSpawner.Result result = GasSpawner.spawnPocket(
                source.getLevel(), origin, gas.block(), IntegerArgumentType.getInteger(ctx, "amount"));
        source.sendSuccess(
                () -> Component.literal("[Volatile] " + name + " released at " + origin.toShortString() + " ("
                        + result.cellsFilled() + " block(s)"
                        + (result.remaining() > 0 ? ", " + result.remaining() + " did not fit" : "") + ")"),
                true);
        return result.cellsFilled();
    }
}
