package com.bigbangcraft.bigbangskills.common.leaderboard;

import com.bigbangcraft.bigbangskills.common.persistence.SkillMetrics;
import com.bigbangcraft.bigbangskills.api.ProgressionScope;
import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.config.PilotAccess;
import com.bigbangcraft.bigbangskills.common.persistence.ProgressRepository;
import com.bigbangcraft.bigbangskills.common.progression.PowerLevelCalculator;
import com.bigbangcraft.bigbangskills.common.skill.SkillDefinition;
import com.bigbangcraft.bigbangskills.common.skill.SkillRegistry;
import com.bigbangcraft.bigbangskills.common.progression.PlayerProgress;
import com.bigbangcraft.bigbangskills.common.progression.SkillProgress;
import com.bigbangcraft.bigbangskills.common.skill.SkillRelationships;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletionStage;

/** A single immutable edition for the general board, skill boards and personal positions. */
public record Rankings(Instant asOf, Board overall, Map<SkillId, Board> skills) {
    public static final int PAGE_SIZE = 10;

    public record Score(UUID player, long level, BigDecimal xp, Instant updatedAt) {}

    public static final class Board {
        private static final Comparator<Score> BY_XP = Comparator.comparing(Score::xp).reversed()
                .thenComparing(Score::updatedAt, Comparator.reverseOrder()).thenComparing(Score::player, (left, right) -> {
                    // Unsigned order is identical to canonical UUID text, without allocating it per comparison.
                    int high = Long.compareUnsigned(left.getMostSignificantBits(), right.getMostSignificantBits());
                    return high != 0 ? high : Long.compareUnsigned(left.getLeastSignificantBits(), right.getLeastSignificantBits());
                });
        private final List<Score> scores;
        private final Map<UUID, Integer> positions = new HashMap<>();

        public static Board byXp(List<Score> scores) {
            return new Board(new ArrayList<>(scores), false);
        }

        private Board(List<Score> scores, boolean power) {
            scores.sort(power ? Comparator.comparingLong(Score::level).reversed().thenComparing(BY_XP) : BY_XP);
            this.scores = List.copyOf(scores);
            for (int i = 0; i < scores.size(); i++) positions.put(scores.get(i).player(), i + 1);
        }

        public int size() { return scores.size(); }
        public int pages() { return Math.max(1, Math.ceilDiv(size(), PAGE_SIZE)); }
        public int position(UUID player) { return positions.getOrDefault(player, 0); }
        public List<Score> page(int page) {
            if (page < 1 || page > pages()) return List.of();
            int start = (page - 1) * PAGE_SIZE;
            return scores.subList(start, start + Math.min(PAGE_SIZE, size() - start));
        }
    }

    /** Derived skills have no XP balance. Reuse the profile calculation, never add them to power. */
    public Board derived(SkillId child) {
        var profiles = new HashMap<UUID, PlayerProgress>();
        var dates = new HashMap<UUID, Instant>();
        for (var parent : SkillRelationships.parents(child)) {
            var board = skills.get(parent);
            if (board == null) continue;
            for (var row : board.scores) {
                profiles.computeIfAbsent(row.player(), PlayerProgress::new)
                        .put(new SkillProgress(parent, row.xp(), Math.toIntExact(row.level()), 0));
                dates.merge(row.player(), row.updatedAt(), (a, b) -> a.isAfter(b) ? a : b);
            }
        }
        var rows = new ArrayList<Score>();
        profiles.forEach((id, profile) -> {
            profile.refreshDerived();
            rows.add(new Score(id, profile.get(child).level(), BigDecimal.ZERO, dates.get(id)));
        });
        return new Board(rows, true);
    }

    public static CompletionStage<Rankings> load(ProgressRepository repository, ProgressionScope scope,
            SkillRegistry registry, PilotAccess access, Instant now, Map<UUID, Map<SkillId, BigDecimal>> pending) {
        return load(repository, scope, registry, access, now, pending, Set.of());
    }

    public static CompletionStage<Rankings> load(ProgressRepository repository, ProgressionScope scope,
            SkillRegistry registry, PilotAccess access, Instant now, Map<UUID, Map<SkillId, BigDecimal>> pending,
            Set<UUID> excluded) {
        return new Builder(registry, access, now, pending, Set.copyOf(excluded)).read(repository, scope, null);
    }

    private static final class Builder {
        private final Map<SkillId, SkillDefinition> definitions;
        private final Map<SkillId, List<Score>> bySkill = new HashMap<>();
        private final Map<UUID, Score> totals = new HashMap<>();
        private final long initialPower;
        private final PilotAccess access;
        private final Set<UUID> excluded;
        private final Instant now;
        private final Map<UUID, Map<SkillId, BigDecimal>> pending;

        Builder(SkillRegistry registry, PilotAccess access, Instant now, Map<UUID, Map<SkillId, BigDecimal>> pending, Set<UUID> excluded) {
            this.excluded = excluded;
            definitions = registry.snapshot();
            definitions.values().stream().filter(PowerLevelCalculator::counts)
                    .forEach(def -> bySkill.put(def.id(), new ArrayList<>()));
            initialPower = bySkill.keySet().stream().mapToLong(id -> definitions.get(id).curve().initialLevel()).sum();
            this.access = access;
            this.now = now;
            this.pending = pending;
        }

        CompletionStage<Rankings> read(ProgressRepository repository, ProgressionScope scope, RankingValue cursor) {
            return repository.rankingBatch(scope, cursor).thenComposeAsync(rows -> {
                var started = SkillMetrics.start();
                for (var row : rows) {
                    // A flush can already have reached SQL. Replace the entire balance, never add it twice.
                    if (!pending.getOrDefault(row.player(), Map.of()).containsKey(row.skill())) add(row);
                }
                SkillMetrics.RANK_COMPUTE.finish(started);
                if (rows.size() == ProgressRepository.RANKING_BATCH) return read(repository, scope, rows.getLast());
                pending.forEach((player, values) -> values.forEach((skill, xp) -> add(new RankingValue(player, skill, xp, now))));
                var sorting = SkillMetrics.start();
                var boards = new HashMap<SkillId, Board>();
                bySkill.forEach((id, values) -> boards.put(id, new Board(values, false)));
                var edition = new Rankings(now, new Board(new ArrayList<>(totals.values()), true), Map.copyOf(boards));
                SkillMetrics.RANK_SORT.finish(sorting);
                return java.util.concurrent.CompletableFuture.completedFuture(edition);
            });
        }

        private void add(RankingValue row) {
            if (excluded.contains(row.player()) || !access.admits(row.player()) || !bySkill.containsKey(row.skill()) || row.xp().signum() <= 0) return;
            var def = definitions.get(row.skill());
            int level = def.curve().levelAt(row.xp(), def.maxLevel());
            bySkill.get(row.skill()).add(new Score(row.player(), level, row.xp(), row.updatedAt()));
            // Replace the baseline for just this skill, including sparse profiles.
            var previous = totals.getOrDefault(row.player(), new Score(row.player(), initialPower, BigDecimal.ZERO, Instant.MIN));
            totals.put(row.player(), new Score(row.player(), previous.level() + level - def.curve().initialLevel(), previous.xp().add(row.xp()),
                    previous.updatedAt().isAfter(row.updatedAt()) ? previous.updatedAt() : row.updatedAt()));
        }
    }
}
