package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.config.*;
import com.bigbangcraft.bigbangskills.common.progression.*;
import com.bigbangcraft.bigbangskills.common.skill.*;
import com.bigbangcraft.bigbangskills.common.xp.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

class Hml5RegressionTest {
    private static final UUID A = new UUID(5, 1), B = new UUID(5, 2);
    private static final SkillId MINING = SkillId.parse("bigbangskills:mining");
    private static final ProgressionScope SCOPE = ProgressionScope.server("disposable");

    private PlayerProgress profile() {
        var player = new PlayerProgress(A);
        var xp = DefaultSkills.registry().get(MINING).orElseThrow().curve().totalXpForLevel(100);
        player.put(new SkillProgress(MINING, xp, 100, 0));
        return player;
    }

    private BlockBreakAction ore(UUID actor, boolean silk) {
        return new BlockBreakAction(actor, "minecraft:diamond_ore", "overworld", true, false,
                true, false, false, true, silk, true, false, false, false);
    }

    @ParameterizedTest
    @CsvSource({"true,true,true,1","true,true,false,0","true,false,false,1","false,false,true,0","false,true,true,0"})
    void activeRespectsDropPolicy(boolean enabled, boolean silk, boolean allowSilk, int copies,
                                  @TempDir Path dir) throws Exception {
        var formula = dir.resolve("formulas.properties");
        Files.writeString(formula, "mining.double_drops_silk_touch=" + (allowSilk ? 1 : 0) + "\n");
        Files.writeString(dir.resolve("mining-drops.properties"), "minecraft:diamond_ore=" + enabled + "\n");
        var game = new GameplayService(DefaultSkills.registry(), SkillXpTables.loadOrCreate(dir),
                SkillConfig.defaults(), SkillFormulaConfig.loadOrCreate(formula), () -> 0);
        var result = game.blockBreak(profile(), ore(A, silk), SCOPE);
        assertTrue(result.accepted());
        assertEquals(0, result.amount().compareTo(BigDecimal.valueOf(2400)));
        assertEquals(copies, result.blockEffect().extraDrops());
        assertTrue(result.blockEffect().abilityDurabilityCost());
    }

    @Test void otherPlayerCannotUseProfile() {
        var p = profile();
        var before = p.skills();
        var game = new GameplayService(DefaultSkills.registry());
        assertFalse(game.blockBreak(p, ore(B, false), SCOPE).accepted());
        var wrong = new SkillAwardAction(B, MINING, BigDecimal.ONE, XpSource.CUSTOM, "test", SCOPE,
                true, false, false, true);
        assertFalse(game.award(p, wrong).accepted());
        var request = new XpRequest(UUID.randomUUID(), B, MINING, BigDecimal.ONE, XpSource.CUSTOM,
                "test", SCOPE, Instant.EPOCH);
        assertFalse(new XpService().apply(p, request, DefaultSkills.registry(), List.of()).accepted());
        assertEquals(before, p.skills());
        assertTrue(game.blockBreak(p, ore(A, false), SCOPE).accepted());
    }

    @Test void noCombatBonusFromOtherProfile() {
        var attacker = profile();
        var id = SkillId.parse("bigbangskills:axes");
        attacker.put(new SkillProgress(id, BigDecimal.ZERO, 50, 0));
        var engine = new CombatSkillEngine(() -> 0);
        for (var user : List.of(B, A)) {
            var hit = new CombatAction(user, id, "minecraft:iron_axe", BigDecimal.ONE,
                    10, 1, true, true, true, SCOPE);
            var result = engine.resolve(attacker, hit);
            assertEquals(user.equals(A), result.award().amount().signum() > 0);
            assertEquals(user.equals(A), result.effect().aoeDamage() > 0);
            if (user.equals(B)) {
                assertEquals(CombatEffect.none(), result.effect());
                assertTrue(result.award().eventCancelled());
            }
        }
    }
}
