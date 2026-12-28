package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.ability.*;
import java.nio.file.*;
import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class CooldownRestartTest {
    @TempDir Path dir;
    private final UUID player = UUID.randomUUID();
    private final AbilityDefinition ability = new AbilityDefinition("mining.super_breaker",
            SkillId.parse("bigbangskills:mining"), AbilityType.ACTIVE, 5, Duration.ofSeconds(240), Duration.ofSeconds(3));

    private AbilityService open(long elapsed) {
        return AbilityService.persistent(Clock.fixed(Instant.EPOCH.plusSeconds(elapsed), ZoneOffset.UTC), dir.resolve("cooldowns"));
    }

    @Test void persistsDeadlineBeforeReturningButNeverRestoresTheActiveEffect() {
        var first = open(0);
        assertFalse(first.activate(player, ability, 4, Instant.EPOCH));
        assertTrue(first.activate(player, ability, 5, Instant.EPOCH));
        first.clear(player);
        var second = open(1);
        assertFalse(second.isActive(player, ability.id(), Instant.EPOCH.plusSeconds(1)));
        assertFalse(open(34).activate(player, ability, 5, Instant.EPOCH.plusSeconds(34)));
        assertTrue(open(34).activate(UUID.randomUUID(), ability, 5, Instant.EPOCH.plusSeconds(34)));
        assertFalse(open(239).activate(player, ability, 5, Instant.EPOCH.plusSeconds(239)));
        assertTrue(open(240).activate(player, ability, 5, Instant.EPOCH.plusSeconds(240)));
    }

    @Test void enteringProtectedAreaEndsOnlyTheActiveEffectAndPreservesDeadline() {
        var other = UUID.randomUUID();
        var service = open(0);
        assertTrue(service.activate(player, ability, 5, Instant.EPOCH));
        assertTrue(service.activate(other, ability, 5, Instant.EPOCH));
        service.clearWhere(player::equals);
        assertFalse(service.isActive(player, ability.id(), Instant.EPOCH));
        assertTrue(service.isActive(other, ability.id(), Instant.EPOCH));
        assertFalse(service.activate(player, ability, 5, Instant.EPOCH));
        assertFalse(open(239).activate(player, ability, 5, Instant.EPOCH.plusSeconds(239)));
    }

    @Test void usesConfiguredCooldownAndNeverShortensAnOutstandingOne() {
        assertTrue(open(0).activate(player, ability, 5, Instant.EPOCH, Duration.ofSeconds(12), Duration.ofSeconds(1)));
        assertFalse(open(11).activate(player, ability, 5, Instant.EPOCH.plusSeconds(11), Duration.ZERO, Duration.ZERO));
        assertTrue(open(12).activate(player, ability, 5, Instant.EPOCH.plusSeconds(12), Duration.ZERO, Duration.ZERO));
        assertTrue(open(12).activate(player, ability, 5, Instant.EPOCH.plusSeconds(12), Duration.ZERO, Duration.ZERO));
    }

    @Test void corruptOrUnwritableStorageNeverGrantsAnActivation() throws Exception {
        var live = open(0);
        Files.createDirectory(dir.resolve("cooldowns"));
        assertFalse(live.activate(player, ability, 5, Instant.EPOCH));
        assertFalse(live.isActive(player, ability.id(), Instant.EPOCH));
        Files.delete(dir.resolve("cooldowns"));
        Files.writeString(dir.resolve("cooldowns"), "bad snapshot");
        assertFalse(open(0).activate(player, ability, 5, Instant.EPOCH));
    }

    @Test void oneConcurrentWinnerAndTruncatedTailFailsClosed() throws Exception {
        var live = open(0);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(8)) {
            var attempts = java.util.stream.IntStream.range(0, 20).mapToObj(i ->
                    pool.submit(() -> live.activate(player, ability, 5, Instant.EPOCH))).toList();
            int wins = 0;
            for (var f : attempts) if (f.get()) wins++;
            assertEquals(1, wins);
        }
        assertTrue(live.activate(UUID.randomUUID(), ability, 5, Instant.EPOCH));
        var path = dir.resolve("cooldowns");
        byte[] bytes = Files.readAllBytes(path);
        Files.write(path, java.util.Arrays.copyOf(bytes, bytes.length - 1));
        assertFalse(open(0).available());
        assertFalse(live.activate(UUID.randomUUID(), ability, 5, Instant.EPOCH));
        assertFalse(live.available());
        bytes[bytes.length - 1] ^= 1;
        Files.write(path, bytes);
        assertFalse(open(0).available());
    }

    @Test void exportAndReimportKeepDeadlinesAndSkipExpiredEntries() throws Exception {
        var service = open(0);
        var other = UUID.randomUUID();
        assertTrue(service.activate(player, ability, 5, Instant.EPOCH));
        assertTrue(service.activate(other, ability, 5, Instant.EPOCH, Duration.ofSeconds(30), Duration.ZERO));
        var path = dir.resolve("cooldowns");
        var legacy = dir.resolve("legacy");
        var original = Files.readAllBytes(path);
        CooldownService.exportLegacy(path, legacy, Instant.EPOCH.plusSeconds(31));
        assertArrayEquals(original, Files.readAllBytes(path));
        assertThrows(FileAlreadyExistsException.class, () -> CooldownService.exportLegacy(path, legacy, Instant.EPOCH));
        assertEquals(0x42424331, java.nio.ByteBuffer.wrap(Files.readAllBytes(legacy)).getInt());
        var reloaded = AbilityService.persistent(Clock.fixed(Instant.EPOCH.plusSeconds(31), ZoneOffset.UTC), legacy);
        assertEquals(209, reloaded.secondsLeft(player, ability.id()));
        assertEquals(0, reloaded.secondsLeft(other, ability.id()));
        assertEquals(0x42424332, java.nio.ByteBuffer.wrap(Files.readAllBytes(legacy)).getInt());
    }
}
