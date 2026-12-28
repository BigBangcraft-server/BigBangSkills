package com.bigbangcraft.bigbangskills.persistence;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.config.*;
import com.bigbangcraft.bigbangskills.common.leaderboard.Rankings;
import com.bigbangcraft.bigbangskills.common.persistence.*;
import com.bigbangcraft.bigbangskills.common.skill.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class RankingsTest {
    private static final ProgressionScope SCOPE = ProgressionScope.server("ranking");
    private static final PilotAccess OPEN = new PilotAccess(false, Set.of());
    private static final SkillId MINING = SkillId.parseUserInput("mining");
    private static final SkillId SWORDS = SkillId.parseUserInput("swords");

    @Test void derivedUsesTheProfileFormulaAndPreservesPower() {
        var id = UUID.randomUUID();
        var mining = Rankings.Board.byXp(List.of(new Rankings.Score(id, 17, BigDecimal.TEN, Instant.EPOCH)));
        var repair = Rankings.Board.byXp(List.of(new Rankings.Score(id, 8, BigDecimal.ONE, Instant.EPOCH)));
        var data = new Rankings(Instant.EPOCH, mining,
                Map.of(MINING, mining, SkillId.parseUserInput("repair"), repair));
        var smelting = data.derived(SkillId.parseUserInput("smelting")).page(1).getFirst();
        assertEquals(12, smelting.level());
        assertEquals(BigDecimal.ZERO, smelting.xp());
        assertEquals(4, data.derived(SkillId.parseUserInput("salvage")).page(1).getFirst().level());
        assertEquals(17, data.overall().page(1).getFirst().level());
    }

    @Test void paginatesBeyondFirstSqlBatchWithoutDroppingAnotherSkillOfTheSamePlayer(@TempDir Path dir) throws Exception {
        var ds = new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve("pages.db"));
        try (var db = new JdbcProgressRepository(ds)) {
            db.initialize();
            try (var connection = ds.getConnection(); var p = connection.prepareStatement(
                    "INSERT INTO player_progress VALUES (?,?,?,?,?,1,1,?)")) {
                connection.setAutoCommit(false);
                for (int i = 1; i <= 513; i++) {
                    p.setString(1, new UUID(0,i).toString());
                    p.setString(2, MINING.toString());
                    p.setString(3, SCOPE.type().name());
                    p.setString(4, SCOPE.id());
                    p.setInt(5, 1);
                    p.setTimestamp(6, Timestamp.from(Instant.EPOCH));
                    p.addBatch();
                    if (i == 512) {
                        p.setString(2, SWORDS.toString());
                        p.setBigDecimal(5, new BigDecimal("0.0001"));
                        p.addBatch();
                    }
                }
                p.executeBatch();
                connection.commit();
            }
            var ranking = Rankings.load(db, SCOPE, DefaultSkills.registry(), OPEN, Instant.now(), Map.of()).toCompletableFuture().get();
            assertEquals(513, ranking.overall().size());
            assertEquals(0, ranking.overall().page(1).getFirst().level());
            assertEquals(1, ranking.overall().position(new UUID(0,512)));
            var mining = ranking.skills().get(MINING);
            assertEquals(52, mining.pages());
            assertEquals(3, mining.page(52).size());
            assertEquals(513, mining.position(new UUID(0,513)));
            assertEquals(101, mining.position(new UUID(0,101)));
            assertEquals(new UUID(0,11), mining.page(2).getFirst().player());
            assertTrue(mining.page(Integer.MAX_VALUE).isEmpty());
            assertTrue(mining.page(0).isEmpty());
            var bot = new UUID(0, 512);
            var hidden = Rankings.load(db, SCOPE, DefaultSkills.registry(), OPEN, Instant.now(),
                    Map.of(bot, Map.of(MINING, new BigDecimal("500000"))), Set.of(bot)).toCompletableFuture().get();
            assertEquals(512, hidden.overall().size());
            assertEquals(0, hidden.overall().position(bot));
            assertEquals(0, hidden.skills().get(MINING).position(bot));
            assertEquals(512, hidden.skills().get(MINING).position(new UUID(0, 513)));
            assertEquals(0, hidden.skills().get(SWORDS).size());
        }
    }

    @Test void powerUsesLevelsAndScopeExcludesDisabledAndDerivedAndRestrictsPilot(@TempDir Path dir) throws Exception {
        var config = dir.resolve("skills.properties");
        Files.writeString(config, "skill.axes.enabled=false\nskill.mining.level_cap=3\n");
        var registry = DefaultSkills.registry(SkillConfig.loadOrCreate(config));
        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        var other = UUID.randomUUID();
        try (var db = new JdbcProgressRepository(new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve("power.db")))) {
            db.initialize();
            for (var skill : List.of("axes", "salvage", "smelting", "other:unrelated"))
                db.applyDelta(UUID.randomUUID(), other, SkillId.parseUserInput(skill), SCOPE, BigDecimal.TEN, XpSource.ADMIN, "test").toCompletableFuture().join();
            db.applyDelta(UUID.randomUUID(), other, SWORDS, ProgressionScope.server("other"), BigDecimal.TEN, XpSource.ADMIN, "other").toCompletableFuture().join();
            db.applyDelta(UUID.randomUUID(), a, MINING, SCOPE, new BigDecimal("300000"), XpSource.ADMIN, "a").toCompletableFuture().join();
            db.applyDelta(UUID.randomUUID(), b, SWORDS, SCOPE, new BigDecimal("57200"), XpSource.ADMIN, "b").toCompletableFuture().join();
            var boards = Rankings.load(db, SCOPE, registry, OPEN, Instant.now(), Map.of()).toCompletableFuture().join();
            assertEquals(16, boards.skills().size());
            assertEquals(2, boards.overall().size());
            assertEquals(1, boards.overall().position(b));
            assertEquals(40, boards.overall().page(1).getFirst().level());
            assertEquals(3, boards.overall().page(1).getLast().level());
            assertEquals(0, boards.skills().get(SWORDS).position(a));
            var restricted = Rankings.load(db, SCOPE, registry, new PilotAccess(true, Set.of(a)),
                    Instant.now(), Map.of()).toCompletableFuture().join();
            assertEquals(1, restricted.overall().size());
            assertEquals(1, restricted.overall().position(a));
            assertEquals(0, restricted.skills().get(SWORDS).size());
        }
    }

    @Test void sharesCacheAndReplacesPendingBalancesEvenDuringReset(@TempDir Path dir) throws Exception {
        var registry = DefaultSkills.registry();
        var player = UUID.randomUUID();
        var main = new LinkedBlockingQueue<Runnable>();
        try (var scheduler = new ScheduledThreadPoolExecutor(1); var db = new JdbcProgressRepository(
                new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve("cache.db")))) {
            var service = new PlayerProgressService(db, registry, new GameplayService(registry),
                    RuntimePersistenceConfig.defaults(), main::add, scheduler, ignored -> {});
            service.start(db::initializeAsync);
            main.poll(10, TimeUnit.SECONDS).run();
            db.applyDelta(UUID.randomUUID(), player, SWORDS, SCOPE, BigDecimal.TEN, XpSource.ADMIN, "test").toCompletableFuture().join();
            service.load(player, SCOPE);
            main.poll(10, TimeUnit.SECONDS).run();
            var first = service.rankings(SCOPE, OPEN);
            for (int i=0;i<30;i++) assertSame(first, service.rankings(SCOPE, OPEN));
            assertEquals(1, first.toCompletableFuture().join().overall().size());
            assertTrue(service.adminSet(player, SWORDS, BigDecimal.ONE, SCOPE, "replace").toCompletableFuture().join().accepted());
            var next = service.rankings(SCOPE, OPEN).toCompletableFuture().join();
            assertEquals(BigDecimal.ONE, next.overall().page(1).getFirst().xp());
            service.adminSet(player, SWORDS, BigDecimal.ZERO, SCOPE, "reset").toCompletableFuture().join();
            assertTrue(service.rankings(SCOPE, OPEN).toCompletableFuture().join().overall().page(1).isEmpty());
            assertEquals(1, service.leaderboard(SWORDS, SCOPE, 1).toCompletableFuture().join().size());
            service.flush();
            main.poll(10, TimeUnit.SECONDS).run();
            assertTrue(service.leaderboard(SWORDS, SCOPE, 1).toCompletableFuture().join().isEmpty());
            service.shutdown().toCompletableFuture().join();
        }
    }
}
