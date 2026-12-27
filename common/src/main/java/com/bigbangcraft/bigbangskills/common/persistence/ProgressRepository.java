package com.bigbangcraft.bigbangskills.common.persistence;

import java.math.BigDecimal;
import com.bigbangcraft.bigbangskills.common.leaderboard.RankingValue;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CompletableFuture;
import com.bigbangcraft.bigbangskills.api.*;

public interface ProgressRepository extends AutoCloseable {
    CompletionStage<Optional<ProgressRow>> load(UUID playerId, SkillId skillId, ProgressionScope scope);
    default CompletionStage<List<ProgressRow>> loadAll(UUID playerId, Collection<SkillId> skills, ProgressionScope scope) {
        var futures = skills.stream().map(skill -> load(playerId, skill, scope).toCompletableFuture()).toList();
        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
            .thenApply(ignored -> futures.stream().map(CompletableFuture::join).flatMap(Optional::stream).toList());
    }
    default CompletionStage<List<LeaderboardRow>> leaderboard(SkillId skillId, ProgressionScope scope, int limit) { return CompletableFuture.completedFuture(List.of()); }
    int RANKING_BATCH = 512;
    default CompletionStage<List<RankingValue>> rankingBatch(ProgressionScope scope, RankingValue after) {
        return CompletableFuture.failedFuture(new UnsupportedOperationException("Ranking queries unavailable"));
    }

    CompletionStage<Boolean> applyDelta(UUID eventId, UUID playerId, SkillId skillId, ProgressionScope scope, BigDecimal delta, XpSource source, String reason);
    /** True only for a new commit or a verified replay of precisely the same operation. */
    default CompletionStage<Boolean> applyOrConfirmDelta(UUID eventId, UUID playerId, SkillId skillId,
            ProgressionScope scope, BigDecimal delta, XpSource source, String reason) {
        return applyDelta(eventId, playerId, skillId, scope, delta, source, reason);
    }
    /** Revision zero means the row must not exist. Do not fall back to an unconditional write. */
    default CompletionStage<Boolean> applyAdminDelta(UUID eventId, UUID playerId, SkillId skillId,
            ProgressionScope scope, BigDecimal delta, String reason, long expectedRevision) {
        return CompletableFuture.completedFuture(false);
    }
    @Override void close();
}
