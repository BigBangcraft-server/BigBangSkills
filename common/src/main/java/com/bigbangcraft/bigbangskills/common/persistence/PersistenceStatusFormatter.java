package com.bigbangcraft.bigbangskills.common.persistence;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import static com.bigbangcraft.bigbangskills.common.skill.SkillMessages.text;

public final class PersistenceStatusFormatter {
    private PersistenceStatusFormatter() {}

    public static List<String> format(PersistenceStatus status, Clock clock) {
        return format(status, clock, Locale.US);
    }

    public static List<String> format(PersistenceStatus status, Clock clock, Locale locale) {
        var last = status.lastSuccessfulFlush();
        var failure = status.lastFailedFlush();
        var none = text("skill.none", locale);
        return List.of(
                text("status.database", locale, text(status.databaseHealthy() ? "status.healthy" : "status.unavailable", locale), status.driver()),
                text("status.players", locale, status.cachedPlayers(), status.loading(), status.dirty(), status.saving(), status.failed()),
                text("status.pending", locale, status.pendingOperations()),
                text("status.loads", locale, status.loads(), status.loadFailures()),
                text("status.saves", locale, status.saves(), status.saveFailures()),
                text("status.latency", locale, status.databaseLatencyMillis()),
                text("status.last", locale, last == null ? none : text("status.age", locale, Math.max(0, Duration.between(last, clock.instant()).toSeconds()))),
                text("status.failed", locale, failure == null || failure.equals("none") ? none : failure));
    }
}
