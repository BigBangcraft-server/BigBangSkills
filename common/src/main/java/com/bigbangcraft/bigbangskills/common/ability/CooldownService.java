package com.bigbangcraft.bigbangskills.common.ability;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CooldownService {
    private final Clock clock;
    private final CooldownFile file;
    private boolean failed;
    private final Map<UUID, Map<String, Instant>> availableAt = new ConcurrentHashMap<>();
    public CooldownService(Clock clock) { this(clock, null); }

    CooldownService(Clock clock, CooldownFile file) {
        this.clock = clock;
        this.file = file;
        if (file != null) {
            try { file.restore(availableAt, clock.instant()); }
            catch (java.io.IOException | RuntimeException failure) { disable(failure); }
        }
    }

    private void disable(Exception error) {
        failed = true;
        System.getLogger(getClass().getName()).log(System.Logger.Level.ERROR,
                "Cooldown storage unavailable. Active abilities disabled until recovery.", error);
    }

    /** Whole seconds for display, rounded up until the exact expiry. */
    public synchronized long secondsLeft(UUID playerId, String abilityId) {
        var deadline = availableAt.getOrDefault(playerId, Map.of()).get(abilityId);
        var now = clock.instant();
        if (deadline == null || !deadline.isAfter(now)) return 0;
        var remaining = Duration.between(now, deadline);
        return remaining.getSeconds() + (remaining.getNano() == 0 ? 0 : 1);
    }

    public synchronized boolean available() { return !failed; }

    public synchronized boolean ready(UUID playerId, String abilityId) {
        return !failed && !availableAt.getOrDefault(playerId, Map.of()).getOrDefault(abilityId, Instant.MIN).isAfter(clock.instant());
    }

    public synchronized boolean consume(UUID playerId, String abilityId, Duration cooldown) {
        if (failed || cooldown.isNegative()) return false;
        var now = clock.instant();
        if (availableAt.getOrDefault(playerId, Map.of()).getOrDefault(abilityId, Instant.MIN).isAfter(now)) return false;
        if (cooldown.isZero()) return true;
        var deadline = now.plus(cooldown);
        availableAt.computeIfAbsent(playerId, ignored -> new ConcurrentHashMap<>()).put(abilityId, deadline);
        if (file != null) {
            try { file.append(playerId, abilityId, deadline, availableAt, now); }
            catch (java.io.IOException | RuntimeException failure) {
                availableAt.get(playerId).remove(abilityId);
                disable(failure);
                return false;
            }
        }
        return true;
    }
    private long nextSweep;
    synchronized void expire(Instant now) {
        if (now.getEpochSecond() < nextSweep) return;
        nextSweep = now.getEpochSecond() + 30;
        availableAt.keySet().forEach(id -> availableAt.computeIfPresent(id, (ignored, states) -> {
            states.values().removeIf(deadline -> !deadline.isAfter(now));
            return states.isEmpty() ? null : states;
        }));
        if (!failed && file != null) {
            try { file.maintain(availableAt, now); }
            catch (java.io.IOException | RuntimeException failure) { disable(failure); }
        }
    }

    /** Offline rollback only. Export unexpired deadlines without changing the source. */
    public static void exportLegacy(java.nio.file.Path source, java.nio.file.Path target, Instant now) throws java.io.IOException {
        new CooldownFile(source).exportLegacy(target, now);
    }
    public synchronized void clear(UUID playerId) { if (file == null) availableAt.remove(playerId); }
}
