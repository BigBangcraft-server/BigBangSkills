package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.common.antiexploit.BlockKey;
import com.bigbangcraft.bigbangskills.common.antiexploit.BlockProvenanceService;
import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BlockProvenanceServiceTest {
    @Test void persistsPackedSectionAcrossRestartAndCleansEmptySection() throws Exception {
        var directory = Files.createTempDirectory("bigbangskills-provenance");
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

    @Test void saturationStaysUntrustedAfterRestart(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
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

    @Test void shutdownDrainsTheFinalSnapshot(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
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
}
