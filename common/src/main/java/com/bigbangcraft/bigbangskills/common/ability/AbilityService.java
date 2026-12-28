package com.bigbangcraft.bigbangskills.common.ability;

import com.bigbangcraft.bigbangskills.common.progression.ProgressionScale;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AbilityService {
    private final CooldownService cooldowns;
    private static final String NAMESPACE = "bigbangskills:";
    private final Map<UUID, Map<String, Instant>> active = new ConcurrentHashMap<>();
    public AbilityService(Clock clock) { this(new CooldownService(clock)); }
    private AbilityService(CooldownService cooldowns) { this.cooldowns = cooldowns; }
    public static AbilityService persistent(Clock clock, java.nio.file.Path file) {
        return new AbilityService(new CooldownService(clock, new CooldownFile(file)));
    }
    public static boolean inWindow(long prepared, long tick) {
        return tick >= prepared && tick - prepared < 80;
    }

    public static Duration levelDuration(int level, int capLevel, int increaseLevel) {
        if (capLevel < 1 || increaseLevel < 1) throw new IllegalArgumentException("Invalid ability duration formula");
        return Duration.ofSeconds(2L + Math.min(capLevel, Math.max(0, level)) / increaseLevel);
    }
    public boolean activate(UUID playerId, AbilityDefinition ability, int level, Instant now) {
        var duration = ability.duration().isZero() && ability.type() == AbilityType.ACTIVE
                ? levelDuration(level, ProgressionScale.RETRO_MODE ? 1000 : 50, ProgressionScale.RETRO_MODE ? 50 : 5) : ability.duration();
        return activate(playerId, ability, level, now, ability.cooldown(), duration);
    }
    public boolean activate(UUID playerId, AbilityDefinition ability, int level, Instant now, Duration cooldown, Duration duration) {
        if (level < ability.unlockLevel() || !cooldowns.consume(playerId, ability.id(), cooldown)) return false;
        if (ability.type() == AbilityType.ACTIVE) active.computeIfAbsent(playerId, ignored -> new ConcurrentHashMap<>()).put(ability.id(), now.plus(duration));
        return true;
    }
    public boolean available() { return cooldowns.available(); }
    public long secondsLeft(UUID playerId, String abilityId) {
        return cooldowns.secondsLeft(playerId, abilityId.startsWith(NAMESPACE) ? abilityId.substring(NAMESPACE.length()) : abilityId);
    }

    public boolean isActive(UUID playerId, String abilityId, Instant now) {
        var states = active.getOrDefault(playerId, Map.of());
        var local = abilityId.startsWith(NAMESPACE) ? abilityId.substring(NAMESPACE.length()) : abilityId;
        return states.getOrDefault(abilityId, Instant.MIN).isAfter(now)
                || states.getOrDefault(local, Instant.MIN).isAfter(now);
    }
    public void expire(Instant now) { cooldowns.expire(now); active.values().forEach(states -> states.entrySet().removeIf(entry -> !entry.getValue().isAfter(now))); }
    public void clearWhere(java.util.function.Predicate<UUID> blocked) {
        active.entrySet().removeIf(entry -> entry.getValue().isEmpty() || blocked.test(entry.getKey()));
    }
    public void clear(UUID playerId) { active.remove(playerId); /* Logout ends effects but must preserve cooldowns. */ }
}
