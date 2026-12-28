package com.bigbangcraft.bigbangskills.platform;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.config.CombatWeaponTables;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;

/** One server-thread classification for direct hits and preparation. Projectiles retain their own origin. */
public final class CombatWeapons {
    private static final SkillId UNARMED = SkillId.parseUserInput("unarmed");
    private final CombatWeaponTables mappings;
    private final SkillId fallback;
    // Bound to the item registry and this configuration. Never retain a player or stack.
    private final Map<Item, SkillId> resolved = new IdentityHashMap<>();

    public CombatWeapons(CombatWeaponTables mappings, boolean itemsAsUnarmed) {
        this.mappings = mappings;
        this.fallback = itemsAsUnarmed ? UNARMED : null;
    }

    public SkillId held(ItemStack stack) {
        if (stack.isEmpty()) return UNARMED;
        var item = stack.getItem();
        if (!resolved.containsKey(item)) resolved.put(item, resolve(item));
        return resolved.get(item);
    }

    public boolean matches(ItemStack stack, String skill) {
        var actual = held(stack);
        return actual != null && actual.path().equals(skill);
    }

    private SkillId resolve(Item item) {
        // A spear can extend SwordItem. Explicit mappings and registered spear IDs win.
        var mapped = mappings.skillFor(BuiltInRegistries.ITEM.getKey(item).toString());
        if (mapped != null) return mapped;
        if (item instanceof BowItem) return SkillId.parseUserInput("archery");
        if (item instanceof CrossbowItem) return SkillId.parseUserInput("crossbows");
        if (item instanceof TridentItem) return SkillId.parseUserInput("tridents");
        if (item instanceof MaceItem) return SkillId.parseUserInput("maces");
        if (item instanceof AxeItem) return SkillId.parseUserInput("axes");
        if (item instanceof SwordItem) return SkillId.parseUserInput("swords");
        return fallback;
    }
}
