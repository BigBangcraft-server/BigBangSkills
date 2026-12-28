package com.bigbangcraft.bigbangskills.neoforge.mixin;

import com.bigbangcraft.bigbangskills.neoforge.NeoForgeBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayerGameMode.class)
public abstract class MiningStartMixin {
    @Shadow @Final protected ServerPlayer player;

    @Inject(method = "handleBlockBreakAction", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/level/block/state/BlockState;getDestroyProgress(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)F"), require = 1)
    private void bigbangskills$start(BlockPos pos, Action action, Direction face, int height, int sequence, CallbackInfo ci) {
        if (action == Action.START_DESTROY_BLOCK) NeoForgeBootstrap.miningAction(player, pos, true);
    }

    @Inject(method = "handleBlockBreakAction", at = @At("HEAD"))
    private void bigbangskills$interrupt(BlockPos pos, Action action, Direction face, int height, int sequence, CallbackInfo ci) {
        if (action == Action.ABORT_DESTROY_BLOCK || action == Action.START_DESTROY_BLOCK) NeoForgeBootstrap.miningAction(player, pos, false);
    }
}
