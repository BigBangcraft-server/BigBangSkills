package com.bigbangcraft.bigbangskills.common.skill;

import java.util.UUID;

public record BlockBreakAction(UUID playerId, String blockId, String worldId, boolean miningBlock, boolean woodcuttingBlock, boolean realPlayer, boolean eventCancelled, boolean placed, boolean provenanceKnown, boolean silkTouch, boolean abilityActive, boolean excavationBlock, boolean herbalismBlock, boolean insideVehicle) {
    public enum Activity {
        WOODCUTTING, MINING, EXCAVATION, HERBALISM, NONE;
        public static Activity classify(boolean wood, boolean ore, boolean soil, boolean plant) {
            if (wood) return WOODCUTTING;
            if (ore) return MINING;
            if (soil) return EXCAVATION;
            return plant ? HERBALISM : NONE;
        }
    }
    public enum Origin {
        UNKNOWN, PLACED, NATURAL;
        public static Origin from(boolean known, boolean placed) {
            return !known ? UNKNOWN : placed ? PLACED : NATURAL;
        }
    }

    public BlockBreakAction activated() {
        return new BlockBreakAction(playerId, blockId, worldId, miningBlock, woodcuttingBlock, realPlayer,
                eventCancelled, placed, provenanceKnown, silkTouch, true, excavationBlock, herbalismBlock, insideVehicle);
    }

    public static BlockBreakAction playerBreak(UUID player, String block, String world, Activity activity, Origin origin,
                                               boolean cancelled, boolean silkTouch, boolean active, boolean riding) {
        return new BlockBreakAction(player, block, world, activity == Activity.MINING, activity == Activity.WOODCUTTING,
                true, cancelled, origin == Origin.PLACED, origin != Origin.UNKNOWN, silkTouch, active,
                activity == Activity.EXCAVATION, activity == Activity.HERBALISM, riding);
    }

    public BlockBreakAction(UUID playerId, String blockId, String worldId, boolean miningBlock, boolean woodcuttingBlock, boolean realPlayer, boolean eventCancelled, boolean placed, boolean provenanceKnown, boolean silkTouch, boolean abilityActive, boolean excavationBlock, boolean herbalismBlock) {
        this(playerId, blockId, worldId, miningBlock, woodcuttingBlock, realPlayer, eventCancelled, placed, provenanceKnown, silkTouch, abilityActive, excavationBlock, herbalismBlock, false);
    }
    public BlockBreakAction(UUID playerId, String blockId, String worldId, boolean miningBlock, boolean woodcuttingBlock, boolean realPlayer, boolean eventCancelled, boolean placed, boolean provenanceKnown, boolean silkTouch, boolean abilityActive) {
        this(playerId, blockId, worldId, miningBlock, woodcuttingBlock, realPlayer, eventCancelled, placed, provenanceKnown, silkTouch, abilityActive, false, false, false);
    }
    public BlockBreakAction(UUID playerId, String blockId, String worldId, boolean miningBlock, boolean woodcuttingBlock, boolean realPlayer, boolean eventCancelled, boolean placed, boolean provenanceKnown) {
        this(playerId, blockId, worldId, miningBlock, woodcuttingBlock, realPlayer, eventCancelled, placed, provenanceKnown, false, false, false, false, false);
    }
}
