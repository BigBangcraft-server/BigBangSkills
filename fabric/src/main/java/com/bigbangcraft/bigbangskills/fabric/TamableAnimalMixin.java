package com.bigbangcraft.bigbangskills.fabric.mixin;

import com.bigbangcraft.bigbangskills.fabric.FabricBootstrap;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TamableAnimal.class)
public abstract class TamableAnimalMixin {
    @Inject(method = "tame", at = @At("HEAD"))
    private void bigbangskills$beforeTame(Player player, CallbackInfo ci, @Share("wild") LocalBooleanRef wild) {
        var animal = (TamableAnimal) (Object) this;
        wild.set(!animal.isTame() && animal.getOwnerUUID() == null);
    }

    @Inject(method = "tame", at = @At("RETURN"))
    private void bigbangskills$afterTame(Player player, CallbackInfo ci, @Share("wild") LocalBooleanRef wild) {
        var animal = (TamableAnimal) (Object) this;
        if (wild.get() && player instanceof ServerPlayer server && animal.isTame() && server.getUUID().equals(animal.getOwnerUUID()))
            FabricBootstrap.recordTaming(animal, server);
    }
}
