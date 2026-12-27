package com.bigbangcraft.bigbangskills.common.leaderboard;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.progression.PlayerProgress;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

public final class LeaderboardService {
    private final Clock clock;
    private volatile Map<SkillId, List<LeaderboardEntry>> snapshots = Map.of();
    private volatile Instant refreshedAt = Instant.MIN;
    public LeaderboardService(Clock clock) { this.clock = clock; }
    public synchronized void refresh(Collection<PlayerProgress> players) {
        var ids = players.stream().flatMap(player -> player.skills().keySet().stream()).collect(Collectors.toSet());
        var next = new HashMap<SkillId, List<LeaderboardEntry>>();
        ids.forEach(skill -> next.put(skill, players.stream().map(player -> {
            var state = player.get(skill);
            return state == null || state.totalXp().signum() <= 0 ? null : new LeaderboardEntry(player.playerId(), state.totalXp());
        }).filter(Objects::nonNull).sorted(Comparator.comparing(LeaderboardEntry::totalXp).reversed().thenComparing(entry -> entry.playerId().toString())).limit(100).toList()));
        snapshots = Map.copyOf(next);
        refreshedAt = clock.instant();
    }
    public List<LeaderboardEntry> top(SkillId skill, int limit) { if (limit < 1) return List.of(); return snapshots.getOrDefault(skill, List.of()).stream().limit(Math.min(limit, 100)).toList(); }
    public Instant refreshedAt() { return refreshedAt; }
}
