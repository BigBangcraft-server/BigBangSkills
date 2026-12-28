package com.bigbangcraft.bigbangskills.fabric;

import java.lang.reflect.Method;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Live bonuses for collection and XP already accepted by the activity checks. */
public final class CrownBonus {
    private static final Method RATE = find();
    private static final Set<String> COMMON_DROPS = Set.of(
            "coal", "raw_copper", "raw_iron", "raw_gold", "redstone", "lapis_lazuli",
            "cobblestone", "cobbled_deepslate", "flint", "clay_ball",
            "oak_log", "spruce_log", "birch_log", "jungle_log", "acacia_log", "dark_oak_log",
            "mangrove_log", "cherry_log", "wheat", "wheat_seeds", "carrot", "potato",
            "beetroot", "beetroot_seeds", "melon_slice", "pumpkin", "sugar_cane", "cocoa_beans");

    private CrownBonus() {}

    private static Method find() {
        try {
            return Class.forName("com.bigbangcraft.gyms.Hooks").getMethod("crownRate", ServerPlayer.class, boolean.class);
        } catch (ReflectiveOperationException | LinkageError absent) {
            return null;
        }
    }

    private static int rate(ServerPlayer player, boolean drops) {
        if (RATE == null || player == null || !player.isAlive() || player.isCreative() || player.isSpectator()) return 0;
        try {
            return Math.clamp((int) RATE.invoke(null, player, drops), 0, 10);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return 0;
        }
    }

    public static int xp(ServerPlayer player, String skill) {
        return Math.max(rate(player, false), HeadRate.percent(player, skill));
    }

    static int drops(ServerPlayer player) {
        return player.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD) ? rate(player, true) : 0;
    }

    static boolean common(ItemStack stack) {
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return "minecraft".equals(id.getNamespace()) && COMMON_DROPS.contains(id.getPath())
                && stack.getComponentsPatch().isEmpty();
    }
}
