package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.common.progression.PracticeProgress;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PracticeProgressTest {
    @Test void independentPlayersAndRepeatedWithdrawals() {
        var start = PracticeProgress.EMPTY;
        var a = start.earn(10, "minecraft:iron_ingot", 10);
        var b = start.earn(10, "minecraft:iron_ingot", 0);
        assertEquals(110, a.hundredths());
        assertEquals(100, b.hundredths());
        assertEquals(0, start.hundredths());
        var reload = new PracticeProgress(a.hundredths(), a.day(), a.items());
        assertSame(reload, reload.earn(10, "minecraft:iron_ingot", 10));
        assertSame(reload, reload.earn(9, "minecraft:gold_ingot", 10));
        assertEquals(215, reload.earn(11, "minecraft:iron_ingot", 5).hundredths());
        assertSame(b, b.earn(10, "minecraft:iron_ingot", 10));
    }

    @Test void boundedAndNoCreditForInvalidInputs() {
        var value = PracticeProgress.EMPTY;
        assertSame(value, value.earn(2, "", 10));
        for (int i=0; i<100; i++) value = value.earn(2, "minecraft:tool_" + i, 10);
        assertEquals(1100, value.hundredths());
        assertEquals(10, value.items().size());
        assertEquals(1200, value.earn(3, "minecraft:iron_sword", 999).hundredths());
        assertEquals(1, value.earn(3, "minecraft:iron_sword", -1).items().size());
        assertThrows(UnsupportedOperationException.class, value.items()::clear);
    }

    @Test void requireOneUsedAndUnbrokenTool() {
        assertFalse(PracticeProgress.wornTool(1, 0, 100));
        assertFalse(PracticeProgress.wornTool(1, 9, 100));
        assertTrue(PracticeProgress.wornTool(1, 10, 100));
        assertFalse(PracticeProgress.wornTool(2, 10, 100));
        assertFalse(PracticeProgress.wornTool(1, 100, 100));
        assertFalse(PracticeProgress.wornTool(1, 0, 0));
    }
}
