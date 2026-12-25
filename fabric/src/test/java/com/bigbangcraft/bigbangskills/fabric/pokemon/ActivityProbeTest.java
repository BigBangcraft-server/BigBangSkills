package com.bigbangcraft.bigbangskills.fabric.pokemon;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.bigbangcraft.bigbangskills.fabric.pokemon.ActivityProbe.State.CLEAR;
import static com.bigbangcraft.bigbangskills.fabric.pokemon.ActivityProbe.State.PROTECTED;
import static com.bigbangcraft.bigbangskills.fabric.pokemon.ActivityProbe.State.UNKNOWN;
import static org.junit.jupiter.api.Assertions.*;

public class ActivityProbeTest {
    @Test void partialAndAbsentCoverageDoNotPermitEffects() {
        var partial = ActivityProbe.verdict("safari", "visitors only", false, () -> false);
        var absent = ActivityProbe.verdict("arena", "unavailable", true);
        assertEquals(UNKNOWN, partial.state());
        assertEquals(UNKNOWN, absent.state());
        assertFalse(ActivityProbe.allows(List.of(partial)));
        assertFalse(ActivityProbe.allows(List.of(absent)));
        assertTrue(ActivityProbe.allows(List.of()));
    }

    @Test void liveProtectionTakesPrecedenceOverUncertainty() {
        var blocked = ActivityProbe.verdict("raid", "queue", false, () -> {
            throw new NoSuchMethodException();
        }, () -> true);
        assertEquals(PROTECTED, blocked.state());
        assertFalse(ActivityProbe.allows(List.of(blocked)));
    }

    @Test void readinessFailureBlocksEvenAnOtherwiseAuthoritativeApi() {
        var clear = ActivityProbe.verdict("arena", "complete", true, () -> false);
        var broken = ActivityProbe.verdict("arena", "complete", true, () -> {
            throw new NoClassDefFoundError();
        }, () -> false);
        assertEquals(CLEAR, clear.state());
        assertEquals(UNKNOWN, broken.state());
        assertTrue(ActivityProbe.allows(List.of(clear)));
        assertFalse(ActivityProbe.allows(List.of(clear, broken)));
    }

    public static boolean confirmed(int value) {
        return value == 42;
    }

    public boolean nonstatic(int value) {
        return value == 42;
    }

    @Test void bindsOnlyExactPublicStaticApi() throws ReflectiveOperationException {
        var owner = getClass().getName();
        var loader = getClass().getClassLoader();
        var method = ActivityProbe.publicStatic(loader, owner, "confirmed", boolean.class, int.class);
        assertEquals(true, method.invoke(null, 42));
        assertThrows(NoSuchMethodException.class,
                () -> ActivityProbe.publicStatic(loader, owner, "confirmed", boolean.class, Integer.class));
        assertThrows(NoSuchMethodException.class,
                () -> ActivityProbe.publicStatic(loader, owner, "confirmed", Boolean.class, int.class));
        assertThrows(NoSuchMethodException.class,
                () -> ActivityProbe.publicStatic(loader, owner, "nonstatic", boolean.class, int.class));
    }
}
