package com.volatilelib.mod.gas;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;

/**
 * A list of ids and tags of blocks, entities, fluids or biomes. Entries starting with {@code !} are excluded. An empty
 * list matches everything, and so does a list with only exclusions, except for them.
 *
 * <p>Lists created with {@link #ofBlocks} also accept states, such as {@code minecraft:wheat[age=7]} or
 * {@code #minecraft:candles[lit=true]}.
 */
public final class IdList {
    public static final IdList ANY = new IdList(List.of(), false);

    private static final class Entry {
        final ResourceLocation id;
        final boolean isTag;
        final BlockText block;

        TagKey<?> tag;

        Entry(String text, boolean blocks) {
            block = blocks ? BlockText.of(text) : new BlockText(text, Map.of());
            isTag = block.id().startsWith("#");
            id = ResourceLocation.tryParse(isTag ? block.id().substring(1) : block.id());
            if (id == null || id.getPath().isEmpty()) {
                throw new IllegalArgumentException("Not an id or a #tag: \"" + text + "\"");
            }
        }

        @SuppressWarnings("unchecked")
        <T> boolean matches(Holder<T> holder, ResourceKey<? extends Registry<T>> registry) {
            if (!isTag) {
                return holder.is(id);
            }
            TagKey<?> key = tag;
            if (key == null || key.registry() != registry) {
                key = TagKey.create(registry, id);
                tag = key;
            }
            return holder.is((TagKey<T>) key);
        }
    }

    private final List<String> text;
    private final List<Entry> only = new ArrayList<>();
    private final List<Entry> except = new ArrayList<>();

    private IdList(List<String> text, boolean blocks) {
        this.text = text;
        for (String entry : text) {
            if (entry.startsWith("!")) {
                except.add(new Entry(entry.substring(1), blocks));
            } else {
                only.add(new Entry(entry, blocks));
            }
        }
    }

    /** Parses the entries. Throws if one of them is invalid. */
    public static IdList of(String... entries) {
        return of(List.of(entries));
    }

    public static IdList of(List<String> entries) {
        return entries.isEmpty() ? ANY : new IdList(List.copyOf(entries), false);
    }

    public static IdList ofBlocks(String... entries) {
        return ofBlocks(List.of(entries));
    }

    public static IdList ofBlocks(List<String> entries) {
        return entries.isEmpty() ? ANY : new IdList(List.copyOf(entries), true);
    }

    public <T> boolean has(Holder<T> holder, ResourceKey<? extends Registry<T>> registry) {
        return (only.isEmpty() || anyMatches(only, holder, registry)) && !anyMatches(except, holder, registry);
    }

    private static <T> boolean anyMatches(
            List<Entry> entries, Holder<T> holder, ResourceKey<? extends Registry<T>> registry) {
        for (Entry entry : entries) {
            if (entry.matches(holder, registry)) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    public boolean has(EntityType<?> type) {
        return has(type.builtInRegistryHolder(), Registries.ENTITY_TYPE);
    }

    /** Returns whether the type is listed. Unlike {@code matches}, an empty list returns false. */
    @SuppressWarnings("deprecation")
    public boolean names(EntityType<?> type) {
        return anyMatches(only, type.builtInRegistryHolder(), Registries.ENTITY_TYPE);
    }

    public boolean has(BlockState block) {
        return (only.isEmpty() || anyMatches(only, block)) && !anyMatches(except, block);
    }

    private static boolean anyMatches(List<Entry> entries, BlockState block) {
        return entries.stream()
                .anyMatch(entry ->
                        entry.matches(block.getBlockHolder(), Registries.BLOCK) && entry.block.hasState(block));
    }

    @SuppressWarnings("deprecation")
    public boolean has(Fluid fluid) {
        return has(fluid.builtInRegistryHolder(), Registries.FLUID);
    }

    /** Returns whether the name of a gas matches. Gases have no tags. */
    public boolean hasName(String name) {
        return (only.isEmpty() || namesIt(only, name)) && !namesIt(except, name);
    }

    private static boolean namesIt(List<Entry> entries, String name) {
        return entries.stream()
                .anyMatch(entry -> !entry.isTag && entry.id.toString().equals(name));
    }

    /** Reports the properties that the listed blocks don't have. Tags are not checked. */
    public void checkStates(Function<ResourceLocation, Block> blocks, List<String> problems) {
        Stream.concat(only.stream(), except.stream())
                .filter(entry -> !entry.isTag)
                .forEach(entry -> {
                    Block block = blocks.apply(entry.id);
                    if (block != null) {
                        entry.block.check(block, problems);
                    }
                });
    }

    /** Returns the listed ids, without tags. */
    public List<ResourceLocation> ids() {
        List<ResourceLocation> ids = new ArrayList<>();
        only.stream().filter(entry -> !entry.isTag).forEach(entry -> ids.add(entry.id));
        except.stream().filter(entry -> !entry.isTag).forEach(entry -> ids.add(entry.id));
        return ids;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof IdList list && list.text.equals(text);
    }

    @Override
    public int hashCode() {
        return text.hashCode();
    }

    @Override
    public String toString() {
        return text.toString();
    }
}
