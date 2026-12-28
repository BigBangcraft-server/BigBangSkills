package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.config.*;
import com.bigbangcraft.bigbangskills.common.ability.DefaultAbilityCatalog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ConfigGuardTest {
    @Test void boundsOddsAndPositiveDivisors(@TempDir Path tmp) throws Exception {
        var file = tmp.resolve("formulas.properties");
        for (var invalid : List.of("mining.double_drops_max_percent=101","taming.pummel_chance=101",
                "combat.swords.rupture_chance_rank_1=101","abilities.duration_increase_level=0",
                "fishing.exploit_over_fish_limit=0","mining.double_drops_max_level=0")) {
            Files.writeString(file,invalid);
            assertThrows(IllegalArgumentException.class, () -> SkillFormulaConfig.loadOrCreate(file));
            assertEquals(invalid,Files.readString(file));
        }
        Files.writeString(file,"mining.double_drops_max_percent=0\nrepair.mastery_max_percent=200\n");
        assertEquals(200,SkillFormulaConfig.loadOrCreate(file).value("repair.mastery_max_percent"));
    }

    @Test void retroTranslatesKnownDefaultsInMemoryWithoutTouchingCustomValues(@TempDir Path tmp) throws Exception {
        var file = tmp.resolve("formulas.properties");
        var legacy = "abilities.duration_cap_level=50\nabilities.duration_increase_level=9\n"
                + "mining.double_drops_max_level=100\nmining.mother_lode_max_level=1000\n";
        Files.writeString(file, legacy);
        var config = SkillFormulaConfig.loadOrCreate(file);
        assertEquals(1000, config.value("abilities.duration_cap_level"));
        assertEquals(9, config.value("abilities.duration_increase_level"));
        assertEquals(1000, config.value("mining.double_drops_max_level"));
        assertEquals(1000, config.value("mining.mother_lode_max_level"));
        assertEquals(legacy, Files.readString(file));
        Files.writeString(file, "# scale=RETRO\n" + legacy);
        assertEquals(50, SkillFormulaConfig.loadOrCreate(file).value("abilities.duration_cap_level"));
    }

    @Test void overrideKeepsStoredCurveAndSetsBlastCooldown(@TempDir Path tmp) throws Exception {
        var file = tmp.resolve("skills.properties");
        var mining = SkillId.parse("bigbangskills:mining");
        var blast = DefaultAbilityCatalog.all().get(mining).stream()
                .filter(a -> a.id().equals("mining.blast_mining")).findFirst().orElseThrow();
        assertEquals(60,SkillConfig.loadOrCreate(file).abilityCooldown(blast).toSeconds());
        Files.writeString(file,Files.readString(file).replace("skill.fishing.xp_multiplier=1\n",
                "skill.fishing.xp_multiplier=1.5\n")+"skill.mining.ability_cooldown_override_seconds=240\n");
        var config = SkillConfig.loadOrCreate(file);
        assertEquals(240,config.abilityCooldown(blast).toSeconds());
        assertEquals(1.5,config.rule(SkillId.parse("bigbangskills:fishing")).xpMultiplier().doubleValue());
        assertEquals("LINEAR",config.experienceCurve());
    }
}
