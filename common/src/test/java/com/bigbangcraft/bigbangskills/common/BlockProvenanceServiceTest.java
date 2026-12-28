package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.common.antiexploit.BlockKey;
import com.bigbangcraft.bigbangskills.common.antiexploit.BlockProvenanceService;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class BlockProvenanceServiceTest {
    @Test void legacySnapshotIsReadableAndRewrittenInTheSameFormat(@TempDir Path dir) throws Exception {
        var file = dir.resolve("blocks.dat");
        var world = new UUID(7, 13);
        // Format v1, one section at chunk (-1, 2), section Y -1, bits 0 and 1.
        var legacy = ByteBuffer.allocate(52).putInt(0x42425350).putInt(1).putInt(1)
                .putLong(7).putLong(13).putInt(-1).putInt(2).putInt(-1).putInt(1).putLong(3);
        Files.write(file, legacy.array());
        var first = new BlockKey(world, -16, -16, 32);
        var second = new BlockKey(world, -15, -16, 32);
        try (var service = new BlockProvenanceService(2, file)) {
            service.loadAsync().toCompletableFuture().join();
            assertTrue(service.wasPlaced(first));
            assertTrue(service.wasPlaced(second));
            service.clear(first);
            service.shutdown(Duration.ofSeconds(5)).toCompletableFuture().join();
        }
        assertArrayEquals(legacy.putLong(44, 2).array(), Files.readAllBytes(file));
    }

    @Test void persistsPackedSectionAcrossRestartAndCleansEmptySection(@TempDir Path directory) throws Exception {
        var file = directory.resolve("data").resolve("provenance.dat");
        var world = UUID.randomUUID();
        var key = new BlockKey(world, -1, -17, -33);

        try (var first = new BlockProvenanceService(10, file)) {
            first.loadAsync().toCompletableFuture().get(2, TimeUnit.SECONDS);
            first.markPlaced(key);
            first.flushAsync().toCompletableFuture().get(2, TimeUnit.SECONDS);
        }

        try (var restarted = new BlockProvenanceService(10, file)) {
            restarted.loadAsync().toCompletableFuture().get(2, TimeUnit.SECONDS);
            assertTrue(restarted.reliable());
            assertTrue(restarted.wasPlaced(key));
            assertEquals(1, restarted.size());
            assertEquals(1, restarted.sectionCount());
            restarted.clear(key);
            restarted.flushAsync().toCompletableFuture().get(2, TimeUnit.SECONDS);
        }

        try (var cleaned = new BlockProvenanceService(10, file)) {
            cleaned.loadAsync().toCompletableFuture().get(2, TimeUnit.SECONDS);
            assertFalse(cleaned.wasPlaced(key));
            assertEquals(0, cleaned.size());
            assertEquals(0, cleaned.sectionCount());
        }
    }

    @Test void saturationStaysUntrustedAfterRestart(@TempDir Path dir) {
        var file = dir.resolve("provenance.dat");
        var world = UUID.randomUUID();
        var first = new BlockKey(world, 0, 0, 0);
        var second = new BlockKey(world, 1, 0, 0);
        var service = new BlockProvenanceService(1, file);
        service.loadAsync().toCompletableFuture().join();
        service.markPlaced(first);
        service.markPlaced(second);
        assertFalse(service.reliable());
        service.shutdown(java.time.Duration.ofSeconds(2)).toCompletableFuture().join();
        try (var restarted = new BlockProvenanceService(1, file)) {
            restarted.loadAsync().toCompletableFuture().join();
            assertFalse(restarted.reliable(), "missing positions must never be considered natural");
            assertTrue(restarted.wasPlaced(first));
        }
    }

    @Test void shutdownDrainsTheFinalSnapshot(@TempDir Path dir) {
        var file = dir.resolve("blocks.dat");
        var service = new BlockProvenanceService(64, file);
        service.loadAsync().toCompletableFuture().join();
        var world = UUID.randomUUID();
        for (int i = 0; i < 64; i++) service.markPlaced(new BlockKey(world, 16 * i, 0, 0));
        service.shutdown(java.time.Duration.ofSeconds(5)).toCompletableFuture().join();
        try (var next = new BlockProvenanceService(64, file)) {
            next.loadAsync().toCompletableFuture().join();
            assertTrue(next.reliable());
            assertEquals(64, next.size());
        }
    }

    @Test void fullIndexDoesNotAllocateEmptySections() {
        try (var service = new BlockProvenanceService(1)) {
            var world = UUID.randomUUID();
            for (int i = 0; i < 100; i++) service.markPlaced(new BlockKey(world, i * 16, 0, 0));
            assertEquals(1, service.sectionCount());
            assertFalse(service.reliable());
        }
    }

    @Test void repeatedMarksAndRemovalsAgreeWithASetAcrossSectionBoundaries() {
        var random = new Random(9824794);
        var keys = new BlockKey[512];
        for (int i = 0; i < keys.length; i++) {
            keys[i] = new BlockKey(new UUID(0, i % 3), random.nextInt(-17, 18),
                    random.nextInt(-17, 18), random.nextInt(-17, 18));
        }
        var expected = new HashSet<BlockKey>();
        try (var service = new BlockProvenanceService(keys.length)) {
            for (int i = 0; i < 20_000; i++) {
                var key = keys[random.nextInt(keys.length)];
                if (random.nextBoolean()) {
                    expected.add(key);
                    service.markPlaced(key);
                } else {
                    expected.remove(key);
                    service.clear(key);
                }
                assertEquals(expected.size(), service.size());
                assertEquals(expected.contains(key), service.wasPlaced(key));
            }
            for (var key : keys) {
                assertEquals(expected.remove(key), service.wasPlaced(key));
                service.clear(key);
            }
            assertEquals(0, service.size());
            assertEquals(0, service.sectionCount());
            assertTrue(service.reliable());
        }
    }

    @Test void startupMergesOverlapsOnceAndKeepsExactCapacity(@TempDir Path dir) {
        var file = dir.resolve("blocks.dat");
        var world = UUID.randomUUID();
        var shared = new BlockKey(world, -1, -1, -1);
        var stored = new BlockKey(world, -2, -1, -1);
        var fresh = new BlockKey(world, -3, -1, -1);
        try (var original = new BlockProvenanceService(3, file)) {
            original.loadAsync().toCompletableFuture().join();
            original.markPlaced(shared);
            original.markPlaced(stored);
            original.shutdown(Duration.ofSeconds(5)).toCompletableFuture().join();
        }
        try (var merged = new BlockProvenanceService(3, file)) {
            merged.markPlaced(shared);
            merged.markPlaced(fresh);
            assertFalse(merged.reliable());
            merged.loadAsync().toCompletableFuture().join();
            merged.markPlaced(stored);
            assertEquals(3, merged.size());
            assertTrue(merged.reliable());
            merged.clear(stored);
            merged.clear(stored);
            merged.clear(new BlockKey(world, -4, -1, -1));
            assertEquals(2, merged.size());
            merged.shutdown(Duration.ofSeconds(5)).toCompletableFuture().join();
        }
        try (var next = new BlockProvenanceService(3, file)) {
            next.loadAsync().toCompletableFuture().join();
            assertTrue(next.reliable());
            assertEquals(2, next.size());
            assertTrue(next.wasPlaced(shared));
            assertTrue(next.wasPlaced(fresh));
            assertFalse(next.wasPlaced(stored));
        }
    }

    @Test void overflowDuringStartupRemainsUntrustedAfterRestart(@TempDir Path dir) {
        var file = dir.resolve("blocks.dat");
        var world = UUID.randomUUID();
        try (var first = new BlockProvenanceService(1, file)) {
            first.loadAsync().toCompletableFuture().join();
            first.markPlaced(new BlockKey(world, 1, 0, 0));
            first.shutdown(Duration.ofSeconds(5)).toCompletableFuture().join();
        }
        try (var merged = new BlockProvenanceService(1, file)) {
            merged.markPlaced(new BlockKey(world, 2, 0, 0));
            assertThrows(CompletionException.class, () -> merged.loadAsync().toCompletableFuture().join());
            assertEquals(2, merged.size());
            assertFalse(merged.reliable());
            assertTrue(Files.exists(dir.resolve("blocks.dat.incomplete")));
        }
        try (var next = new BlockProvenanceService(1, file)) {
            next.loadAsync().toCompletableFuture().join();
            assertEquals(1, next.size());
            assertFalse(next.reliable());
        }
    }

    @Test void failedWriteBlocksCreditEvenAfterRecovery(@TempDir Path dir) throws Exception {
        var file = dir.resolve("blocks.dat");
        var obstacle = Files.createDirectory(dir.resolve("blocks.dat.tmp"));
        try (var service = new BlockProvenanceService(10, file)) {
            service.loadAsync().toCompletableFuture().join();
            service.markPlaced(new BlockKey(UUID.randomUUID(), 0, 0, 0));
            assertThrows(CompletionException.class, () -> service.flushAsync().toCompletableFuture().join());
            assertFalse(service.reliable());
            Files.delete(obstacle);
            service.shutdown(Duration.ofSeconds(5)).toCompletableFuture().join();
        }
        try (var next = new BlockProvenanceService(10, file)) {
            next.loadAsync().toCompletableFuture().join();
            assertEquals(1, next.size());
            assertFalse(next.reliable());
        }
    }

    @Test void unchangedBitsNeverScheduleAnotherSnapshot(@TempDir Path dir) throws Exception {
        var file = dir.resolve("blocks.dat");
        var world = UUID.randomUUID();
        var existing = new BlockKey(world, 1, 0, 1);
        try (var service = new BlockProvenanceService(1, file)) {
            service.loadAsync().toCompletableFuture().join();
            service.markPlaced(existing);
            service.flushAsync().toCompletableFuture().join();
            // A redundant write would now fail, regardless of filesystem clock resolution.
            Files.createDirectory(dir.resolve("blocks.dat.tmp"));
            service.markPlaced(existing);
            service.clear(new BlockKey(world, 2, 0, 1));
            service.shutdown(Duration.ofSeconds(5)).toCompletableFuture().join();
            assertTrue(service.reliable());
            assertEquals(1, service.size());
            assertTrue(service.wasPlaced(existing));
        }
    }

    @Test void shutdownSavesLastRemovalAndReplacementDuringAnEarlierWrite(@TempDir Path dir) {
        var file = dir.resolve("blocks.dat");
        var world = UUID.randomUUID();
        var old = new BlockKey(world, 1, 0, 1);
        var replacement = new BlockKey(world, 2, 0, 1);
        try (var service = new BlockProvenanceService(2, file)) {
            service.loadAsync().toCompletableFuture().join();
            java.util.concurrent.CompletionStage<Void> shutdown;
            // The first writer cannot acknowledge the snapshot until this monitor is released.
            synchronized (service) {
                service.markPlaced(old);
                service.clear(old);
                service.markPlaced(replacement);
                shutdown = service.shutdown(Duration.ofSeconds(5));
            }
            shutdown.toCompletableFuture().join();
        }
        try (var next = new BlockProvenanceService(2, file)) {
            next.loadAsync().toCompletableFuture().join();
            assertTrue(next.reliable());
            assertFalse(next.wasPlaced(old));
            assertTrue(next.wasPlaced(replacement));
            assertEquals(1, next.size());
        }
    }
}
