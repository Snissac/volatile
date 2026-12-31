package com.volatilelib.mod.core.platform;

import com.volatilelib.mod.Volatile;
import com.volatilelib.mod.api.GasDissipatedEvent;
import com.volatilelib.mod.api.GasExposureEvent;
import com.volatilelib.mod.api.GasReaction;
import com.volatilelib.mod.api.GasReactionEvent;
import com.volatilelib.mod.api.GasReading;
import com.volatilelib.mod.api.GasStack;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.neoforge.common.NeoForge;

/** Loader and version specific code. Each loader has its own copy of this package with the same methods. */
public final class Platform {
    private Platform() {}

    public static ResourceLocation id(String id) {
        return ResourceLocation.parse(id);
    }

    public static ResourceLocation id(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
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
        // The first two arguments are the mod and the loading stage, so {2} is the first one here
        Object[] all = Stream.concat(Stream.of(Volatile.MODID, "construct"), Arrays.stream(args))
                .toArray();
        ModLoader.addLoadingIssue(ModLoadingIssue.warning(key, all)
                .withAffectedMod(ModList.get()
                        .getModContainerById(Volatile.MODID)
                        .orElseThrow()
                        .getModInfo()));
    }

    // ---------------------------------------------------------------- API events

    public static void dissipated(ServerLevel level, BlockPos pos, GasStack gas, int cause) {
        NeoForge.EVENT_BUS.post(new GasDissipatedEvent(level, pos, gas, GasDissipatedEvent.Cause.values()[cause]));
    }

    public static boolean isExposureCanceled(LivingEntity entity, GasReading.Gas gas) {
        return NeoForge.EVENT_BUS.post(new GasExposureEvent(entity, gas)).isCanceled();
    }

    public static boolean isReactionCanceled(
            ServerLevel level, BlockPos pos, BlockState state, String gas, GasReaction reaction) {
        return NeoForge.EVENT_BUS
                .post(new GasReactionEvent(level, pos, state, gas, reaction))
                .isCanceled();
    }

    // ---------------------------------------------------------------- Game

    /** Returns null if the effect doesn't exist. */
    @Nullable
    public static MobEffectInstance potion(String id, int ticks, int amplifier) {
        return BuiltInRegistries.MOB_EFFECT
                .getHolder(id(id))
                .map(effect -> new MobEffectInstance(effect, ticks, amplifier, false, true))
                .orElse(null);
    }

    public static void setOnFire(LivingEntity entity, int seconds) {
        entity.igniteForSeconds(seconds);
    }

    /** Returns the tag stored by {@link #writeItem}, or null. */
    @Nullable
    public static CompoundTag readItem(ItemStack stack, String key) {
        CompoundTag tag =
                stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return tag.contains(key, Tag.TAG_COMPOUND) ? tag.getCompound(key) : null;
    }

    /** Stores a tag in the item. Null removes it, so that the item can stack again. */
    public static void writeItem(ItemStack stack, String key, CompoundTag data) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            if (data == null) {
                tag.remove(key);
            } else {
                tag.put(key, data);
            }
        });
    }
}
