package com.bigbangcraft.bigbangskills.common.persistence;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService.PendingSave;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class PendingXpLogTest {
    @TempDir Path dir;
    private final UUID actor = UUID.randomUUID();
    private final ProgressionScope scope = ProgressionScope.server("lab");
    private final List<PendingSave> attempts = new ArrayList<>();
    private boolean accepting = true;
    private final ProgressRepository repository = new ProgressRepository() {
        @Override public CompletionStage<Optional<ProgressRow>> load(UUID player, SkillId skill, ProgressionScope scope) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        @Override public CompletionStage<Boolean> applyDelta(UUID event, UUID player, SkillId skill,
                ProgressionScope key, BigDecimal delta, XpSource source, String reason) {
            attempts.add(new PendingSave(event, player, skill, key, delta, source, reason));
            return CompletableFuture.completedFuture(accepting);
        }
        @Override public void close() {}
    };
    private PendingSave delta(String skill) {
        return new PendingSave(UUID.randomUUID(), actor, SkillId.parse("bigbangskills:" + skill), scope,
                new BigDecimal("2.5000"), XpSource.INTEGRATION, "child");
    }

    @Test void replaysBothParentsInOrderAndRetainsOnRefusal() throws Exception {
        var log = new PendingXpLog(dir, "one");
        var pair = List.of(delta("mining"), delta("repair"));
        assertTrue(log.append(pair));
        log.acknowledge(List.of(pair.getFirst()));
        log.close();
        accepting = false;
        assertThrows(UncheckedIOException.class, () -> new PendingXpLog(dir, "one").recover(repository));
        assertEquals(List.of(pair.getFirst()), attempts);
        attempts.clear();
        accepting = true;
        new PendingXpLog(dir, "one").recover(repository);
        assertEquals(pair, attempts);
        try (var files = Files.list(dir)) { assertEquals(0, files.count()); }
    }

    @Test void mismatchedPartitionAndCorruptionBlockRecoveryBeforeWrites() throws Exception {
        var log = new PendingXpLog(dir, "db1");
        assertTrue(log.append(List.of(delta("mining"))));
        log.close();
        assertThrows(UncheckedIOException.class, () -> new PendingXpLog(dir, "db2").recover(repository));
        Path file;
        try (var files = Files.list(dir)) { file = files.findFirst().orElseThrow(); }
        var bytes = Files.readAllBytes(file);
        bytes[bytes.length - 1] ^= 1;
        Files.write(file, bytes);
        assertThrows(UncheckedIOException.class, () -> new PendingXpLog(dir, "db1").recover(repository));
        assertTrue(Files.exists(file));
        assertTrue(attempts.isEmpty());
    }

    @Test void acknowledgedSegmentIsNotReplayed() {
        var log = new PendingXpLog(dir, "one");
        var pair = List.of(delta("mining"), delta("repair"));
        assertTrue(log.append(pair));
        log.acknowledge(pair);
        log.close();
        new PendingXpLog(dir, "one").recover(repository);
        assertTrue(attempts.isEmpty());
    }

    @Test void rotatedSegmentsPreserveOrderAcrossStopAndReplay() {
        var log = new PendingXpLog(dir, "db1");
        var expected = new ArrayList<PendingSave>();
        for (int i = 0; i < 40; ++i) {
            var e = new PendingSave(UUID.randomUUID(), actor, SkillId.parse("bigbangskills:mining"),
                    scope, BigDecimal.ONE, XpSource.INTEGRATION, "x".repeat(16000));
            assertTrue(log.append(List.of(e)));
            expected.add(e);
        }
        log.close();
        assertFalse(log.append(List.of(delta("mining"))));
        new PendingXpLog(dir, "db1").recover(repository);
        assertEquals(expected, attempts);
    }
}
