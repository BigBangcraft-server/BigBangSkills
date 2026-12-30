package com.bigbangcraft.bigbangskills.fabric.pokemon;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CaptureJoinTest {
    @Test void onlyExactBattleAndTwoConfirmationsCanPay() {
        var join = new CaptureJoin<String, String>();
        var a = new String("battle");
        var b = new String("battle");
        assertNull(join.captured(a, "a", 0));
        assertNull(join.ended(b, true, 0));
        assertEquals("a", join.ended(a, true, 1));
        assertEquals("b", join.captured(b, "b", 1));
        assertNull(join.captured(b, "b", 2));
        assertNull(join.ended(b, false, 3));
        assertNull(join.ended(b, true, 4));
        join.expire(305);
        assertNull(join.captured(b, "b", 305));
        assertNull(join.ended(b, true, 606));
    }
}
