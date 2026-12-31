package com.volatilelib.mod.core.mc;

import com.volatilelib.mod.Volatile;
import com.volatilelib.mod.api.GasBehavior;
import com.volatilelib.mod.api.GasEffect;
import com.volatilelib.mod.api.GasProtection;
import com.volatilelib.mod.api.GasReading;
import com.volatilelib.mod.api.VolatileApi;
import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.platform.Platform;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Applies the effects of gas to entities, based on the gas at their eyes. Suffocation is applied every tick, and damage
 * and potions once per second. Entities in the {@code immune_to_gas} tag are ignored.
 */
public class GasExposure {
    private static final int DAMAGE_INTERVAL_TICKS = 20;

    /**
     * Air lost per tick. The game restores 4 per tick after this, so the result is 2 per tick, twice as fast as
     * underwater.
     */
    private static final int AIR_DRAIN = 6;

    private static final int NAUSEA_TICKS = 100;

    /** The vanilla drowning type plays a water sound. */
    private static final String ASPHYXIATION = Volatile.MODID + ":asphyxiation";

    private static final TagKey<EntityType<?>> IMMUNE =
            TagKey.create(Registries.ENTITY_TYPE, Platform.id(Volatile.MODID, "immune_to_gas"));

    /** Called before the vanilla tick. */
    public static void tick(LivingEntity entity) {
        Level level = entity.level();
        if (level.isClientSide() || !entity.isAlive()) {
            return;
        }
        if (entity instanceof Player player) {
            if (player.isCreative() || player.isSpectator()) {
                return;
            }
        } else if (!GasProperties.mobEffectsEnabled) {
            return;
        }

        BlockPos pos = GasStore.of((ServerLevel) level).cellAt(entity.getEyePosition());
        GasReading reading = VolatileApi.gasesAt((ServerLevel) level, pos);
        if (reading.isClean()) {
            return;
        }

        // Unbreathable gases are added together to drain the air only once
        List<GasReading.Gas> breathed = breathed(
                entity,
                reading.gases().stream()
                        .filter(gas -> affects(gas.behavior(), entity))
                        .toList());
        if (breathed.isEmpty()) {
            return;
        }
        int unbreathable = 0;
        for (GasReading.Gas gas : breathed) {
            if (!gas.behavior().breathable()) {
                unbreathable += Math.round(gas.fraction() * GasProperties.maxAmount);
            }
        }
        int percent = unbreathable * 100 / GasProperties.maxAmount;
        if (unbreathable > 0
                && entity instanceof Player
                && percent >= GasProperties.nauseaMinPercent
                && entity.tickCount % DAMAGE_INTERVAL_TICKS == 0
                && !coversFace(entity)) {
            entity.addEffect(new MobEffectInstance(MobEffects.CONFUSION, NAUSEA_TICKS, 0, false, false, true));
        }

        // Undead and water animals don't suffocate
        if (unbreathable > 0 && percent >= GasProperties.asphyxiaMinPercent && !entity.canBreatheUnderwater()) {
            // Same as vanilla drowning
            int air = entity.getAirSupply() - AIR_DRAIN;
            if (air <= -20) {
                entity.setAirSupply(0);
                entity.hurt(damage(level, ASPHYXIATION), 2.0f);
            } else {
                entity.setAirSupply(air);
            }
        }

        if (entity.tickCount % DAMAGE_INTERVAL_TICKS != 0) {
            return;
        }

        for (GasReading.Gas gas : breathed) {
            if (Platform.isExposureCanceled(entity, gas)) {
                continue;
            }
            GasBehavior behavior = gas.behavior();
            for (GasEffect effect : behavior.effects()) {
                if (gas.fraction() >= effect.minFraction()
                        && entity.tickCount / DAMAGE_INTERVAL_TICKS % effect.every() == 0
                        && effect.entities().has(entity.getType())) {
                    give(entity, effect);
                }
            }
            if (behavior.lethality() > 0f) {
                // Lethal gas
                entity.hurt(level.damageSources().magic(), behavior.lethality());
            }

            if (behavior.toxicity() > 0f) {
                // Vanilla poison can't kill. The amplifier has no limit, so compressed gas is worse
                int amplifier = Math.round(behavior.toxicity() * gas.fraction() * 2f);
                entity.addEffect(
                        new MobEffectInstance(MobEffects.POISON, DAMAGE_INTERVAL_TICKS + 40, amplifier, false, true));
            }
        }
    }

    /**
     * Returns whether a gas affects the entity. Golems and tagged entities are only affected if the gas lists them by
     * name.
     */
    private static boolean affects(GasBehavior gas, LivingEntity entity) {
        return gas.entities().has(entity.getType())
                && (!(entity instanceof AbstractGolem || entity.getType().is(IMMUNE))
                        || gas.entities().names(entity.getType()));
    }

    private static void give(LivingEntity entity, GasEffect effect) {
        if (effect.potion() != null) {
            MobEffectInstance potion = Platform.potion(effect.potion(), effect.ticks(), effect.amplifier());
            if (potion != null) {
                entity.addEffect(potion);
            }
        }
        if (effect.damage() > 0f) {
            entity.hurt(damage(entity.level(), effect.damageType()), effect.damage());
        }
        if (effect.fireSeconds() > 0) {
            Platform.setOnFire(entity, effect.fireSeconds());
        }
    }

    /** Returns the damage source, or magic if the type doesn't exist. */
    private static DamageSource damage(Level level, String type) {
        return level.registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolder(ResourceKey.create(Registries.DAMAGE_TYPE, Platform.id(type)))
                .map(DamageSource::new)
                .orElseGet(() -> level.damageSources().magic());
    }

    /** Returns the gases that are not blocked by a protection, and notifies the protections once per second. */
    private static List<GasReading.Gas> breathed(LivingEntity entity, List<GasReading.Gas> gases) {
        List<GasReading.Gas> left = gases;
        for (GasProtection protection : VolatileApi.protections()) {
            List<GasReading.Gas> blocked = null;
            for (GasReading.Gas gas : left) {
                if (protection.blocks(entity, gas)) {
                    if (blocked == null) {
                        blocked = new ArrayList<>(2);
                    }
                    blocked.add(gas);
                }
            }
            if (blocked == null) {
                continue;
            }
            left = new ArrayList<>(left);
            left.removeAll(blocked);
            if (entity.tickCount % DAMAGE_INTERVAL_TICKS == 0) {
                protection.onBlocked(entity, List.copyOf(blocked));
            }
        }
        return left;
    }

    private static boolean coversFace(LivingEntity entity) {
        for (GasProtection protection : VolatileApi.protections()) {
            if (protection.coversFace(entity)) {
                return true;
            }
        }
        return false;
    }

    private GasExposure() {}
}
