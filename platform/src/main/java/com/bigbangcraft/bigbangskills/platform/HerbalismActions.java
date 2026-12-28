package com.bigbangcraft.bigbangskills.platform;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.ability.AbilityService;
import com.bigbangcraft.bigbangskills.common.ability.DefaultAbilityCatalog;
import com.bigbangcraft.bigbangskills.common.config.SkillConfig;
import com.bigbangcraft.bigbangskills.common.config.SkillFormulaConfig;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService;
import com.bigbangcraft.bigbangskills.common.skill.HerbalismEngine;
import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** Both loaders must debit the actual inventory stacks and only after an authorized change. */
public final class HerbalismActions {
    private static final SkillId SKILL = SkillId.parseUserInput("herbalism");
    private final SkillConfig config;
    private final SkillFormulaConfig formulas;
    private final HerbalismEngine engine;

    public HerbalismActions(SkillConfig config, SkillFormulaConfig formulas, HerbalismEngine engine) {
        this.config = config;
        this.formulas = formulas;
        this.engine = engine;
    }

    public static boolean mature(BlockState state) {
        var property = state.getBlock().getStateDefinition().getProperty("age");
        if (!(property instanceof IntegerProperty age)) return true;
        int current = state.getValue(age);
        if (state.is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH)) return current >= 2;
        int max = age.getPossibleValues().stream().mapToInt(Integer::intValue).max().orElse(0);
        return current != 0 && current == max;
    }

    private int allowedLevel(ServerPlayer player, Level world, BlockPos pos, PlayerProgressService progress) {
        if (progress == null || !config.rule(SKILL).allowsCombat(false) || !ClassicGate.allows(player, world, pos)
                || !ClassicGate.hasBuildingAccess(player)) return 0;
        return progress.progress(player.getUUID()).map(p -> p.get(SKILL)).map(s -> s.level()).orElse(0);
    }

    private static ItemStack ingredient(ServerPlayer player, Item item) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack.is(item) && !stack.isEmpty()) return stack;
        }
        return ItemStack.EMPTY;
    }

    private boolean greenThumb(int level) {
        return ThreadLocalRandom.current().nextDouble() < engine.greenThumbChance(level,
                formulas.value("herbalism.green_thumb_max_percent"), (int) formulas.value("herbalism.green_thumb_max_level")) / 100;
    }

    public void replantHerbalism(ServerPlayer player, BlockState state, BlockPos pos, Level world, PlayerProgressService progress) {
        if (!world.getBlockState(pos).isAir() || !mature(state)
                || formulas.value("herbalism.prevent_afk_leveling") > 0 && player.getVehicle() != null) return;
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!"minecraft".equals(key.getNamespace())) return;
        var seed = switch (key.getPath()) {
            case "wheat" -> Items.WHEAT_SEEDS;
            case "carrots" -> Items.CARROT;
            case "potatoes" -> Items.POTATO;
            case "beetroots" -> Items.BEETROOT_SEEDS;
            case "nether_wart" -> Items.NETHER_WART;
            case "cocoa" -> Items.COCOA_BEANS;
            case "sweet_berry_bush" -> Items.SWEET_BERRIES;
            default -> null;
        };
        if (seed == null || formulas.value("herbalism.replant_" + key.getPath()) <= 0
                || !(state.getBlock().getStateDefinition().getProperty("age") instanceof IntegerProperty age)) return;
        int level = allowedLevel(player, world, pos, progress);
        if (DefaultAbilityCatalog.rank("herbalism", "green_thumb", level) == 0 || !greenThumb(level)) return;
        var stack = ingredient(player, seed);
        // The new plant must grow. Marking it as player-placed would also deny the mature harvest.
        if (!stack.isEmpty() && world.setBlock(pos, state.setValue(age, 0), 3)) {
            stack.shrink(1);
            player.getInventory().setChanged();
        }
    }

    public boolean convert(ServerPlayer player, ItemStack held, BlockPos pos, Level world,
                           PlayerProgressService progress, AbilityService abilities) {
        boolean wheat = held.is(Items.WHEAT_SEEDS);
        if (held.isEmpty() || !wheat && !held.is(Items.RED_MUSHROOM) && !held.is(Items.BROWN_MUSHROOM)) return false;
        var id = BuiltInRegistries.BLOCK.getKey(world.getBlockState(pos).getBlock()).toString();
        var conversion = wheat ? engine.greenTerraConversion(id) : engine.shroomThumbConversion(id);
        if (conversion.isEmpty()) return false;
        int level = allowedLevel(player, world, pos, progress);
        if (level <= 0) return false;
        var other = ItemStack.EMPTY;
        if (wheat) {
            // Preserve the active and passive rolls in that order.
            boolean success = abilities.isActive(player.getUUID(), "herbalism.green_terra", Instant.now()) && greenThumb(level);
            if (!success && (DefaultAbilityCatalog.rank("herbalism", "green_thumb", level) == 0 || !greenThumb(level)))
                return false;
        } else {
            if (DefaultAbilityCatalog.rank("herbalism", "shroom_thumb", level) == 0) return false;
            other = ingredient(player, held.is(Items.RED_MUSHROOM) ? Items.BROWN_MUSHROOM : Items.RED_MUSHROOM);
            if (other.isEmpty() || ThreadLocalRandom.current().nextDouble() >= engine.shroomThumbChance(level,
                    formulas.value("herbalism.shroom_thumb_max_percent"), (int) formulas.value("herbalism.shroom_thumb_max_level")) / 100)
                return false;
        }
        var replacement = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(conversion.get()));
        if (!world.setBlock(pos, replacement.defaultBlockState(), 3)) return false;
        held.shrink(1);
        if (!other.isEmpty()) other.shrink(1);
        player.getInventory().setChanged();
        return true;
    }
}
