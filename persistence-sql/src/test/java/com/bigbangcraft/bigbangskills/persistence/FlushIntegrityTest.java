package com.bigbangcraft.bigbangskills.persistence;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.config.RuntimePersistenceConfig;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService;
import com.bigbangcraft.bigbangskills.common.skill.*;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class FlushIntegrityTest {
    private final UUID player = UUID.randomUUID();
    private final SkillId mining = SkillId.parse("bigbangskills:mining");
    private final ProgressionScope scope = ProgressionScope.server("isolated");
    private final BlockingQueue<Runnable> main = new LinkedBlockingQueue<>();

    private void next() throws Exception {
        var task = main.poll(5, TimeUnit.SECONDS);
        assertNotNull(task);
        task.run();
    }

    @Test void onlyMatchingReplayCanFinishAPartialBatch(@TempDir Path dir) throws Exception {
        var event = UUID.randomUUID();
        var db = new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve("replay.db"));
        try (var repo = new JdbcProgressRepository(db, "one")) {
            repo.initialize();
            assertTrue(repo.applyOrConfirmDelta(event, player, mining, scope, BigDecimal.TEN, XpSource.BLOCK_BREAK, "ore").toCompletableFuture().join());
            assertTrue(repo.applyOrConfirmDelta(event, player, mining, scope, new BigDecimal("10.0"), XpSource.BLOCK_BREAK, "ore").toCompletableFuture().join());
            assertFalse(repo.applyOrConfirmDelta(event, player, mining, scope, BigDecimal.TEN, XpSource.ADMIN, "ore").toCompletableFuture().join());
            assertFalse(repo.applyOrConfirmDelta(event, player, mining, scope, BigDecimal.TEN, XpSource.BLOCK_BREAK, "other").toCompletableFuture().join());
            assertFalse(repo.applyOrConfirmDelta(UUID.randomUUID(), player, mining, scope, BigDecimal.valueOf(-11), XpSource.ADMIN, "reset").toCompletableFuture().join());
            assertEquals(1, repo.load(player, mining, scope).toCompletableFuture().join().orElseThrow().revision());
        }
        try (var other = new JdbcProgressRepository(db, "two")) {
            assertFalse(other.applyOrConfirmDelta(event, player, mining, scope, BigDecimal.TEN, XpSource.BLOCK_BREAK, "ore").toCompletableFuture().join());
        }
    }

    @Test void rejectedLedgerInsertIsNotAcknowledged(@TempDir Path dir) throws Exception {
        try (var scheduler = new ScheduledThreadPoolExecutor(1);
             var repo = new JdbcProgressRepository(new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve("xp.db")))) {
            scheduler.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
            repo.initialize();
            var registry = DefaultSkills.registry();
            var config = new RuntimePersistenceConfig(600, 1, 10, 10, List.of(Duration.ofSeconds(600)));
            var service = new PlayerProgressService(repo, registry, new GameplayService(registry),
                    config, main::add, scheduler, ignored -> {});
            service.start(() -> CompletableFuture.completedFuture(null));
            next();
            service.load(player, scope);
            next();
            var ore = new BlockBreakAction(player, "minecraft:iron_ore", "overworld", true, false, true, false, false, true);
            assertTrue(service.blockBreak(ore).accepted());
            try (var c = java.sql.DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("xp.db"));
                 var st = c.createStatement()) {
                st.execute("CREATE TRIGGER reject BEFORE INSERT ON xp_ledger BEGIN SELECT RAISE(ABORT,'blocked'); END");
            }
            service.flush();
            next();
            assertTrue(repo.load(player, mining, scope).toCompletableFuture().join().isEmpty());
            assertEquals(0, service.status().saves());
            assertEquals(1, service.status().pendingOperations());
            assertEquals(1, service.status().saveFailures());
        }
    }
}
