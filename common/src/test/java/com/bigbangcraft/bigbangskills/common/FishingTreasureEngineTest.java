package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.common.skill.FishingTreasureEngine;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FishingTreasureEngineTest {
    @Test void tierRatesProduceBoundedReferenceRewards() {
        var reward = new FishingTreasureEngine().roll(1, () -> 0).orElseThrow();
        assertEquals("minecraft:leather_boots", reward.itemId());
        assertTrue(reward.xp() > 0);
        assertTrue(new FishingTreasureEngine().roll(1, () -> .99).isEmpty());
        assertTrue(new FishingTreasureEngine().roll(1, 3, () -> .09).isPresent());
        assertEquals("minecraft:efficiency", new FishingTreasureEngine().magicHunter(1000, 0, () -> 0).orElseThrow().enchantmentId());
        assertTrue(new FishingTreasureEngine().magicHunterAll(1000, 0, () -> 0).size() > 1);
        assertTrue(new FishingTreasureEngine().magicHunterAll(199, 0, () -> 0).isEmpty());
    }

    @Test void lureModifierScalesLuckWithoutCreatingAMinimumDropChance() {
        var engine = new FishingTreasureEngine();
        assertTrue(engine.roll(100, 1, 0, () -> .99).isEmpty());
        assertTrue(engine.roll(100, 1, 100, () -> .99).isPresent());
    }
}
