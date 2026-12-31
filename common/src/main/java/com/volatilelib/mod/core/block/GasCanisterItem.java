package com.volatilelib.mod.core.block;

import com.volatilelib.mod.core.mc.GasSpawner;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Releases gas where the player is looking, or at their feet. It isn't consumed. */
public class GasCanisterItem extends Item {
    private static final int SPAWN_AMOUNT = 50000;

    private final Supplier<Block> gasBlock;

    public GasCanisterItem(Properties properties, Supplier<Block> gasBlock) {
        super(properties);
        this.gasBlock = gasBlock;
    }

    /** Uses the name of the gas if there is no translation or if a modpack renamed it. */
    @Override
    public Component getName(ItemStack stack) {
        Block block = gasBlock.get();
        if (!Language.getInstance().has(getDescriptionId())
                || block instanceof GasBlock gas && gas.getBehavior().nameWins()) {
            return Component.translatable("item.volatile_lib.gas_canister", block.getName());
        }
        return super.getName(stack);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide || !(level instanceof ServerLevel serverLevel)) {
            return InteractionResultHolder.success(stack);
        }

        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE);
        BlockPos origin = hit.getType() == HitResult.Type.BLOCK
                ? hit.getBlockPos().relative(hit.getDirection())
                : player.blockPosition();

        GasSpawner.spawnPocket(serverLevel, origin, gasBlock.get(), SPAWN_AMOUNT);
        return InteractionResultHolder.success(stack);
    }
}
