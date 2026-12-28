package com.bigbangcraft.bigbangskills.neoforge;

import com.bigbangcraft.bigbangskills.platform.LabSpears;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = "bigbangskills", bus = EventBusSubscriber.Bus.MOD)
public final class LabWeapons {
    private LabWeapons() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.ITEM, LabSpears.MAPPED, LabSpears::create);
        event.register(Registries.ITEM, LabSpears.AUTOMATIC, LabSpears::create);
    }
}
