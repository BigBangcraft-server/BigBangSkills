package com.bigbangcraft.bigbangskills.fabric.mixin;

import com.bigbangcraft.bigbangskills.fabric.FabricBootstrap;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractHorse.class)
public abstract class AbstractHorseMixin {
    @Inject(method = "tameWithName", at = @At("HEAD"))
    private void bigbangskills$beforeTame(Player player, CallbackInfoReturnable<Boolean> ci, @Share("wild") LocalBooleanRef wild) {
        var animal = (AbstractHorse) (Object) this;
        wild.set(!animal.isTamed() && animal.getOwnerUUID() == null);
    }

    @Inject(method = "tameWithName", at = @At("RETURN"))
    private void bigbangskills$afterTame(Player player, CallbackInfoReturnable<Boolean> ci, @Share("wild") LocalBooleanRef wild) {
        var animal = (AbstractHorse) (Object) this;
        if (ci.getReturnValueZ() && wild.get() && player instanceof ServerPlayer server && animal.isTamed() && server.getUUID().equals(animal.getOwnerUUID()))
            FabricBootstrap.recordTaming(animal, server);
    }
}
