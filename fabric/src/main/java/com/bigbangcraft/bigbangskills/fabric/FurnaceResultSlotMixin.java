package com.bigbangcraft.bigbangskills.fabric.mixin;

import com.bigbangcraft.bigbangskills.fabric.FabricBootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.FurnaceResultSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FurnaceResultSlot.class)
public abstract class FurnaceResultSlotMixin {
    @Shadow @Final private Player player;
    @Shadow private int removeCount;

    // Quick craft and onTake may both notify. Vanilla resets removeCount after the first.
    @Inject(method = "checkTakeAchievements", at = @At("HEAD"))
    private void bigbangskills$onTake(ItemStack output, CallbackInfo callback) {
        if (removeCount > 0 && !output.isEmpty() && player instanceof ServerPlayer server
                && !server.isCreative() && !server.isSpectator()
                && !(server instanceof net.fabricmc.fabric.api.entity.FakePlayer)) {
            var slot = (net.minecraft.world.inventory.Slot) (Object) this;
            if (slot.container instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity furnace
                    && com.bigbangcraft.bigbangskills.platform.ClassicGate.allows(server, furnace.getLevel(), furnace.getBlockPos()))
                FabricBootstrap.recordSmelting(server, output);
        }
    }
}
