package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.api.ProgressionScope;
import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.api.XpSource;
import com.bigbangcraft.bigbangskills.common.config.RuntimePersistenceConfig;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService;
import com.bigbangcraft.bigbangskills.common.persistence.ProgressRepository;
import com.bigbangcraft.bigbangskills.common.persistence.ProgressRow;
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

class PlayerProgressServiceTest {
    private static final SkillId MINING = SkillId.parse("bigbangskills:mining");
    private static final ProgressionScope SCOPE = ProgressionScope.server("test");

    @Test void protectedActivityRejectsEverySkillBeforeQueueAndEffects() {
        var repo = new ControlledRepository();
        var registry = DefaultSkills.registry();
        var service = new PlayerProgressService(repo, registry, new GameplayService(registry), config(),
                Runnable::run, Executors.newSingleThreadScheduledExecutor(), ignored -> {});
        var id = UUID.randomUUID();
        var allowed = new java.util.concurrent.atomic.AtomicBoolean();
        service.setGameplayGate(player -> player.equals(id) && allowed.get());
        service.start(() -> CompletableFuture.completedFuture(null));
        service.load(id, SCOPE);
        try {
            assertEquals("protected_activity", service.blockBreak(action(id)).reason());
            assertEquals("protected_activity", service.blockBreak(action(id), BigDecimal.ONE, BigDecimal.ONE).reason());
            repo.load.complete(Optional.empty());
            assertEquals(19, registry.snapshot().size());
            for (var skill : registry.snapshot().keySet()) {
                var result = service.award(new com.bigbangcraft.bigbangskills.common.skill.SkillAwardAction(
                        id, skill, BigDecimal.TEN, XpSource.INTEGRATION, "test", SCOPE, true, false, false, true));
                assertEquals("protected_activity", result.reason(), skill.toString());
                assertNull(result.requestId());
                assertEquals(com.bigbangcraft.bigbangskills.common.skill.BlockBreakEffect.none(), result.blockEffect());
            }
            assertEquals(0, service.status().pendingOperations());
            allowed.set(true);
            assertTrue(service.blockBreak(action(id)).accepted());
            allowed.set(false);
            assertEquals("protected_activity", service.blockBreak(action(id)).reason());
            assertEquals(1, service.status().pendingOperations());
        } finally {
            repo.save.complete(true);
            service.shutdown().toCompletableFuture().join();
        }
        assertEquals(1, repo.saved.size());
    }

    @Test void combatReceiptsCannotBypassEntryOrExitLock() {
        var repo = new ControlledRepository();
        var registry = DefaultSkills.registry();
        var service = new PlayerProgressService(repo, registry, new GameplayService(registry), config(),
                Runnable::run, Executors.newSingleThreadScheduledExecutor(), ignored -> {});
        var id = UUID.randomUUID();
        var swords = SkillId.parse("bigbangskills:swords");
        var engine = new com.bigbangcraft.bigbangskills.common.skill.CombatSkillEngine(() -> .999);
        var allowed = new java.util.concurrent.atomic.AtomicBoolean(false);
        service.setGameplayGate(actor -> allowed.get());
        service.start(() -> CompletableFuture.completedFuture(null));
        service.load(id, SCOPE);
        repo.load.complete(Optional.empty());
        try {
            var player = service.progress(id).orElseThrow();
            var action = new com.bigbangcraft.bigbangskills.common.skill.CombatAction(id, swords, "minecraft:diamond_sword",
                    BigDecimal.ONE, 7, 1, false, false, false, SCOPE);
            for (boolean clear : new boolean[]{false, true, false}) {
                allowed.set(clear);
                var first = new com.bigbangcraft.bigbangskills.common.skill.CombatReceipt(engine.resolve(player, action), BigDecimal.ONE, 10);
                var last = new com.bigbangcraft.bigbangskills.common.skill.CombatReceipt(engine.resolve(player, action), BigDecimal.ONE, 3);
                var before = player.get(swords).totalXp().intValueExact();
                assertEquals(clear, service.award(first.settle(engine, false, 7, 3).award()).accepted());
                assertEquals(clear, service.award(last.settle(engine, true, 0, 0).award()).accepted());
                assertEquals(before + (clear ? 10 : 0), player.get(swords).totalXp().intValueExact());
            }
            assertEquals(2, service.status().pendingOperations());
        } finally {
            repo.save.complete(true);
            service.shutdown().toCompletableFuture().join();
        }
        assertEquals(2, repo.saved.size());
    }

    @Test void queuesXpBeforeLoadAndKeepsNewMutationDuringSave() {
        var repository = new ControlledRepository();
        var registry = DefaultSkills.registry();
        var service = new PlayerProgressService(repository, registry, new GameplayService(registry), config(), Runnable::run, Executors.newSingleThreadScheduledExecutor(), ignored -> {});
        service.start(() -> CompletableFuture.completedFuture(null));
        var player = UUID.randomUUID();
        service.load(player, SCOPE);
        var first = service.blockBreak(action(player), BigDecimal.ONE, BigDecimal.ONE);
        assertEquals("profile_loading_queued", first.reason());
        repository.load.complete(Optional.empty());
        assertEquals(BigDecimal.ONE, service.progress(player).orElseThrow().get(MINING).totalXp());

        service.flush();
        assertEquals(1, repository.saved.size());
        var second = service.blockBreak(action(player), BigDecimal.ONE, BigDecimal.ONE);
        assertTrue(second.accepted());
        repository.save.complete(true);
        assertEquals(1, service.status().pendingOperations());
        service.flush();
        assertEquals(2, repository.saved.size());
        service.shutdown();
    }

    @Test void resetCountsOnlyAcceptedWritesAndSkipsDerivedSkillsInBulk() {
        var repository = new ControlledRepository();
        var registry = DefaultSkills.registry();
        var service = new PlayerProgressService(repository, registry, new GameplayService(registry), config(),
                Runnable::run, Executors.newSingleThreadScheduledExecutor(), ignored -> {});
        service.start(() -> CompletableFuture.completedFuture(null));
        var player = UUID.randomUUID();
        try {
            service.load(player, SCOPE);
            assertEquals(new PlayerProgressService.ResetSummary(0, 1),
                    service.adminReset(player, MINING, SCOPE).toCompletableFuture().join());
            repository.load.complete(Optional.empty());
            assertEquals(new PlayerProgressService.ResetSummary(0, 1),
                    service.adminReset(player, SkillId.parse("bigbangskills:salvage"), SCOPE).toCompletableFuture().join());
            assertTrue(service.adminSet(player, MINING, BigDecimal.TEN, SCOPE, "test").toCompletableFuture().join().accepted());
            assertEquals(new PlayerProgressService.ResetSummary(17, 17),
                    service.adminReset(player, null, SCOPE).toCompletableFuture().join());
            assertEquals(0, service.progress(player).orElseThrow().get(MINING).totalXp().signum());
        } finally {
            repository.save.complete(true);
            service.shutdown().toCompletableFuture().join();
        }
    }

    @Test void failedLocalAppendDoesNotMutateProfileOrAllowGameplayEffects(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        var repository = new ControlledRepository();
        var registry = DefaultSkills.registry();
        var main = new java.util.concurrent.LinkedBlockingQueue<Runnable>();
        var service = new PlayerProgressService(repository, registry, new GameplayService(registry), config(),
                main::add, Executors.newSingleThreadScheduledExecutor(), ignored -> {});
        var pending = dir.resolve("pending");
        service.enableRecovery(pending, "test");
        try {
            service.start(() -> CompletableFuture.completedFuture(null));
            main.poll(5, java.util.concurrent.TimeUnit.SECONDS).run();
            var player = UUID.randomUUID();
            service.load(player, SCOPE);
            repository.load.complete(Optional.empty());
            main.poll(5, java.util.concurrent.TimeUnit.SECONDS).run();
            java.nio.file.Files.delete(pending);
            java.nio.file.Files.writeString(pending, "not a directory");
            var ore = new BlockBreakAction(player, "minecraft:iron_ore", "overworld", true, false, true, false, false, true);
            assertEquals("recovery_unavailable", service.blockBreak(ore).reason());
            var child = new com.bigbangcraft.bigbangskills.common.skill.SkillAwardAction(player,
                    SkillId.parse("bigbangskills:smelting"), BigDecimal.valueOf(500), XpSource.INTEGRATION,
                    "smelt", SCOPE, true, false, false, true);
            assertEquals("recovery_unavailable", service.award(child).reason());
            assertEquals(0, service.progress(player).orElseThrow().get(SkillId.parse("bigbangskills:repair")).totalXp().signum());
            assertEquals(0, service.progress(player).orElseThrow().get(MINING).totalXp().signum());
            assertFalse(service.adminSet(player, MINING, BigDecimal.TEN, SCOPE, "admin").toCompletableFuture().join().accepted());
            assertEquals(0, service.status().pendingOperations());
        } finally {
            service.shutdown().toCompletableFuture().join();
        }
    }

    @Test void shutdownMustReportAnUnflushedBatch() {
        var repository = new ControlledRepository();
        var registry = DefaultSkills.registry();
        var service = new PlayerProgressService(repository, registry, new GameplayService(registry),
                new RuntimePersistenceConfig(60, 1, 2, 8, List.of(Duration.ofSeconds(1))),
                Runnable::run, Executors.newSingleThreadScheduledExecutor(), ignored -> {});
        service.start(() -> CompletableFuture.completedFuture(null));
        var player = UUID.randomUUID();
        service.load(player, SCOPE);
        repository.load.complete(Optional.empty());
        assertTrue(service.adminSet(player, MINING, BigDecimal.TEN, SCOPE, "test").toCompletableFuture().join().accepted());
        // Deliberately never acknowledge repository.save.
        var failure = assertThrows(java.util.concurrent.CompletionException.class,
                () -> service.shutdown().toCompletableFuture().join());
        assertInstanceOf(java.util.concurrent.TimeoutException.class, failure.getCause());
        assertEquals(1, service.status().pendingOperations());
    }

    @Test void adminSetUpdatesRuntimeCacheAndQueuesPersistence() {
        var repository = new ControlledRepository();
        var registry = DefaultSkills.registry();
        var service = new PlayerProgressService(repository, registry, new GameplayService(registry), config(), Runnable::run, Executors.newSingleThreadScheduledExecutor(), ignored -> {});
        service.start(() -> CompletableFuture.completedFuture(null));
        var player = UUID.randomUUID();
        service.load(player, SCOPE);
        repository.load.complete(Optional.empty());

        var result = service.adminSet(player, MINING, BigDecimal.valueOf(25), SCOPE, "test_admin").toCompletableFuture().join();

        assertTrue(result.accepted());
        assertEquals(0, BigDecimal.valueOf(25).compareTo(service.progress(player).orElseThrow().get(MINING).totalXp()));
        assertEquals(1, service.status().pendingOperations());
        service.shutdown();
    }

    @Test void disconnectDuringSaveDrainsNewDeltasBeforeReconnect() {
        var repository = new ControlledRepository();
        var registry = DefaultSkills.registry();
        var service = new PlayerProgressService(repository, registry, new GameplayService(registry), config(),
                Runnable::run, Executors.newSingleThreadScheduledExecutor(), ignored -> {});
        service.start(() -> CompletableFuture.completedFuture(null));
        var player = UUID.randomUUID();
        service.load(player, SCOPE);
        repository.load.complete(Optional.empty());
        assertTrue(service.blockBreak(action(player)).accepted());
        service.flush();
        assertTrue(service.blockBreak(action(player)).accepted());
        var unload = service.unload(player).toCompletableFuture();
        service.load(player, SCOPE);
        assertFalse(unload.isDone());
        assertFalse(service.blockBreak(action(player)).accepted());
        repository.save.complete(true);
        assertTrue(unload.isDone());
        assertEquals(2, repository.saved.stream().distinct().count());
        assertEquals(0, service.status().pendingOperations());
        assertEquals(PlayerProgressService.State.READY, service.state(player));
        service.shutdown().toCompletableFuture().join();
    }

    @Test void rejectsAdminAsGameplayAndInvalidAdminPrecision() {
        var repository = new ControlledRepository();
        var registry = DefaultSkills.registry();
        var service = new PlayerProgressService(repository, registry, new GameplayService(registry), config(),
                Runnable::run, Executors.newSingleThreadScheduledExecutor(), ignored -> {});
        service.start(() -> CompletableFuture.completedFuture(null));
        var player = UUID.randomUUID();
        service.load(player, SCOPE);
        repository.load.complete(Optional.empty());
        for (String invalid : List.of("1E+200", "0.00001", "10000000000000000"))
            assertFalse(service.adminSet(player, MINING, new BigDecimal(invalid), SCOPE, "set").toCompletableFuture().join().accepted());
        for (String id : List.of("mining", "smelting"))
            assertFalse(service.award(new com.bigbangcraft.bigbangskills.common.skill.SkillAwardAction(player,
                    SkillId.parse("bigbangskills:" + id), BigDecimal.TEN, XpSource.ADMIN, "restore", SCOPE,
                    true, false, false, true)).accepted());
        assertEquals(0, service.status().pendingOperations());
        service.shutdown().toCompletableFuture().join();
    }

    @Test void disconnectFlushesOnlyItsOwnQueueAndSecondLogoutCancelsRejoin() {
        var repository = new ControlledRepository();
        var registry = DefaultSkills.registry();
        var service = new PlayerProgressService(repository, registry, new GameplayService(registry),
                config(), Runnable::run, Executors.newSingleThreadScheduledExecutor(), ignored -> {});
        var first = UUID.randomUUID();
        var other = UUID.randomUUID();
        service.start(() -> CompletableFuture.completedFuture(null));
        repository.load.complete(Optional.empty());
        try {
            for (var player : List.of(first, other)) {
                service.load(player, SCOPE);
                assertTrue(service.blockBreak(action(player)).accepted());
            }
            var unloaded = service.unload(first);
            service.load(first, SCOPE);
            service.unload(first);
            assertEquals(1, repository.saved.size());
            repository.save.complete(true);
            assertTrue(unloaded.toCompletableFuture().isDone());
            assertTrue(service.progress(first).isEmpty());
            assertEquals(1, service.status().pendingOperations());
            assertEquals(PlayerProgressService.State.DIRTY, service.state(other));
        } finally {
            repository.save.complete(true);
            service.shutdown().toCompletableFuture().join();
        }
        assertEquals(2, repository.saved.stream().distinct().count());
    }

    private static RuntimePersistenceConfig config() { return new RuntimePersistenceConfig(60, 1, 4, 8, List.of(Duration.ofMillis(1))); }
    private static BlockBreakAction action(UUID player) { return new BlockBreakAction(player, "minecraft:iron_ore", "minecraft:overworld", true, false, true, false, false, true); }

    private static final class ControlledRepository implements ProgressRepository {
        private final CompletableFuture<Optional<ProgressRow>> load = new CompletableFuture<>();
        private final CompletableFuture<Boolean> save = new CompletableFuture<>();
        private final List<UUID> saved = new ArrayList<>();

        @Override public CompletionStage<Optional<ProgressRow>> load(UUID playerId, SkillId skillId, ProgressionScope scope) { return load; }
        @Override public CompletionStage<Boolean> applyDelta(UUID eventId, UUID playerId, SkillId skillId, ProgressionScope scope, BigDecimal delta, XpSource source, String reason) { saved.add(eventId); return save; }
        @Override public void close() {}
    }
}
