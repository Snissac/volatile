package com.volatilelib.mod.core.platform;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

/** A config file whose options are bound to fields. The initial value of the field is the default. */
public final class ConfigFile {
    private static final long OWN_SAVE_WINDOW_MILLIS = 3000L;

    private final ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
    private final List<Runnable> fromFile = new ArrayList<>();
    private final List<Runnable> toFile = new ArrayList<>();
    private ModConfigSpec spec;
    private volatile long lastPersist;

    public void whole(String name, String comment, int min, int max, IntSupplier field, IntConsumer setField) {
        ModConfigSpec.IntValue value = builder.comment(comment).defineInRange(name, field.getAsInt(), min, max);
        fromFile.add(() -> setField.accept(value.get()));
        toFile.add(() -> value.set(field.getAsInt()));
    }

    public void decimal(
            String name, String comment, double min, double max, Supplier<Float> field, Consumer<Float> setField) {
        ModConfigSpec.DoubleValue value = builder.comment(comment).defineInRange(name, clean(field.get()), min, max);
        fromFile.add(() -> setField.accept(value.get().floatValue()));
        toFile.add(() -> value.set(clean(field.get())));
    }

    public void flag(String name, String comment, BooleanSupplier field, Consumer<Boolean> setField) {
        ModConfigSpec.BooleanValue value = builder.comment(comment).define(name, field.getAsBoolean());
        fromFile.add(() -> setField.accept(value.get()));
        toFile.add(() -> value.set(field.getAsBoolean()));
    }

    /** Must be called after adding the last option. */
    public void close() {
        spec = builder.build();
    }

    public ModConfigSpec spec() {
        return spec;
    }

    /** Returns all options and their values, for {@code /volatile get}. */
    public String values() {
        StringJoiner text = new StringJoiner(" ");
        spec.getValues()
                .valueMap()
                .forEach((name, value) -> text.add(name + "=" + ((ModConfigSpec.ConfigValue<?>) value).get()));
        return text.toString();
    }

    /** Avoids values such as 1.5299999713897705 in the file. */
    private static double clean(float value) {
        return Double.parseDouble(Float.toString(value));
    }

    public void onEvent(ModConfigEvent event) {
        // Saving triggers a reload on another thread, which could restore an older file and undo a recent command
        boolean ownSave = event instanceof ModConfigEvent.Reloading
                && System.currentTimeMillis() - lastPersist < OWN_SAVE_WINDOW_MILLIS;
        if (event.getConfig().getSpec() == spec && !ownSave && !(event instanceof ModConfigEvent.Unloading)) {
            fromFile.forEach(Runnable::run);
        }
    }

    /** Writes the current values to the file. */
    public void persist() {
        if (spec.isLoaded()) {
            lastPersist = System.currentTimeMillis();
            toFile.forEach(Runnable::run);
            spec.save();
        }
    }
}
