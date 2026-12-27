package com.bigbangcraft.bigbangskills.platform;

import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** Compare against a snapshot, since an inventory stack can also change in place. */
public record StationConfirmation(GlobalPos station, InteractionHand hand, int slot, ItemStack item, long tick) {
    public static StationConfirmation capture(ServerPlayer player, net.minecraft.core.BlockPos pos, InteractionHand hand) {
        return new StationConfirmation(GlobalPos.of(player.level().dimension(), pos.immutable()), hand,
                player.getInventory().selected, player.getItemInHand(hand).copy(), player.level().getGameTime());
    }

    public boolean confirms(StationConfirmation next) {
        return next.tick >= tick && next.tick - tick <= 60 && hand == next.hand && slot == next.slot
                && station.equals(next.station) && ItemStack.matches(item, next.item);
    }
}
