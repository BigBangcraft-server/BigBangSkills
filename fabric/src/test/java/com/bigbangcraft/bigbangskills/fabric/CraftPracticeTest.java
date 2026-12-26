package com.bigbangcraft.bigbangskills.fabric;

import com.bigbangcraft.bigbangskills.common.progression.PracticeProgress;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CraftPracticeTest {
    @Test void persistenceKeepsTheAmountAndDailyGuardTogether() {
        var original = PracticeProgress.EMPTY.earn(100, "minecraft:iron_ingot", 10);
        var encoded = CraftPractice.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        var restored = CraftPractice.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow();
        assertEquals(original, restored);
        assertSame(restored, restored.earn(100, "minecraft:iron_ingot", 10));
        assertEquals("2,20", restored.earn(101, "minecraft:iron_ingot", 10).display());
    }
}
