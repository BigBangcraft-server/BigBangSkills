package com.bigbangcraft.bigbangskills.common.skill;

/** Side effects for a successful block break; the loader applies them to vanilla drops/tool state. */
public record BlockBreakEffect(int extraDrops, boolean abilityDurabilityCost, int chainBreaks, boolean chainSameType, boolean includeLeaves, int treasureRolls) {
    public BlockBreakEffect(int extraDrops, boolean abilityDurabilityCost, int chainBreaks, boolean chainSameType, boolean includeLeaves) {
        this(extraDrops, abilityDurabilityCost, chainBreaks, chainSameType, includeLeaves, 0);
    }

    public BlockBreakEffect(int extraDrops, boolean abilityDurabilityCost, int chainBreaks, boolean chainSameType) {
        this(extraDrops, abilityDurabilityCost, chainBreaks, chainSameType, false);
    }
    public BlockBreakEffect(int extraDrops, boolean abilityDurabilityCost) {
        this(extraDrops, abilityDurabilityCost, 0, false);
    }
    public BlockBreakEffect {
        if (extraDrops < 0 || chainBreaks < 0 || treasureRolls < 0 || treasureRolls > 3) throw new IllegalArgumentException("Invalid block effect");
    }

    public static BlockBreakEffect none() { return new BlockBreakEffect(0, false, 0, false, false); }
}
