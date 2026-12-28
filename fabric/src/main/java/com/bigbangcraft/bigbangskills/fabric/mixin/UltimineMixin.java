package com.bigbangcraft.bigbangskills.fabric.mixin;

import com.bigbangcraft.bigbangskills.fabric.UltimineXp;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional integration with the installed FTB Ultimine 2101.1.16. */
@Pseudo
@Mixin(targets = "dev.ftb.mods.ftbultimine.FTBUltimine", remap = false)
public abstract class UltimineMixin {
    @Inject(method = "breakBlocksInShape", at = @At("HEAD"), remap = false, require = 1)
    private static void bigbangskills$begin(CallbackInfo info) { UltimineXp.begin(); }

    @Inject(method = "breakBlocksInShape", at = @At("RETURN"), remap = false, require = 1)
    private static void bigbangskills$end(CallbackInfo info) { UltimineXp.end(); }
}
