package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CobbleEventsBoundaryTest {
    private static class Entry { private static World events; }
    private static class World {
        private final Object server = new Object();
        private boolean faulted;
        private final Journal journal = new Journal();
        private static boolean near(Integer position, Profile profile, Integer center) {
            return Math.abs(position - center) <= profile.radius();
        }
    }
    private record Profile(List<Integer> points, int radius) {}
    private record Run(Profile profile, Map<UUID, Integer> players) {}
    private static class Journal {
        private Run current;
        private Run active() { return current; }
    }

    @Test void observesLiveRegistrationAreaCancellationAndReload() throws Exception {
        var boundary = new CobbleEventsBoundary(Entry.class, Integer.class, Integer.class);
        var player = UUID.randomUUID();
        var world = Entry.events = new World();
        assertFalse(boundary.blocks(world.server, 10, player));
        world.journal.current = new Run(new Profile(List.of(0, 12), 2), new HashMap<>());
        assertTrue(boundary.blocks(world.server, 10, null));
        assertFalse(boundary.blocks(world.server, 15, player));
        world.journal.current.players.put(player, 0);
        assertTrue(boundary.blocks(world.server, 15, player));
        world.journal.current.players.remove(player);
        assertFalse(boundary.blocks(world.server, 15, player));
        world.journal.current = null;
        assertFalse(boundary.blocks(world.server, 10, player));
        Entry.events = new World();
        assertThrows(IllegalStateException.class, () -> boundary.blocks(world.server, 15, player));
        Entry.events.faulted = true;
        assertThrows(IllegalStateException.class, () -> boundary.blocks(Entry.events.server, 15, player));
        Entry.events = null;
        assertThrows(IllegalStateException.class, () -> boundary.blocks(world.server, 15, player));
    }

    @Test void incompatibleContractsCannotClearTheField() {
        assertThrows(NoSuchMethodException.class, () -> CobbleEventsBoundary.open(
                "0.2.0", getClass().getClassLoader(), Object.class));
        assertThrows(NoSuchFieldException.class, () -> new CobbleEventsBoundary(
                Object.class, Object.class, Integer.class));
    }
}
