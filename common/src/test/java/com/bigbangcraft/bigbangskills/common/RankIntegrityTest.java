package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.config.*;
import com.bigbangcraft.bigbangskills.common.progression.*;
import com.bigbangcraft.bigbangskills.common.skill.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class RankIntegrityTest {
    @Test void armorImpactUsesItsOwnRank() {
        var actor = UUID.randomUUID();
        var axes = SkillId.parse("bigbangskills:axes");
        var p = new PlayerProgress(actor);
        p.put(new SkillProgress(axes, BigDecimal.ZERO, 1000, 0));
        var hit = new CombatAction(actor, axes, "minecraft:iron_axe", BigDecimal.ONE, 4, 1,
                false, true, false, ProgressionScope.server("audit"));
        assertEquals(130, new CombatSkillEngine(() -> 0).resolve(p, hit).effect().armorDurabilityDamage());
    }

    @Test void superRepairStartsAtFourHundred() {
        var base = new RepairEngine(SkillFormulaConfig.defaults(), () -> .9999);
        var lucky = new RepairEngine(SkillFormulaConfig.defaults(), () -> 0);
        for (int level : new int[]{1, 399, 400, 401}) {
            int expected = base.repairedDurability(1000, 100, level) * (level < 400 ? 1 : 2);
            assertEquals(expected, lucky.repairedDurability(1000, 100, level), "level " + level);
        }
    }

    @Test void literalChanceMustBePercent(@TempDir Path dir) throws Exception {
        var path = Files.writeString(dir.resolve("formulas"), "combat.axes.armor_impact_percent=150\n");
        assertThrows(IllegalArgumentException.class, () -> SkillFormulaConfig.loadOrCreate(path));
    }

    @Test void durationMustBeWholeTicks(@TempDir Path dir) throws Exception {
        var path = Files.writeString(dir.resolve("formulas"), "combat.swords.rupture_duration_ticks_pvp=2.5\n");
        assertThrows(IllegalArgumentException.class, () -> SkillFormulaConfig.loadOrCreate(path));
    }
}
