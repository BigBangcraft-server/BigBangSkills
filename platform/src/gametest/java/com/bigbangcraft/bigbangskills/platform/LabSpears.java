package com.bigbangcraft.bigbangskills.platform;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;

/** Modded melee weapons in the GameTest registry only. Both reuse vanilla sword mechanics. */
public final class LabSpears {
    public static final ResourceLocation MAPPED = ResourceLocation.fromNamespaceAndPath("bigbangskills", "lab_iron_lance");
    public static final ResourceLocation AUTOMATIC = ResourceLocation.fromNamespaceAndPath("bigbangskills", "lab_iron_spear");

    private LabSpears() {}

    public static Item create() {
        return new SwordItem(Tiers.IRON, new Item.Properties().attributes(SwordItem.createAttributes(Tiers.IRON, 2, -2.6f)));
    }
}
