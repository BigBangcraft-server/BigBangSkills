package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.config.SkillFormulaConfig;
import com.bigbangcraft.bigbangskills.common.progression.PlayerProgress;
import com.bigbangcraft.bigbangskills.common.progression.SkillProgress;
import com.bigbangcraft.bigbangskills.common.skill.AcrobaticsEngine;
import com.bigbangcraft.bigbangskills.common.skill.DefaultSkills;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SkillFormulaAndAcrobaticsTest {
    @Test void formulaConfigRejectsUnknownKeysAndKeepsDefaults() throws Exception {
        var file = java.nio.file.Files.createTempFile("bigbangskills-formulas", ".properties");
        java.nio.file.Files.writeString(file, "combat.unarmed.berserk_multiplier=2.0\n");
        assertEquals(2.0, SkillFormulaConfig.loadOrCreate(file).value("combat.unarmed.berserk_multiplier"));
        java.nio.file.Files.writeString(file, "unknown.value=1\n");
        assertThrows(IllegalArgumentException.class, () -> SkillFormulaConfig.loadOrCreate(file));
        java.nio.file.Files.writeString(file, "salvage.arcane_salvage_max_enchant=3\n");
        assertEquals(3.0, SkillFormulaConfig.loadOrCreate(file).value("salvage.arcane_salvage_max_enchant"));
        java.nio.file.Files.writeString(file, "mining.blast_remote_detonation_distance=64\n");
        assertEquals(64.0, SkillFormulaConfig.loadOrCreate(file).value("mining.blast_remote_detonation_distance"));
        java.nio.file.Files.writeString(file, "mining.blast_remote_detonation_distance=64.5\n");
        assertThrows(IllegalArgumentException.class, () -> SkillFormulaConfig.loadOrCreate(file));
        java.nio.file.Files.writeString(file, "woodcutting.tree_feller_reduced_xp=0\n");
        assertEquals(0.0, SkillFormulaConfig.loadOrCreate(file).value("woodcutting.tree_feller_reduced_xp"));
        java.nio.file.Files.deleteIfExists(file);
    }

    @Test void rollExposesReferenceDamageReductionAtTheSharedBoundary() {
        var id = SkillId.parse("bigbangskills:acrobatics");
        var progress = new PlayerProgress(UUID.randomUUID());
        var curve = DefaultSkills.registry().get(id).orElseThrow().curve();
        progress.put(new SkillProgress(id, curve.totalXpForLevel(1000), 1000, 0));
        var effect = new AcrobaticsEngine(() -> 0.0).resolve(progress, 10);
        assertTrue(effect.rollTriggered());
        assertEquals(0, effect.damageMultiplier());
        var partial = new AcrobaticsEngine(() -> 0.0).resolve(progress, 15);
        assertTrue(partial.rollTriggered());
        assertEquals(5.0 / 12.0, partial.damageMultiplier(), 0.0001);
        var larger = new AcrobaticsEngine(() -> 0.0).resolve(progress, 18, false);
        assertTrue(larger.rollTriggered());
        assertEquals(8.0 / 15.0, larger.damageMultiplier(), 0.0001);
        assertFalse(new AcrobaticsEngine(() -> 0.0).resolve(progress, 18, false, 8).rollTriggered());
        assertTrue(new AcrobaticsEngine(() -> 0.0).resolveDodge(progress, 10, 6).dodgeTriggered());
        assertFalse(new AcrobaticsEngine(() -> 0.0).resolveDodge(progress, 10, 5).dodgeTriggered());
        assertTrue(new AcrobaticsEngine(() -> 0.0).resolve(progress, 17, true).rollTriggered());
    }

    @Test void landingHistoryObservesWithoutChangingTheDefense() {
        var engine = new AcrobaticsEngine(() -> 0);
        var actor = java.util.UUID.randomUUID();
        assertTrue(engine.eligibleLanding(actor, "a", 10, 0));
        assertTrue(engine.eligibleLanding(actor, "a", 11, 10));
        assertTrue(engine.eligibleLanding(actor, "b", 10, 15));
        assertEquals(0, engine.repeatedLandings());
        assertTrue(engine.eligibleLanding(actor, "a", 10, 199));
        assertEquals(1, engine.repeatedLandings());
        assertTrue(engine.eligibleLanding(actor, "a", 10, 399));
        engine.clear(actor);
        assertTrue(engine.eligibleLanding(actor, "a", 10, 400));
        assertEquals(1, engine.repeatedLandings());
    }

    @Test void gracefulRollDoublesTheNormalChanceAndCapsAtOneHundred() {
        var id = SkillId.parse("bigbangskills:acrobatics");
        var progress = new PlayerProgress(UUID.randomUUID());
        progress.put(new SkillProgress(id, BigDecimal.ZERO, 500, 0));
        assertFalse(new AcrobaticsEngine(() -> .75).resolve(progress, 10, false).rollTriggered());
        assertTrue(new AcrobaticsEngine(() -> .75).resolve(progress, 10, true).rollTriggered());
    }

    @Test void concoctionsUseReferenceIngredientTiers() {
        var engine = new com.bigbangcraft.bigbangskills.common.skill.AlchemyEngine();
        assertEquals(6, engine.concoctionsRank(750));
        assertEquals(4, engine.concoctionTier("minecraft:apple"));
        assertEquals(1, engine.concoctionTier("minecraft:breeze_rod"));
        assertEquals(8, engine.concoctionTier("minecraft:golden_apple"));
        assertEquals(0, engine.concoctionTier("minecraft:stick"));
    }
}
