package com.example.gasaddon;

import com.volatilelib.mod.api.GasHit;
import com.volatilelib.mod.api.VolatileApi;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Shows the nearest flammable gas when used. */
public class GasDetectorItem extends Item {
    private static final int RADIUS = 8;

    /** Smallest share of a block that is detected. */
    private static final float MIN_FRACTION = 0.05f;

    public GasDetectorItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        // Gas can only be read on the server
        if (level instanceof ServerLevel server) {
            Optional<GasHit> found = VolatileApi.nearestGas(
                    server,
                    player.blockPosition(),
                    RADIUS,
                    hit -> hit.gas().behavior().flammable() && hit.gas().fraction() >= MIN_FRACTION);
            player.displayClientMessage(describe(found), true);
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    private Component describe(Optional<GasHit> found) {
        if (found.isEmpty()) {
            return Component.translatable(getDescriptionId() + ".none");
        }
        GasHit hit = found.get();
        Component name =
                BuiltInRegistries.BLOCK.get(VolatileApi.blockId(hit.gas().id())).getName();
        int percent = Math.round(hit.gas().fraction() * 100);
        return Component.translatable(getDescriptionId() + ".found", name, percent, hit.distance());
    }
}
