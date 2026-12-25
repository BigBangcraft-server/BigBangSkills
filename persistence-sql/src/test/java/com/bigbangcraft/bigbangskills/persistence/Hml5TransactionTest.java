package com.bigbangcraft.bigbangskills.persistence;

import com.bigbangcraft.bigbangskills.api.*;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class Hml5TransactionTest {
    @ParameterizedTest
    @ValueSource(strings={"balanceAbort","balanceIgnore","ledgerIgnore"})
    void failedInsertNeverCommitsPartialState(String mode, @TempDir Path dir) throws Exception {
        var ds = new org.sqlite.SQLiteDataSource();
        ds.setUrl("jdbc:sqlite:" + dir.resolve("fixture.sqlite"));
        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        var event = UUID.randomUUID();
        var skill = SkillId.parse("bigbangskills:mining");
        var scope = ProgressionScope.server("disposable");
        try (var r = new JdbcProgressRepository(ds)) {
            r.initialize();
            try (var c = ds.getConnection(); var st = c.createStatement()) {
                var table = mode.equals("ledgerIgnore") ? "xp_ledger" : "player_progress";
                var error = mode.equals("balanceAbort") ? "ABORT, 'test failure'" : "IGNORE";
                st.execute("CREATE TRIGGER fail_test BEFORE INSERT ON " + table + " BEGIN SELECT RAISE(" + error + "); END");
                boolean accepted;
                try {
                    accepted = r.applyDelta(event, a, skill, scope, BigDecimal.TEN, XpSource.BLOCK_BREAK, "ore")
                            .toCompletableFuture().join();
                } catch (CompletionException e) {
                    assertTrue(e.getCause() instanceof java.sql.SQLException);
                    accepted = false;
                }
                try (var rows = st.executeQuery("SELECT (SELECT count(*) FROM xp_ledger), (SELECT count(*) FROM player_progress)")) {
                    assertTrue(rows.next());
                    assertEquals("false/0/0", accepted + "/" + rows.getInt(1) + "/" + rows.getInt(2));
                }
                st.execute("DROP TRIGGER fail_test");
            }
        }
        for (int i=0; i<2; i++) {
            try (var r = new JdbcProgressRepository(ds)) {
                r.initialize();
                assertEquals(i == 0, r.applyDelta(event, a, skill, scope, BigDecimal.TEN, XpSource.BLOCK_BREAK, "ore")
                        .toCompletableFuture().join());
                assertFalse(r.applyDelta(event, b, skill, scope, BigDecimal.ONE, XpSource.BLOCK_BREAK, "ore")
                        .toCompletableFuture().join());
                assertTrue(r.load(b, skill, scope).toCompletableFuture().join().isEmpty());
                var row = r.load(a, skill, scope).toCompletableFuture().join().orElseThrow();
                assertEquals(0, BigDecimal.TEN.compareTo(row.totalXp()));
                assertEquals(1, row.revision());
            }
        }
    }
}
