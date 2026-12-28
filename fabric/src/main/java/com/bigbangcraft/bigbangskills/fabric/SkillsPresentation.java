package com.bigbangcraft.bigbangskills.fabric;

import com.bigbangcraft.bigbangskills.platform.SkillsMenu;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;

record SkillsPresentation(MenuProvider delegate, CompoundTag data) implements ExtendedScreenHandlerFactory<CompoundTag> {
    static SkillsMenu.Presentation resolve() {
        if (Boolean.getBoolean("bigbangskills.legacyMenu")) return null;
        return BuiltInRegistries.MENU.getOptional(ResourceLocation.parse("bigminecraftaddons:service_v1"))
                .map(type -> new SkillsMenu.Presentation(type, SkillsPresentation::new)).orElse(null);
    }

    @Override public Component getDisplayName() { return delegate.getDisplayName(); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return delegate.createMenu(id, inventory, player);
    }
    @Override public CompoundTag getScreenOpeningData(ServerPlayer player) { return data; }
}
