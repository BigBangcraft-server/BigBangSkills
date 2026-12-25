package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.notification.NotificationService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NotificationServiceTest {
    @Test void aggregatesXpUntilTheWindowEnds() {
        var service = new NotificationService(Duration.ofSeconds(1));
        var player = UUID.randomUUID();
        var skill = SkillId.parse("bigbangskills:mining");
        var start = Instant.parse("2026-01-01T00:00:00Z");
        assertTrue(service.recordXp(player, skill, BigDecimal.ONE, 1, 1, start).isEmpty());
        assertTrue(service.recordXp(player, skill, BigDecimal.valueOf(2), 1, 1, start.plusMillis(500)).isEmpty());
        var feedback = service.flush(start.plusMillis(1500)).getFirst();
        assertEquals(BigDecimal.valueOf(3), feedback.amount());
        assertEquals(1, feedback.fromLevel());
        assertEquals(1, feedback.toLevel());
    }

    @Test void profileWarningsOnlyForRejectedActionsAndThrottledPerSession() {
        var service = new NotificationService(Duration.ofSeconds(1));
        var player = UUID.randomUUID();
        var now = Instant.EPOCH;
        assertTrue(service.profileWarning(player, "profile_loading_queued", now).isEmpty());
        assertEquals("profile.full", service.profileWarning(player, "persistence_queue_full", now).orElseThrow());
        assertTrue(service.profileWarning(player, "profile_unloading", now.plusSeconds(9)).isEmpty());
        assertEquals("profile.busy", service.profileWarning(player, "profile_unloading", now.plusSeconds(10)).orElseThrow());
        service.clear(player);
        assertEquals("profile.storage", service.profileWarning(player, "recovery_unavailable", now.plusSeconds(11)).orElseThrow());
    }
}
