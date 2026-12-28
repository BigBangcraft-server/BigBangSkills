package com.bigbangcraft.bigbangskills.fabric;

import com.bigbangcraft.bigbangskills.platform.LabSpears;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;

public final class LabWeapons implements ModInitializer {
    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.ITEM, LabSpears.MAPPED, LabSpears.create());
        Registry.register(BuiltInRegistries.ITEM, LabSpears.AUTOMATIC, LabSpears.create());
    }
}
