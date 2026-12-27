package com.bigbangcraft.bigbangskills.neoforge.mixin;

import com.bigbangcraft.bigbangskills.neoforge.NeoForgeBootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDFF)V", at = @At("HEAD"))
    private void bigbangskills$recordTeleport(ServerLevel level, double x, double y, double z, float yRot, float xRot, CallbackInfo callback) {
        NeoForgeBootstrap.recordTeleport((ServerPlayer) (Object) this, level, x, y, z);
    }

    // TeleportCommand uses the boolean overload, including on same-world teleports.
    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z", at = @At("HEAD"))
    private void bigbangskills$recordCommandTeleport(ServerLevel level, double x, double y, double z,
            java.util.Set<net.minecraft.world.entity.RelativeMovement> flags, float yRot, float xRot,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> callback) {
        NeoForgeBootstrap.recordTeleport((ServerPlayer) (Object) this, level, x, y, z);
    }
}
