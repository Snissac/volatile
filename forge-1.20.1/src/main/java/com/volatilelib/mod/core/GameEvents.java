package com.volatilelib.mod.core;

import com.volatilelib.mod.Volatile;
import com.volatilelib.mod.api.GasDataPacks;
import com.volatilelib.mod.core.block.GasBlock;
import com.volatilelib.mod.core.command.GasCommand;
import com.volatilelib.mod.core.compat.CreateCompat;
import com.volatilelib.mod.core.mc.GasExposure;
import com.volatilelib.mod.core.mc.GasFillable;
import com.volatilelib.mod.core.mc.GasIgnition;
import com.volatilelib.mod.core.mc.GasStore;
import com.volatilelib.mod.core.net.GasCheckPacket;
import com.volatilelib.mod.core.net.GasEditsPacket;
import com.volatilelib.mod.core.net.GasNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkDataEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Common event handlers. See {@code ClientEvents} for the client ones. */
@Mod.EventBusSubscriber(modid = Volatile.MODID)
public final class GameEvents {
    private GameEvents() {}

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) {
            GasStore.of(level).tick();
            GasIgnition.tick(level);
        }
    }

    /** This event is fired before the vanilla air supply is restored. */
    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        GasExposure.tick(event.getEntity());
    }

    @SubscribeEvent
    public static void onChunkSave(ChunkDataEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel level) {
            GasStore.of(level).save(event.getChunk().getPos(), event.getData());
        }
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkDataEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) {
            // The grid is not thread safe
            var pos = event.getChunk().getPos();
            var data = event.getData();
            if (level.getServer().isSameThread()) {
                GasStore.of(level).load(pos, data);
            } else {
                level.getServer().execute(() -> GasStore.of(level).load(pos, data));
            }
        }
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) {
            GasStore.of(level).onChunkUnload(chunk);
        }
    }

    @SubscribeEvent
    public static void onChunkWatch(ChunkWatchEvent.Watch event) {
        GasStore.of(event.getLevel()).sendChunkTo(event.getPlayer(), event.getPos());
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        CreateCompat.onJoin(event.getLevel(), event.getEntity());
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        CreateCompat.onLeave(event.getLevel(), event.getEntity());
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) {
            CreateCompat.onUnload(level);
        }
    }

    /** The game still saves chunks after unloading the level, so the storage can only be released here. */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        GasStore.forgetAll();
    }

    /** Wakes the gas around a changed block, and displaces the gas in it. */
    @SubscribeEvent
    public static void onBlockChanged(BlockEvent.NeighborNotifyEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            BlockPos pos = event.getPos();
            GasStore store = GasStore.of(level);
            // Gas blocks add their volume to the cell on the next tick, so nothing has to be displaced
            if (!event.getState().isAir()
                    && !(event.getState().getBlock() instanceof GasBlock)
                    && !GasFillable.isFillable(level, pos, event.getState())
                    && store.grid.gasAt(pos.getX(), pos.getY(), pos.getZ()) != 0) {
                store.sim.displaceAt(pos.getX(), pos.getY(), pos.getZ());
            }
            store.grid.wakeAround(pos.getX(), pos.getY(), pos.getZ());
        }
    }

    @SubscribeEvent
    public static void onReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new GasDataPacks());
    }

    /** Tags are loaded after the other data. */
    @SubscribeEvent
    public static void onTags(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
            GasStore.forgetRules();
        }
    }

    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        GasEditsPacket packet = GasDataPacks.edits();
        event.getPlayers().forEach(player -> GasNetwork.send(player, packet));
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            GasNetwork.send(player, GasCheckPacket.ours());
        }
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        GasCommand.register(event.getDispatcher());
    }
}
