package com.bigbangcraft.bigbangskills.neoforge.mixin;

import com.bigbangcraft.bigbangskills.common.skill.DirectAttack;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public abstract class PlayerAttackMixin {
    // Share is local to this invocation, even when attack returns before hurt or re-enters.
    @ModifyExpressionValue(method = "attack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getAttackStrengthScale(F)F"), require = 1, allow = 1)
    private float bigbangskills$sample(float strength, @Share("strength") LocalFloatRef sample) {
        sample.set(strength);
        return strength;
    }

    // Only the primary call targets Entity.hurt. Vanilla sweep uses LivingEntity.hurt.
    @WrapOperation(method = "attack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"),
            require = 1, allow = 1)
    private boolean bigbangskills$primary(Entity target, DamageSource source, float damage,
                                         Operation<Boolean> original, @Share("strength") LocalFloatRef sample) {
        if (!((Object) this instanceof ServerPlayer player))
            return original.call(target, source, damage);
        try (var hit = new DirectAttack(player, target, source, sample.get())) {
            return original.call(target, source, damage);
        }
    }
}
