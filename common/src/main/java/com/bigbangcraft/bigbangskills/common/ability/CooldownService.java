package com.bigbangcraft.bigbangskills.common.ability;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CooldownService {
    private final Clock clock;
    private final Map<UUID, Map<String, Instant>> availableAt = new ConcurrentHashMap<>();
    public CooldownService(Clock clock) { this.clock = clock; }
    public boolean ready(UUID playerId, String abilityId) { return !availableAt.getOrDefault(playerId, Map.of()).getOrDefault(abilityId, Instant.MIN).isAfter(clock.instant()); }
    public boolean consume(UUID playerId, String abilityId, Duration cooldown) {
        var now = clock.instant();
        var granted = new java.util.concurrent.atomic.AtomicBoolean();
        availableAt.compute(playerId, (ignored, states) -> {
            if (states == null) states = new ConcurrentHashMap<>();
            var existing = states.get(abilityId);
            if (existing == null || !existing.isAfter(now)) {
                states.put(abilityId, now.plus(cooldown));
                granted.set(true);
            }
            return states;
        });
        return granted.get();
    }
    private long nextSweep;
    void expire(Instant now) {
        if (now.getEpochSecond() < nextSweep) return;
        nextSweep = now.getEpochSecond() + 30;
        availableAt.keySet().forEach(id -> availableAt.computeIfPresent(id, (ignored, states) -> {
            states.values().removeIf(deadline -> !deadline.isAfter(now));
            return states.isEmpty() ? null : states;
        }));
    }
    public void clear(UUID playerId) { availableAt.remove(playerId); }
}
