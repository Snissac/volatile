package com.volatilelib.mod.api;

import com.volatilelib.mod.gas.BlockText;
import com.volatilelib.mod.gas.IdList;

/**
 * A change that a gas causes in the blocks it touches.
 *
 * <pre>{@code
 * GasReaction.on("#minecraft:leaves").gas("mymod:smog").becomes("minecraft:air").seconds(120)
 * GasReaction.on("#minecraft:leaves").gas("mymod:smoke").consumes(50).releases("mymod:oxygen")
 * GasReaction.on("#minecraft:candles[lit=true]").gas("mymod:smoke").becomes("[lit=false]").seconds(5)
 * }</pre>
 *
 * <p>Register with {@link VolatileApi#registerReaction}, or with a datapack in {@code data/<mod>/gas_reactions}.
 *
 * @param blocks the blocks that react
 * @param gases the gases that react
 * @param seconds the average time to react, with one side touching gas
 * @param minFraction the share of the gas block needed to react
 * @param becomes the resulting block, or null to keep it
 * @param drops whether a block that becomes air drops its items
 * @param consumes the volume consumed by each reaction
 * @param releases the gas released in place of the consumed one, or null
 * @param grow whether the plant grows
 */
public record GasReaction(
        IdList blocks,
        IdList gases,
        int seconds,
        float minFraction,
        String becomes,
        boolean drops,
        int consumes,
        String releases,
        boolean grow) {
    static GasReaction on(IdList blocks) {
        return new GasReaction(blocks, IdList.ANY, 60, 0f, null, false, 0, null, false);
    }

    /** Creates a reaction for these blocks. Takes ids and tags, optionally with a state. */
    public static GasReaction on(String... blocks) {
        return on(IdList.ofBlocks(blocks));
    }

    /** Sets the gases that react. Prefix an entry with {@code !} to exclude it. By default, all of them. */
    public GasReaction gas(String... gases) {
        return gas(IdList.of(gases));
    }

    GasReaction gas(IdList gases) {
        return new GasReaction(blocks, gases, seconds, minFraction, becomes, drops, consumes, releases, grow);
    }

    /** Sets the average time to react, for one side of the block touching gas. More sides react faster. */
    public GasReaction seconds(int seconds) {
        return new GasReaction(
                blocks, gases, Math.max(1, seconds), minFraction, becomes, drops, consumes, releases, grow);
    }

    /** Sets the share of the gas block, from 0 to 1, needed to react. */
    public GasReaction minFraction(float minFraction) {
        return new GasReaction(blocks, gases, seconds, minFraction, becomes, drops, consumes, releases, grow);
    }

    /**
     * Sets the resulting block. Shared properties are kept. A state alone, such as {@code [lit=false]}, changes the
     * original block.
     */
    public GasReaction becomes(String block) {
        BlockText.of(block);
        return new GasReaction(blocks, gases, seconds, minFraction, block, drops, consumes, releases, grow);
    }

    /** Breaks the block and drops its items. */
    public GasReaction breaks() {
        return new GasReaction(blocks, gases, seconds, minFraction, "minecraft:air", true, consumes, releases, grow);
    }

    /** Sets the gas consumed by each reaction. It doesn't happen if there is less than that. */
    public GasReaction consumes(int volume) {
        return new GasReaction(
                blocks, gases, seconds, minFraction, becomes, drops, Math.max(0, volume), releases, grow);
    }

    /** Sets the gas released in place of the consumed one. */
    public GasReaction releases(String gas) {
        return new GasReaction(blocks, gases, seconds, minFraction, becomes, drops, consumes, gas, grow);
    }

    /** Grows the plant, like a random tick. */
    public GasReaction grows() {
        return new GasReaction(blocks, gases, seconds, minFraction, becomes, drops, consumes, releases, true);
    }
}
