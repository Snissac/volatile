package com.volatilelib.mod.core.platform;

import com.volatilelib.mod.Volatile;
import com.volatilelib.mod.api.GasDissipatedEvent;
import com.volatilelib.mod.api.GasExposureEvent;
import com.volatilelib.mod.api.GasReaction;
import com.volatilelib.mod.api.GasReactionEvent;
import com.volatilelib.mod.api.GasReading;
import com.volatilelib.mod.api.GasStack;
import java.nio.file.Files;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.ModLoader;
import net.minecraftforge.fml.ModLoadingStage;
import net.minecraftforge.fml.ModLoadingWarning;

/** Loader and version specific code. Each loader has its own copy of this package with the same methods. */
public final class Platform {
    private Platform() {}

    public static ResourceLocation id(String id) {
        return new ResourceLocation(id);
    }

    public static ResourceLocation id(String namespace, String path) {
        return new ResourceLocation(namespace, path);
    }

    public static boolean isLoaded(String mod) {
        return ModList.get().isLoaded(mod);
    }

    /** Returns whether a mod has this file in its assets. */
    public static boolean hasAsset(ResourceLocation id) {
        var mod = ModList.get().getModFileById(id.getNamespace());
        return mod != null && Files.exists(mod.getFile().findResource("assets", id.getNamespace(), id.getPath()));
    }

    public static void warnOnTitleScreen(String key, Object... args) {
        ModLoader.get()
                .addWarning(new ModLoadingWarning(
                        ModList.get()
                                .getModContainerById(Volatile.MODID)
                                .orElseThrow()
                                .getModInfo(),
                        ModLoadingStage.CONSTRUCT,
                        key,
                        args));
    }

    // ---------------------------------------------------------------- API events

    public static void dissipated(ServerLevel level, BlockPos pos, GasStack gas, int cause) {
        MinecraftForge.EVENT_BUS.post(
                new GasDissipatedEvent(level, pos, gas, GasDissipatedEvent.Cause.values()[cause]));
    }

    public static boolean isExposureCanceled(LivingEntity entity, GasReading.Gas gas) {
        return MinecraftForge.EVENT_BUS.post(new GasExposureEvent(entity, gas));
    }

    public static boolean isReactionCanceled(
            ServerLevel level, BlockPos pos, BlockState state, String gas, GasReaction reaction) {
        return MinecraftForge.EVENT_BUS.post(new GasReactionEvent(level, pos, state, gas, reaction));
    }

    // ---------------------------------------------------------------- Game

    /** Returns null if the effect doesn't exist. */
    @Nullable
    public static MobEffectInstance potion(String id, int ticks, int amplifier) {
        MobEffect effect = BuiltInRegistries.MOB_EFFECT.get(id(id));
        return effect == null ? null : new MobEffectInstance(effect, ticks, amplifier, false, true);
    }

    public static void setOnFire(LivingEntity entity, int seconds) {
        entity.setSecondsOnFire(seconds);
    }

    /** Returns the tag stored by {@link #writeItem}, or null. */
    @Nullable
    public static CompoundTag readItem(ItemStack stack, String key) {
        return stack.getTagElement(key);
    }

    /** Stores a tag in the item. Null removes it, so that the item can stack again. */
    public static void writeItem(ItemStack stack, String key, CompoundTag data) {
        if (data == null) {
            stack.removeTagKey(key);
        } else {
            stack.addTagElement(key, data);
        }
    }
}
