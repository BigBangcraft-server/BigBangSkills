package com.bigbangcraft.bigbangskills.common.notification;

import com.bigbangcraft.bigbangskills.api.SkillId;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;

/** THREAD SAFE; contains no Minecraft objects. */
public final class NotificationService {
    public record Feedback(UUID playerId, SkillId skillId, BigDecimal amount, int fromLevel, int toLevel) {}
    private record Bucket(UUID playerId, SkillId skillId, BigDecimal amount, int fromLevel, int toLevel, Instant openedAt) {}
    private final Duration window;
    private record Key(UUID playerId, SkillId skillId) {}
    private final HashMap<Key, Bucket> buckets = new HashMap<>();

    public NotificationService(Duration window) {
        if (window == null || window.isNegative() || window.isZero()) throw new IllegalArgumentException("window must be positive");
        this.window = window;
    }

    public synchronized List<Feedback> recordXp(UUID playerId, SkillId skillId, BigDecimal amount, int fromLevel, int toLevel, Instant now) {
        var key = new Key(playerId, skillId);
        var current = buckets.get(key);
        if (current == null) {
            buckets.put(key, new Bucket(playerId, skillId, amount, fromLevel, toLevel, now));
            return List.of();
        }
        if (now.isBefore(current.openedAt().plus(window))) {
            buckets.put(key, new Bucket(playerId, skillId, current.amount().add(amount), current.fromLevel(), toLevel, current.openedAt()));
            return List.of();
        }
        buckets.put(key, new Bucket(playerId, skillId, amount, fromLevel, toLevel, now));
        return List.of(feedback(current));
    }

    public synchronized List<Feedback> flush(Instant now) {
        var result = new ArrayList<Feedback>();
        buckets.values().removeIf(bucket -> {
            if (!now.isBefore(bucket.openedAt().plus(window))) { result.add(feedback(bucket)); return true; }
            return false;
        });
        return List.copyOf(result);
    }

    private final HashMap<UUID, Instant> lastAbilityAttempt = new HashMap<>();
    private final HashMap<UUID, Instant> queuedAfter = new HashMap<>();

    // Holding use produces more attempts. Only a new burst deserves a cooldown reminder.
    public synchronized boolean newAbilityAttempt(UUID player, Instant now) {
        var last = lastAbilityAttempt.put(player, now);
        return last == null || !now.isBefore(last.plusSeconds(5));
    }

    public synchronized boolean notifyQueued(UUID player, Instant now) {
        if (now.isBefore(queuedAfter.getOrDefault(player, Instant.MIN))) return false;
        queuedAfter.put(player, now.plusSeconds(10));
        return true;
    }

    private final HashMap<UUID, Instant> warnAfter = new HashMap<>();

    public synchronized java.util.Optional<String> profileWarning(UUID playerId, String reason, Instant now) {
        String key = switch (reason) {
            case "profile_loading_queue_full", "persistence_queue_full" -> "profile.full";
            case "profile_unloading" -> "profile.busy";
            case "recovery_unavailable" -> "profile.storage";
            default -> null;
        };
        if (key == null || now.isBefore(warnAfter.getOrDefault(playerId, Instant.MIN))) return java.util.Optional.empty();
        warnAfter.put(playerId, now.plusSeconds(10));
        return java.util.Optional.of(key);
    }

    public synchronized void clear(UUID playerId) {
        buckets.keySet().removeIf(key -> key.playerId().equals(playerId));
        warnAfter.remove(playerId);
        queuedAfter.remove(playerId);
        lastAbilityAttempt.remove(playerId);
    }

    private static Feedback feedback(Bucket bucket) { return new Feedback(bucket.playerId(), bucket.skillId(), bucket.amount(), bucket.fromLevel(), bucket.toLevel()); }
}
