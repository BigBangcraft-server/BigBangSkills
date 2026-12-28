package com.bigbangcraft.bigbangskills.platform;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Fault injection exclusively in the SQLite file of the wrapper's disposable GameTest server. */
final class SplitRecovery {
    private final UUID player = UUID.randomUUID();
    private final String trigger = "skills_lab_" + player.toString().replace("-", "");
    private final Map<String, UUID> receipts = new HashMap<>();

    UUID player() { return player; }

    private interface Check { void run(Connection db) throws SQLException; }

    private CompletableFuture<Void> sql(Check check) {
        return CompletableFuture.runAsync(() -> {
            try {
                Path root = Path.of("").toRealPath();
                Path db = root.resolve("bigbangskills.db");
                if (!root.getFileName().toString().startsWith("skills-lab.")
                        || !Files.isRegularFile(root.resolve("disposable-sqlite"), LinkOption.NOFOLLOW_LINKS)
                        || !Files.isRegularFile(db, LinkOption.NOFOLLOW_LINKS)) {
                    throw new AssertionError("Expected the disposable database created by tools/gametest.sh");
                }
                try (var connection = DriverManager.getConnection("jdbc:sqlite:" + db)) {
                    check.run(connection);
                }
            } catch (java.io.IOException | SQLException failure) {
                throw new CompletionException(failure);
            }
        });
    }

    CompletableFuture<Void> rejectRepair() {
        return sql(db -> {
            try (var stmt = db.createStatement()) {
                stmt.execute("CREATE TRIGGER " + trigger + " BEFORE INSERT ON xp_ledger "
                        + "WHEN NEW.player_uuid='" + player + "' AND NEW.skill_id='bigbangskills:repair' "
                        + "BEGIN SELECT RAISE(ABORT,'GameTest second parent'); END");
            }
        });
    }

    CompletableFuture<Void> confirmMiningAndRelease() {
        return sql(db -> {
            try {
                verify(db, Set.of("bigbangskills:mining"));
            } finally {
                try (var stmt = db.createStatement()) { stmt.execute("DROP TRIGGER " + trigger); }
            }
        });
    }

    CompletableFuture<Void> confirmBoth() {
        return sql(db -> verify(db, Set.of("bigbangskills:mining", "bigbangskills:repair")));
    }

    private void verify(Connection db, Set<String> expected) throws SQLException {
        var seen = new java.util.HashSet<String>();
        try (var stmt = db.prepareStatement("""
                SELECT skill_id, total_xp, revision, event_id, delta_xp, scope_type, scope_id
                FROM player_progress JOIN xp_ledger USING(player_uuid, skill_id, scope_type, scope_id)
                WHERE player_uuid=?
                """)) {
            stmt.setString(1, player.toString());
            try (var rows = stmt.executeQuery()) {
                while (rows.next()) {
                    var key = rows.getString(1);
                    var event = UUID.fromString(rows.getString(4));
                    var original = receipts.putIfAbsent(key, event);
                    var half = new BigDecimal("12.5");
                    if (!seen.add(key) || !expected.contains(key) || original != null && !original.equals(event)
                            || rows.getInt(3) != 1 || rows.getBigDecimal(2).compareTo(half) != 0
                            || rows.getBigDecimal(5).compareTo(half) != 0
                            || !"SERVER".equals(rows.getString(6)) || !"default".equals(rows.getString(7)))
                        throw new AssertionError("Unexpected balance or replay for " + key);
                }
            }
        }
        if (!expected.equals(seen)) throw new AssertionError("Unexpected parents " + seen);
        try (var stmt = db.prepareStatement("""
                SELECT (SELECT COUNT(*) FROM player_progress WHERE player_uuid=?),
                       (SELECT COUNT(*) FROM xp_ledger WHERE player_uuid=?)
                """)) {
            stmt.setString(1, player.toString());
            stmt.setString(2, player.toString());
            try (var counts = stmt.executeQuery()) {
                if (!counts.next() || counts.getInt(1) != expected.size() || counts.getInt(2) != expected.size())
                    throw new AssertionError("Unexpected unpaired progress or ledger entry");
            }
        }
    }
}
