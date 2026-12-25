package com.bigbangcraft.bigbangskills.fabric.mixin;

import com.bigbangcraft.bigbangskills.fabric.FabricBootstrap;
import net.minecraft.server.commands.DamageCommand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(DamageCommand.class)
public abstract class DamageCommandMixin {
    @Redirect(method = "damage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private static boolean bigbangskills$hurtWithoutProgress(Entity target, DamageSource source, float amount) {
        return FabricBootstrap.applyCommandDamage(target, source, amount);
    }
}
