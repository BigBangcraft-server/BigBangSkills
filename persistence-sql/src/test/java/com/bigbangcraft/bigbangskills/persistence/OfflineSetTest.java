package com.bigbangcraft.bigbangskills.persistence;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.config.RuntimePersistenceConfig;
import com.bigbangcraft.bigbangskills.common.persistence.*;
import java.lang.reflect.Proxy;
import com.bigbangcraft.bigbangskills.common.skill.*;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class OfflineSetTest {
    @Test void staleOfflineSetsNeverAccumulate(@TempDir Path dir) throws Exception {
        var ds = new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve("offline.db"));
        var player = UUID.randomUUID();
        var skill = SkillId.parse("bigbangskills:mining");
        var scope = ProgressionScope.server("isolated");
        try (var scheduler = new ScheduledThreadPoolExecutor(1); var db = new JdbcProgressRepository(ds)) {
            db.initialize();
            var registry = DefaultSkills.registry();
            // Release both empty reads together. Writes and revision checks use the real JDBC repository.
            var reads = new CompletableFuture<Optional<ProgressRow>>();
            var delayed = (ProgressRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{ProgressRepository.class}, (proxy, method, args) ->
                            method.getName().equals("load") ? reads : method.invoke(db, args));
            var service = new PlayerProgressService(delayed, registry, new GameplayService(registry),
                    RuntimePersistenceConfig.defaults(), Runnable::run, scheduler, ignored -> {});
            var a = service.adminSet(player, skill, BigDecimal.TEN, scope, "set-a").toCompletableFuture();
            var b = service.adminSet(player, skill, BigDecimal.valueOf(20), scope, "set-b").toCompletableFuture();
            reads.complete(Optional.empty());
            boolean first = a.get(5, TimeUnit.SECONDS).accepted();
            boolean second = b.get(5, TimeUnit.SECONDS).accepted();
            assertTrue(first || second);
            var expected = first ? 10 : 20;
            assertEquals(expected, db.load(player, skill, scope).toCompletableFuture().join().orElseThrow().totalXp().intValueExact());
            assertNotEquals(first, second);
        }
    }
}
