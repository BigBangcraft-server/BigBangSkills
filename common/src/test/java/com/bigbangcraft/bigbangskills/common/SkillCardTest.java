package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.ability.DefaultAbilityCatalog;
import com.bigbangcraft.bigbangskills.common.config.SkillFormulaConfig;
import com.bigbangcraft.bigbangskills.common.progression.SkillProgress;
import com.bigbangcraft.bigbangskills.common.skill.*;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class SkillCardTest {
    @Test void everyAbilityHasAnEffectAndLocalizedName() {
        var catalog = DefaultAbilityCatalog.all();
        assertEquals(DefaultSkills.registry().snapshot().keySet(), catalog.keySet());
        assertEquals(81, catalog.values().stream().mapToInt(java.util.List::size).sum());
        var formulas = SkillFormulaConfig.defaults();
        catalog.values().forEach(list -> list.forEach(a -> {
            assertFalse(SkillCard.name("bigbangskills.ability." + a.id()).startsWith("bigbangskills"));
            assertNotEquals("Efeito em avaliação.", SkillCard.effect(a), a.id());
            if (a.unlockLevel() > 0) assertTrue(SkillCard.chance(a, a.unlockLevel() - 1, formulas).isEmpty());
            SkillCard.chance(a, 100, formulas).ifPresent(v -> assertTrue(v >= 0 && v <= 100, a.id()));
        }));
    }

    @Test void hml16DefensiveVetoAndMiningChance(@TempDir Path dir) throws Exception {
        var file = dir.resolve("formulas.properties");
        Files.writeString(file, "acrobatics.dodge_chance_max=0\ncombat.unarmed.arrow_deflect_max_percent=0\n");
        var formulas = SkillFormulaConfig.loadOrCreate(file);
        for (String id : new String[]{"acrobatics.dodge", "unarmed.arrow_deflect", "mining.double_drops"}) {
            var a = DefaultAbilityCatalog.all().values().stream().flatMap(java.util.List::stream)
                    .filter(v -> v.id().equals(id)).findFirst().orElseThrow();
            assertEquals(id.startsWith("mining") ? 25 : 0, SkillCard.chance(a, 250, formulas).orElseThrow());
        }
    }

    @Test void differentProgressAndMilestones() {
        var id = SkillId.parse("bigbangskills:mining");
        var skill = DefaultSkills.registry().get(id).orElseThrow();
        var first = SkillCard.overview(skill, new SkillProgress(id, BigDecimal.ZERO, 1, 0));
        var fiftieth = SkillCard.overview(skill, new SkillProgress(id, skill.curve().totalXpForLevel(50), 50, 0));
        assertTrue(first.contains("Super Quebra"));
        assertFalse(fiftieth.contains("Super Quebra"));
        assertTrue(fiftieth.contains("Próximo marco · Nv. 100"));
        assertTrue(SkillCard.progress(BigDecimal.valueOf(20), BigDecimal.TEN, BigDecimal.valueOf(30)).getFirst().endsWith(" 50%"));
        assertTrue(SkillCard.progress(BigDecimal.TEN, BigDecimal.TEN, null).contains("Nível máximo"));
    }

    @Test void derivedHasParentsInsteadOfXp() {
        var id = SkillId.parse("bigbangskills:smelting");
        var lines = SkillCard.overview(DefaultSkills.registry().get(id).orElseThrow(), new SkillProgress(id, BigDecimal.ZERO, 2, 0));
        assertTrue(lines.contains("Mineração") && lines.contains("Reparo"));
        assertFalse(lines.stream().anyMatch(line -> line.contains("XP")));
    }
}
