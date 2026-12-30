package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EventBoundaryTest {
    private static final UUID PLAYER = UUID.randomUUID();
    private static final UUID SPECTATOR = UUID.randomUUID();
    record Area(String serverId) {
        public boolean contains(String server, String dimension, double x, double y, double z) {
            return dimension.equals("minecraft:overworld") && x <= 20;
        }
    }
    record Event(int configurationVersion, Optional<Area> area) {
        public String id() { return "event"; }
        public String serverId() { return "test"; }
        public boolean hasSpectator(UUID player) { return player.equals(SPECTATOR); }
        public boolean hasParticipant(UUID player) { return player.equals(PLAYER); }
    }
    record Api(Event def, Event active) {
        public List<Event> getEvents() { return List.of(def); }
        public Optional<Event> getSessionByPlayer(UUID player) { return Optional.empty(); }
        public Optional<Event> getActiveSession(String id) { return Optional.ofNullable(active); }
    }
    @Test void onlyKnownOutsidePlayersAndTargetsPass() throws Exception {
        var event = new Event(1, Optional.of(new Area("test")));
        var api = new Api(event, event);
        String world = "minecraft:overworld";
        assertFalse(EventBoundary.blocks(api, UUID.randomUUID(), world, 21, 0, 0));
        assertTrue(EventBoundary.blocks(api, SPECTATOR, world, 21, 0, 0));
        assertTrue(EventBoundary.blocks(api, PLAYER, world, 21, 0, 0));
        assertTrue(EventBoundary.blocks(api, null, world, 20, 0, 0));
        assertFalse(EventBoundary.blocks(api, null, world, 21, 0, 0));
        assertTrue(EventBoundary.blocks(new Api(new Event(2, event.area()), event), null, world, 21, 0, 0));
        assertTrue(EventBoundary.blocks(new Api(new Event(1, Optional.empty()), event), null, world, 21, 0, 0));
        assertThrows(ReflectiveOperationException.class, () -> EventBoundary.blocks(new Object(), PLAYER, world, 30, 0, 0));
    }
}
