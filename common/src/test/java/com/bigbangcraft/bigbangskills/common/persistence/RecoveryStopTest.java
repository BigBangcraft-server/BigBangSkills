package com.bigbangcraft.bigbangskills.common.persistence;

import com.bigbangcraft.bigbangskills.api.ProgressionScope;
import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.api.XpSource;
import com.bigbangcraft.bigbangskills.common.config.RuntimePersistenceConfig;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService.PendingSave;
import java.nio.file.Files;
import java.nio.file.Path;
import com.bigbangcraft.bigbangskills.common.skill.BlockBreakAction;
import com.bigbangcraft.bigbangskills.common.skill.DefaultSkills;
import com.bigbangcraft.bigbangskills.common.skill.GameplayService;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryStopTest {
    @org.junit.jupiter.api.io.TempDir Path root;
    private final UUID player = UUID.randomUUID();
    private final ProgressionScope scope = ProgressionScope.server("test");
    private final SkillId mining = SkillId.parse("bigbangskills:mining");
    private final List<String> logs = new ArrayList<>();

    private static class Repo implements ProgressRepository {
        final java.util.Map<UUID, PendingSave> ledger = new java.util.HashMap<>();
        int limit = Integer.MAX_VALUE;
        @Override public CompletionStage<Optional<ProgressRow>> load(UUID id, SkillId skill, ProgressionScope scope) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        @Override public CompletionStage<Boolean> applyDelta(UUID id, UUID player, SkillId skill, ProgressionScope scope,
                                                             BigDecimal amount, XpSource source, String reason) {
            var e = new PendingSave(id, player, skill, scope, amount, source, reason);
            if (ledger.size() >= limit) return CompletableFuture.completedFuture(false);
            return CompletableFuture.completedFuture(ledger.computeIfAbsent(id, ignored -> e).equals(e));
        }
        @Override public void close() {}
    }

    @Test void failedWriteKeepsAcceptedXpBoundedAndReportsOverload() throws Exception {
        var repo = new Repo();
        var registry = DefaultSkills.registry();
        var journal = new PendingXpLog(root.resolve("xp"), "db");
        var scheduler = Executors.newSingleThreadScheduledExecutor();
        var initialized = new CompletableFuture<Void>();
        var ready = new CompletableFuture<Void>();
        var service = new PlayerProgressService(repo, registry, new GameplayService(registry),
                new RuntimePersistenceConfig(60, 1, 1, 2, List.of(Duration.ofSeconds(10))),
                task -> { task.run(); ready.complete(null); }, scheduler, logs::add);
        try {
            var action = new BlockBreakAction(player, "minecraft:iron_ore", "minecraft:overworld", true, false, true, false, false, true);
            service.enableRecovery(root.resolve("xp"), "db");
            service.start(() -> initialized);
            service.load(player, scope);
            assertEquals("profile_loading_queued", service.blockBreak(action).reason());
            assertEquals("profile_loading_queue_full", service.blockBreak(action).reason());
            assertFalse(service.adminSet(UUID.randomUUID(), mining, BigDecimal.ONE, scope, "test").toCompletableFuture().join().accepted());
            initialized.complete(null);
            ready.get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertEquals(1, service.status().pendingOperations());
            repo.limit = 0;
            service.flush();
            assertEquals(PlayerProgressService.State.FAILED, service.state(player));
            var last = service.blockBreak(action);
            assertTrue(last.accepted());
            assertEquals("persistence_queue_full", service.blockBreak(action).reason());
            assertEquals(2, service.status().pendingOperations());
            assertThrows(java.util.concurrent.CompletionException.class, () -> service.shutdown().toCompletableFuture().join());
            assertFalse(service.blockBreak(action).accepted());
            assertTrue(logs.stream().anyMatch(line -> line.contains("XP rejected")));
            assertTrue(logs.stream().anyMatch(line -> line.contains("pending events=2")));
            repo.limit = 2;
            journal.recover(repo);
            assertEquals(2, repo.ledger.size());
            assertTrue(repo.ledger.containsKey(last.requestId()));
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test void lateCompletionOnlyDrainsTheTailWithoutReenteringTheServer() throws Exception {
        verifyTail(false);
    }

    @Test void lateCompletionAfterTimeoutCannotSubmitTheTail() throws Exception {
        verifyTail(true);
    }

    private void verifyTail(boolean timeout) throws Exception {
        var first = new CompletableFuture<Boolean>();
        var requests = new ArrayList<UUID>();
        var repo = new Repo() {
            @Override public CompletionStage<Boolean> applyDelta(UUID id, UUID player, SkillId skill, ProgressionScope scope,
                                                                 BigDecimal amount, XpSource source, String reason) {
                requests.add(id);
                return requests.size() == 1 ? first : CompletableFuture.completedFuture(true);
            }
        };
        var scheduler = Executors.newSingleThreadScheduledExecutor();
        var registry = DefaultSkills.registry();
        var ready = new CompletableFuture<Void>();
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var service = new PlayerProgressService(repo, registry, new GameplayService(registry), new RuntimePersistenceConfig(60, 1, 1, 4, List.of(Duration.ofSeconds(10))),
                task -> { calls.incrementAndGet(); task.run(); ready.complete(null); }, scheduler, logs::add);
        try {
            service.load(player, scope);
            service.enableRecovery(root.resolve("xp"), "db");
            service.start(() -> CompletableFuture.completedFuture(null));
            ready.get(5, java.util.concurrent.TimeUnit.SECONDS);
            var action = new BlockBreakAction(player, "minecraft:iron_ore", "minecraft:overworld", true, false, true, false, false, true);
            var a = service.blockBreak(action);
            service.flush();
            var b = service.blockBreak(action);
            var waiter = service.unload(player);
            var stop = service.shutdown();
            assertSame(stop, service.shutdown());
            assertEquals(List.of(a.requestId()), requests);
            int before = calls.get();
            if (timeout) {
                var failure = assertThrows(java.util.concurrent.ExecutionException.class,
                        () -> stop.toCompletableFuture().get(5, java.util.concurrent.TimeUnit.SECONDS));
                assertInstanceOf(java.util.concurrent.TimeoutException.class, failure.getCause());
                assertTrue(waiter.toCompletableFuture().isCompletedExceptionally());
                first.complete(true);
                assertEquals(List.of(a.requestId()), requests);
                assertEquals(before, calls.get());
                var recovered = new Repo();
                new PendingXpLog(root.resolve("xp"), "db").recover(recovered);
                assertEquals(java.util.Set.of(a.requestId(), b.requestId()), recovered.ledger.keySet());
                return;
            }
            first.complete(true);
            stop.toCompletableFuture().get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertTrue(waiter.toCompletableFuture().isDone());
            assertEquals(before, calls.get());
            assertEquals(List.of(a.requestId(), b.requestId()), requests);
            try (var files = Files.list(root.resolve("xp"))) { assertEquals(0, files.count()); }
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test void legacyCheckpointBlocksRecoveryWithoutModifyingFiles() throws Exception {
        var old = Files.writeString(root.resolve("bigbangskills-pending-xp.dat"), "old");
        var log = new PendingXpLog(root.resolve("xp"), "db");
        assertThrows(java.io.UncheckedIOException.class, () -> log.recover(new Repo()));
        assertEquals("old", Files.readString(old));
    }

    @Test void stopBeforeInitializationCannotCreateAwardsFromUnvalidatedActions() throws Exception {
        var repo = new Repo();
        var scheduler = Executors.newSingleThreadScheduledExecutor();
        var registry = DefaultSkills.registry();
        var init = new CompletableFuture<Void>();
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var service = new PlayerProgressService(repo, registry, new GameplayService(registry),
                new RuntimePersistenceConfig(60, 1, 1, 2, List.of(Duration.ofSeconds(10))),
                task -> { calls.incrementAndGet(); task.run(); }, scheduler, logs::add);
        try {
            service.enableRecovery(root.resolve("xp"), "db");
            service.start(() -> init);
            service.load(player, scope);
            var action = new BlockBreakAction(player, "minecraft:iron_ore", "minecraft:overworld", true, false, true, false, false, true);
            assertEquals("profile_loading_queued", service.blockBreak(action).reason());
            service.shutdown().toCompletableFuture().get(3, java.util.concurrent.TimeUnit.SECONDS);
            init.complete(null);
            assertTrue(logs.stream().anyMatch(line -> line.contains("unvalidated actions without XP=1")));
            assertEquals(0, calls.get());
            assertTrue(repo.ledger.isEmpty());
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test void retryOfFailedProfileDoesNotFlushOtherPlayers() throws Exception {
        var repo = new Repo();
        var scheduler = Executors.newSingleThreadScheduledExecutor();
        var registry = DefaultSkills.registry();
        var main = new java.util.concurrent.LinkedBlockingQueue<Runnable>();
        var service = new PlayerProgressService(repo, registry, new GameplayService(registry),
                new RuntimePersistenceConfig(60, 2, 1, 3, List.of(Duration.ofMillis(100))),
                main::add, scheduler, logs::add);
        try {
            var other = UUID.randomUUID();
            service.enableRecovery(root.resolve("xp"), "db");
            service.start(() -> CompletableFuture.completedFuture(null));
            main.poll(5, java.util.concurrent.TimeUnit.SECONDS).run();
            for (var id : List.of(player, other)) {
                service.load(id, scope);
                main.poll(5, java.util.concurrent.TimeUnit.SECONDS).run();
            }
            var first = service.blockBreak(new BlockBreakAction(player, "minecraft:stone", "overworld",
                    true, false, true, false, false, true));
            assertTrue(first.accepted());
            repo.limit = 0;
            service.flush();
            main.poll(5, java.util.concurrent.TimeUnit.SECONDS).run();
            assertEquals(PlayerProgressService.State.FAILED, service.state(player));
            var second = service.blockBreak(new BlockBreakAction(other, "minecraft:stone", "overworld",
                    true, false, true, false, false, true));
            assertTrue(second.accepted());
            repo.limit = 2;
            main.poll(5, java.util.concurrent.TimeUnit.SECONDS).run(); // targeted retry
            main.poll(5, java.util.concurrent.TimeUnit.SECONDS).run(); // confirmation
            assertEquals(java.util.Set.of(first.requestId()), repo.ledger.keySet());
            assertEquals(PlayerProgressService.State.DIRTY, service.state(other));
            assertEquals(1, service.status().pendingOperations());
            service.shutdown().toCompletableFuture().get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertEquals(java.util.Set.of(first.requestId(), second.requestId()), repo.ledger.keySet());
        } finally {
            scheduler.shutdownNow();
        }
    }
}
