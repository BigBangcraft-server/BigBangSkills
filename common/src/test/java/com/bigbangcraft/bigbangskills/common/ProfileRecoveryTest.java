package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.config.RuntimePersistenceConfig;
import com.bigbangcraft.bigbangskills.common.persistence.*;
import com.bigbangcraft.bigbangskills.common.skill.*;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProfileRecoveryTest {
    private static final ProgressionScope SCOPE = ProgressionScope.server("recovery");

    @Test void loadFailureDoesNotStrandAnotherProfile() {
        checkJoinDuringFailure(true);
    }

    @Test void saveFailureDoesNotStrandAnotherProfile() {
        checkJoinDuringFailure(false);
    }

    private static void checkJoinDuringFailure(boolean readFailure) {
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        var scheduler = new ScheduledThreadPoolExecutor(1);
        var registry = DefaultSkills.registry();
        var config = new RuntimePersistenceConfig(3600, 1, 4, 8, List.of(Duration.ofHours(1)));
        var repository = new ProgressRepository() {
            @Override public CompletionStage<Optional<ProgressRow>> load(UUID id, SkillId skill, ProgressionScope scope) {
                if (id.equals(first) && readFailure) return CompletableFuture.failedFuture(new IllegalStateException("read"));
                return CompletableFuture.completedFuture(Optional.empty());
            }

            @Override public CompletionStage<Boolean> applyDelta(UUID event, UUID id, SkillId skill, ProgressionScope scope,
                                                                 BigDecimal delta, XpSource source, String reason) {
                return CompletableFuture.failedFuture(new IllegalStateException("write"));
            }

            @Override public void close() {}
        };
        var service = new PlayerProgressService(repository, registry, new GameplayService(registry),
                config, Runnable::run, scheduler, ignored -> {});
        var initialized = new CompletableFuture<Void>();
        try {
            service.start(() -> initialized);
            service.load(first, SCOPE);
            assertEquals(PlayerProgressService.State.LOADING, service.state(first));
            initialized.complete(null);
            if (!readFailure) {
                assertTrue(service.blockBreak(ore(first)).accepted());
                service.flush();
            }
            assertEquals(PlayerProgressService.State.FAILED, service.state(first));
            assertFalse(service.status().databaseHealthy());
            service.load(second, SCOPE);
            assertEquals(PlayerProgressService.State.READY, service.state(second));
            assertTrue(service.blockBreak(ore(second)).accepted());
            assertEquals(PlayerProgressService.State.FAILED, service.state(first));
            assertEquals(readFailure ? 1 : 2, service.status().pendingOperations());
        } finally {
            // No real database or outstanding IO. Discard the scheduled retry.
            scheduler.shutdownNow();
            repository.close();
        }
    }

    private static BlockBreakAction ore(UUID player) {
        return new BlockBreakAction(player, "minecraft:iron_ore", "minecraft:overworld",
                true, false, true, false, false, true);
    }
}
