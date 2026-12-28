package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.progression.*;
import com.bigbangcraft.bigbangskills.common.skill.*;
import com.bigbangcraft.bigbangskills.common.xp.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProgressionTest {
    private static final SkillId MINING = SkillId.parse("bigbangskills:mining");

    @Test void exactRetroBoundariesAndPower() {
        var registry = DefaultSkills.registry();
        var curve = registry.get(MINING).orElseThrow().curve();
        var player = new PlayerProgress(UUID.randomUUID());
        assertEquals(0, PowerLevelCalculator.power(player, registry));
        var step = new BigDecimal("0.0001");
        for (int n : new int[]{0,1,49,50,51,150,200,999,1000,1001,1050,Integer.MAX_VALUE}) {
            var exact = new BigDecimal(n).multiply(new BigDecimal(n).multiply(BigDecimal.TEN).add(BigDecimal.valueOf(1010)));
            assertEquals(exact, curve.totalXpForLevel(n));
            assertEquals(n, curve.levelAt(exact, Integer.MAX_VALUE));
            assertEquals(n, curve.levelAt(exact.add(step), Integer.MAX_VALUE));
            if (n > 0) assertEquals(n - 1, curve.levelAt(exact.subtract(step), Integer.MAX_VALUE));
            player.put(new SkillProgress(MINING, exact, n, 0));
            player.refreshDerived();
            assertEquals(n, PowerLevelCalculator.power(player, registry));
            assertEquals(n/2, player.get(SkillId.parseUserInput("smelting")).level());
        }
        assertThrows(IllegalArgumentException.class, () -> curve.levelAt(step.negate(), Integer.MAX_VALUE));
    }

    @Test void previewPreservesXpAndShowsRecovery() {
        var swords = SkillId.parseUserInput("swords");
        var preview = RetroPreview.project(com.bigbangcraft.bigbangskills.common.config.SkillConfig.defaults(),
                java.util.Map.of(swords, new BigDecimal("57200")));
        assertEquals(21, preview.standardPower());
        assertEquals(40, preview.retroPower());
        var row = preview.rows().stream().filter(r -> r.skill().equals(swords)).findFirst().orElseThrow();
        assertEquals(5, row.standard());
        assertEquals(40, row.retro());
        assertEquals(new BigDecimal("800"), row.progress());
        assertEquals("18300", row.lostRanks().get("swords.serrated_strikes#1"));
    }

    @Test void linearCurveConvertsBothDirections() {
        var curve = new LinearXpCurve(BigDecimal.valueOf(100), BigDecimal.valueOf(25));
        assertEquals(BigDecimal.ZERO, curve.totalXpForLevel(1));
        assertEquals(0, BigDecimal.valueOf(100).compareTo(curve.totalXpForLevel(2)));
        assertEquals(10, curve.levelAt(curve.totalXpForLevel(10), 100));
        assertEquals(9, curve.levelAt(curve.totalXpForLevel(10).subtract(BigDecimal.ONE), 100));
    }

    @Test void pipelineAppliesModifiersInOrderAndRaisesLevel() {
        var registry = new SkillRegistry();
        registry.register(new SkillDefinition(MINING, "skill.mining", 100, new LinearXpCurve(BigDecimal.TEN, BigDecimal.ONE), true));
        var player = new PlayerProgress(UUID.randomUUID());
        var request = new XpRequest(UUID.randomUUID(), player.playerId(), MINING, BigDecimal.valueOf(10), XpSource.BLOCK_BREAK, "natural_ore_break", ProgressionScope.server("test"), Instant.now());
        var result = new XpService().apply(player, request, registry, List.of(new XpModifier("server", 20, BigDecimal.valueOf(2)), new XpModifier("skill", 10, BigDecimal.valueOf(3))));
        assertTrue(result.accepted());
        assertEquals(BigDecimal.valueOf(60).setScale(4), result.amount().setScale(4));
        assertEquals(6, result.after().level());
        assertEquals(6, new PowerLevelCalculator().calculate(player));
    }
}
