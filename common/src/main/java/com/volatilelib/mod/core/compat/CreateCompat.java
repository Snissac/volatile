package com.volatilelib.mod.core.compat;

import com.volatilelib.mod.core.mc.MovingBody;
import com.volatilelib.mod.core.platform.Platform;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Support for Create. Contraptions block, carry and release gas ({@link CreateContraptions}), fans move it
 * ({@link CreateFans}) and open pipes release and collect it ({@code OpenEndedPipeMixin}).
 */
public final class CreateCompat {
    public static final boolean PRESENT = Platform.isLoaded("create");

    private CreateCompat() {}

    public interface SourceVisitor {
        void source(MovingBody body, BlockPos block, BlockState state);
    }

    public static void onJoin(Level level, Entity entity) {
        if (PRESENT) {
            CreateContraptions.onJoin(level, entity);
        }
    }

    public static void onLeave(Level level, Entity entity) {
        if (PRESENT) {
            CreateContraptions.onLeave(level, entity);
        }
    }

    public static void onUnload(Level level) {
        if (PRESENT) {
            CreateContraptions.onUnload(level);
        }
    }

    public static void each(ServerLevel level, Consumer<MovingBody> visitor) {
        if (PRESENT) {
            CreateContraptions.each(level, visitor);
        }
    }

    /** Collects the gas sources of contraptions. */
    public static void eachSource(ServerLevel level, int period, SourceVisitor visitor) {
        if (PRESENT) {
            CreateContraptions.eachSource(level, period, visitor);
        }
    }

    /** Returns whether a contraption blocks gas in this cell. */
    public static boolean covers(Level level, BlockPos cell) {
        return PRESENT && CreateContraptions.covers(level, cell);
    }
}
