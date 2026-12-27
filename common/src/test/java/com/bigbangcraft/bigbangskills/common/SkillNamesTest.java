package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.common.skill.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SkillNamesTest {
    @Test void portugueseNamesAndCanonicalPathsReachAllNineteenSkills() {
        var registry = DefaultSkills.registry();
        var names = new SkillNames(registry);
        for (var def : registry.snapshot().values()) {
            assertEquals(def.id(), names.resolve(def.id().path()));
            assertEquals(def.id(), names.resolve(def.id().toString()));
            assertEquals(def.id(), names.resolve(SkillMessages.text(def.nameKey(), SkillMessages.PT_BR)));
        }
        for (var token : new String[]{"ESPADA", "espadas", "sword", "swords"})
            assertEquals("swords", names.resolve(token).path());
        assertEquals("mining", names.resolve("mineracao").path());
        assertEquals("woodcutting", names.resolve("Corte de Madeira").path());
        assertEquals("woodcutting", names.resolve("woodcuting").path());
        assertTrue(names.suggestions().contains("espada"));
        assertNull(names.resolve("mod:swords"));
        assertNull(names.resolve("inexistente"));
    }
}
