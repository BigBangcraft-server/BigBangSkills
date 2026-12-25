package com.bigbangcraft.bigbangskills.fabric.mixin;

import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ItemCombinerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read the vanilla menu's actual work site. No event injection or modification. */
@Mixin(ItemCombinerMenu.class)
public interface AnvilAccess {
    @Accessor("access") ContainerLevelAccess bigbangskills$getAccess();
}
