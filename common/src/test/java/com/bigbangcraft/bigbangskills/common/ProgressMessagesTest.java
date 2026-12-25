package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.progression.PlayerProgress;
import com.bigbangcraft.bigbangskills.common.progression.SkillProgress;
import com.bigbangcraft.bigbangskills.common.skill.DefaultSkills;
import com.bigbangcraft.bigbangskills.common.skill.SkillMessageFormatter;
import com.bigbangcraft.bigbangskills.common.skill.SkillMessages;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProgressMessagesTest {
    private static final Locale PT = Locale.forLanguageTag("pt-BR");

    @Test void levelUpIncludesSkillAndBothLevels() {
        assertEquals("Mining advanced from level 4 to 5.", SkillMessages.text("level.up", Locale.US, "Mining", 4, 5));
        assertEquals("Mineração subiu do nível 4 para o 5.", SkillMessages.text("level.up", PT, "Mineração", 4, 5));
    }

    @Test void childMenusNameBothParents() {
        var player = new PlayerProgress(UUID.randomUUID());
        var registry = DefaultSkills.registry();
        for (String parent : new String[]{"mining", "repair", "fishing"}) {
            player.put(new SkillProgress(SkillId.parse("bigbangskills:" + parent), BigDecimal.ZERO, 1, 0));
        }
        player.refreshDerived();
        assertTrue(SkillMessageFormatter.skill(player, registry, "smelting", Locale.US).contains("Average level of Mining + Repair"));
        assertTrue(SkillMessageFormatter.skill(player, registry, "salvage", Locale.US).contains("Average level of Repair + Fishing"));
        assertTrue(SkillMessageFormatter.skill(player, registry, "smelting", PT).contains("Média dos níveis de Mineração + Reparo"));
        assertTrue(SkillMessageFormatter.skill(player, registry, "salvage", PT).contains("Média dos níveis de Reparo + Pesca"));
    }
}
