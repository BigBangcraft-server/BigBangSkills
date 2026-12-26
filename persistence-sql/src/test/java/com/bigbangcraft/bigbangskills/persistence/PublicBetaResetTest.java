package com.bigbangcraft.bigbangskills.persistence;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.config.RuntimePersistenceConfig;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService;
import com.bigbangcraft.bigbangskills.common.skill.*;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class PublicBetaResetTest {
    @Test void offlineResetPersistsAndDoesNotTouchOtherUuid(@TempDir Path dir) throws Exception {
        var source = new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve("public-beta.db"));
        var playerA = UUID.randomUUID(); var playerB = UUID.randomUUID();
        var mining = SkillId.parse("bigbangskills:mining"); var scope = ProgressionScope.server("default");
        try (var scheduler = new ScheduledThreadPoolExecutor(1); var repo = new JdbcProgressRepository(source)) {
            scheduler.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
            repo.initialize();
            assertTrue(repo.applyDelta(UUID.randomUUID(), playerA, mining, scope, BigDecimal.valueOf(42), XpSource.BLOCK_BREAK, "ore").toCompletableFuture().get(5, TimeUnit.SECONDS));
            assertTrue(repo.applyDelta(UUID.randomUUID(), playerB, mining, scope, BigDecimal.valueOf(17), XpSource.BLOCK_BREAK, "ore").toCompletableFuture().get(5, TimeUnit.SECONDS));
            var registry = DefaultSkills.registry();
            var service = new PlayerProgressService(repo, registry, new GameplayService(registry), RuntimePersistenceConfig.defaults(), Runnable::run, scheduler, ignored -> {});
            service.start(() -> CompletableFuture.completedFuture(null));
            assertEquals(new PlayerProgressService.ResetSummary(1, 1), service.adminReset(playerA, mining, scope).toCompletableFuture().get(5, TimeUnit.SECONDS));
            service.shutdown().toCompletableFuture().get(5, TimeUnit.SECONDS);
        }
        try (var reopened = new JdbcProgressRepository(source)) {
            reopened.initialize();
            assertEquals(0, reopened.load(playerA, mining, scope).toCompletableFuture().get(5, TimeUnit.SECONDS).orElseThrow().totalXp().signum());
            assertEquals(0, BigDecimal.valueOf(17).compareTo(reopened.load(playerB, mining, scope).toCompletableFuture().get(5, TimeUnit.SECONDS).orElseThrow().totalXp()));
        }
    }
}
