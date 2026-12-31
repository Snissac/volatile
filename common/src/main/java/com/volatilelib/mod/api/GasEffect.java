package com.volatilelib.mod.api;

import com.volatilelib.mod.gas.IdList;

/**
 * An effect applied once per second to entities that breathe the gas.
 *
 * <pre>{@code
 * GasEffect.potion("minecraft:speed", 2, 10).entities("minecraft:player").minFraction(0.3f)
 * GasEffect.damage(4f).entities("#minecraft:raiders", "!minecraft:witch").every(5)
 * }</pre>
 *
 * <p>Ids are strings because gases are created before the registries are filled.
 *
 * @param entities the affected entities, or empty for all that the gas affects
 * @param minFraction the share of the block, from 0 to 1, that the gas needs to fill
 * @param every the interval between two applications, in seconds
 * @param potion the id of the potion effect, or null for none
 * @param amplifier the level of the potion minus 1
 * @param ticks the duration of the potion
 * @param damage the damage in half hearts, or 0 for none
 * @param damageType the id of the damage type
 * @param fireSeconds the duration of the fire in seconds, or 0 for none
 */
public record GasEffect(
        IdList entities,
        float minFraction,
        int every,
        String potion,
        int amplifier,
        int ticks,
        float damage,
        String damageType,
        int fireSeconds) {
    /** Default damage type. */
    public static final String DEFAULT_DAMAGE = "minecraft:magic";

    static final GasEffect NOTHING = new GasEffect(IdList.ANY, 0f, 1, null, 0, 0, 0f, DEFAULT_DAMAGE, 0);

    /** Creates a potion effect. Levels start at 1, as displayed in game. */
    public static GasEffect potion(String effect, int level, int seconds) {
        return NOTHING.withPotion(effect, level - 1, seconds * 20);
    }

    /** Creates a damage effect, in half hearts. */
    public static GasEffect damage(float damage) {
        return NOTHING.withDamage(damage, DEFAULT_DAMAGE);
    }

    /** Creates an effect that sets the entity on fire. */
    public static GasEffect fire(int seconds) {
        return NOTHING.withFire(seconds);
    }

    /** Sets the affected entities, by id or tag. Prefix an entry with {@code !} to exclude it. */
    public GasEffect entities(String... entities) {
        return entities(IdList.of(entities));
    }

    GasEffect entities(IdList entities) {
        return new GasEffect(entities, minFraction, every, potion, amplifier, ticks, damage, damageType, fireSeconds);
    }

    /** Sets the share of the block, from 0 to 1, that the gas needs to fill. */
    public GasEffect minFraction(float minFraction) {
        return new GasEffect(entities, minFraction, every, potion, amplifier, ticks, damage, damageType, fireSeconds);
    }

    /** Sets the interval between two applications, in seconds. */
    public GasEffect every(int seconds) {
        return new GasEffect(
                entities, minFraction, Math.max(1, seconds), potion, amplifier, ticks, damage, damageType, fireSeconds);
    }

    /** Sets the damage type, such as {@code minecraft:on_fire}. */
    public GasEffect damageType(String damageType) {
        return withDamage(damage, damageType);
    }

    GasEffect withPotion(String potion, int amplifier, int ticks) {
        return new GasEffect(entities, minFraction, every, potion, amplifier, ticks, damage, damageType, fireSeconds);
    }

    GasEffect withDamage(float damage, String damageType) {
        return new GasEffect(entities, minFraction, every, potion, amplifier, ticks, damage, damageType, fireSeconds);
    }

    GasEffect withFire(int fireSeconds) {
        return new GasEffect(entities, minFraction, every, potion, amplifier, ticks, damage, damageType, fireSeconds);
    }

    boolean doesNothing() {
        return potion == null && damage <= 0f && fireSeconds <= 0;
    }
}
