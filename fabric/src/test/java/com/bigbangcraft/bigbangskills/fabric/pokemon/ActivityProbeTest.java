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

    public record Point(String getDimension, double getX, double getY, double getZ) {}

    @Test void arenaEdgeAndSpectatorRangeAreDimensionSpecificAndNeverGrantExit() throws Exception {
        var center = new Point("minecraft:overworld", 2, 0, -1);
        String dim = center.getDimension();
        assertTrue(ActivityProbe.nearby(center, dim, 7, 0, -1, 5, false));
        assertFalse(ActivityProbe.nearby(center, dim, 7.01, 0, -1, 5, false));
        assertTrue(ActivityProbe.nearby(center, dim, 32, 0, -1, 5, true));
        assertTrue(ActivityProbe.nearby(center, dim, 26, 0, -1, 1, true));
        assertFalse(ActivityProbe.nearby(center, "minecraft:the_nether", 2, 0, -1, 5, true));
        var outside = ActivityProbe.verdict("tour", "partial", false,
                () -> ActivityProbe.nearby(center, dim, 33, 0, -1, 5, true));
        assertEquals(UNKNOWN, outside.state());
        assertFalse(ActivityProbe.allows(List.of(outside)));
        assertEquals(UNKNOWN, ActivityProbe.verdict("tour", "bad", false,
                () -> ActivityProbe.nearby(center, dim, 2, 0, -1, 0, true)).state());
    }

    @Test void spectatorCanEnterAndLeaveWithoutAnOldAuthorizationOrPermanentVeto() {
        var watches = new ActivityProbe.Spectators<java.util.Set<java.util.UUID>>();
        var battle = java.util.concurrent.ConcurrentHashMap.<java.util.UUID>newKeySet();
        var player = java.util.UUID.randomUUID();
        // Keep key identity stable while changing the set exposed by the provider.
        var key = java.util.Set.of(java.util.UUID.randomUUID());
        watches.started(key);
        assertFalse(watches.watching(player, b -> false, b -> battle));
        battle.add(player);
        assertTrue(watches.watching(player, b -> false, b -> battle));
        assertFalse(watches.watching(player, b -> true, b -> battle));
        battle.remove(player);
        assertFalse(watches.watching(player, b -> false, b -> battle));
        battle.add(player);
        watches.ended(key);
        assertFalse(watches.watching(player, b -> false, b -> battle));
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
