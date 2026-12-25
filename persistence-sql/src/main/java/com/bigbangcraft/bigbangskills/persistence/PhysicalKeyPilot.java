package com.bigbangcraft.bigbangskills.persistence;

import com.bigbangcraft.bigbangskills.api.ProgressionScope;
import javax.sql.DataSource;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.function.IntSupplier;
import static com.bigbangcraft.bigbangskills.persistence.KeyPolicy.*;

/**
 * Optional worker, never run on a game tick. The trusted server journal owns causal identity
 * and retries after a crash. A UUID supplied by a player, a ledger delta or a level is not proof.
 */
public final class PhysicalKeyPilot {
    public enum Origin { VERIFIED_FREE, PAID, UNKNOWN, MIXED }
    public enum Result { DENIED, WAIT_FOR_COMMIT, REPLAY, LIMITED, COUNTED, PENDING, SIMULATED }
    public record Action(UUID root, UUID owner, UUID delta, Source source, Origin origin, Instant at,
                         int verifiedLevel, boolean direct, boolean manual, boolean natural,
                         boolean silk, boolean inInstance, boolean settled) {}
    /** Resolve from an immutable, trusted server journal, including all inputs and access rights. */
    public interface Journal { Optional<Action> find(UUID root); }
    private final DataSource db;
    private final KeyPolicy policy;
    private final Journal journal;
    private final ProgressionScope expectedScope;
    private final String expectedServer;
    private final IntSupplier roll;
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

    public PhysicalKeyPilot(DataSource db, KeyPolicy policy, Journal journal, IntSupplier roll) {
        this(db, policy, journal, roll, null, null);
    }

    /** The coordinator binds the immutable ledger partition, never the caller of accept(). */
    public PhysicalKeyPilot(DataSource db, KeyPolicy policy, Journal journal, IntSupplier roll,
                            ProgressionScope expectedScope, String expectedServer) {
        if ((expectedScope == null) != (expectedServer == null)
                || expectedServer != null && (expectedServer.isBlank() || expectedServer.equals("unknown"))) {
            throw new IllegalArgumentException("A complete ledger partition is required");
        }
        this.expectedScope = expectedScope;
        this.expectedServer = expectedServer;
        this.db = Objects.requireNonNull(db);
        this.policy = Objects.requireNonNull(policy);
        this.journal = Objects.requireNonNull(journal);
        this.roll = Objects.requireNonNull(roll);
    }

    public void initialize() throws SQLException {
        if (policy.mode == Mode.OFF) return;
        try (var c = db.getConnection(); var s = c.createStatement()) {
            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS skill_key_account (
                  owner VARCHAR(36) PRIMARY KEY, mode_id VARCHAR(16) NOT NULL, day_id BIGINT NOT NULL,
                  today INT NOT NULL, weekly INT NOT NULL, marks INT NOT NULL, earned INT NOT NULL,
                  missed INT NOT NULL, dungeon_missed INT NOT NULL, all_high INT NOT NULL,
                  last_minute BIGINT NOT NULL, revision BIGINT NOT NULL)
                """);
            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS skill_key_action (
                  root_id VARCHAR(36) PRIMARY KEY, delta_id VARCHAR(36) UNIQUE, owner VARCHAR(36) NOT NULL,
                  event_source VARCHAR(32) NOT NULL, event_minute BIGINT NOT NULL,
                  decision VARCHAR(16) NOT NULL, key_id VARCHAR(64), mode_id VARCHAR(16) NOT NULL, opening_id VARCHAR(36))
                """);
            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS skill_key_opening (
                  opening_id VARCHAR(36) PRIMARY KEY, root_id VARCHAR(36) NOT NULL, decision VARCHAR(16) NOT NULL)
                """);
        }
    }

    private boolean eligible(Action a) {
        if (a.owner == null || a.at == null || a.origin != Origin.VERIFIED_FREE || !a.manual
                || !a.direct || !a.settled || a.source == null || !policy.enabled(a.source)) return false;
        if (a.source == Source.DUNGEON_WIN) return a.inInstance && a.delta == null;
        return !a.inInstance && a.natural && !a.silk && a.delta != null && a.verifiedLevel >= 1;
    }

    private Result ledgerCheck(Connection c, Action a) throws SQLException {
        if (a.source == Source.DUNGEON_WIN) return null;
        if (expectedScope == null) return Result.DENIED;
        try (var q = c.prepareStatement("SELECT player_uuid,skill_id,source,reason,delta_xp,scope_type,scope_id,server_id FROM xp_ledger WHERE event_id=?")) {
            q.setString(1, a.delta.toString());
            try (var r = q.executeQuery()) {
                if (!r.next()) return Result.WAIT_FOR_COMMIT;
                if (!expectedScope.type().name().equals(r.getString(6)) || !expectedScope.id().equals(r.getString(7))
                        || !expectedServer.equals(r.getString(8))) return Result.DENIED;
                if (!r.getString(1).equals(a.owner.toString()) || r.getBigDecimal(5).signum() <= 0) return Result.DENIED;
                boolean ore = a.source == Source.ORE;
                if (!r.getString(2).equals(ore ? "bigbangskills:mining" : "bigbangskills:fishing")
                        || !r.getString(3).equals(ore ? "BLOCK_BREAK" : "FISHING")
                        || !r.getString(4).matches(ore ? "minecraft:(deepslate_)?(iron|coal|gold|diamond|lapis|redstone|emerald|copper)_ore"
                                                       : "minecraft:(cod|salmon|pufferfish|tropical_fish)")) return Result.DENIED;
            }
        }
        return null;
    }

    public Result accept(UUID root) throws SQLException {
        if (policy.mode == Mode.OFF) return Result.DENIED;
        Action a = journal.find(root).orElse(null);
        if (a == null || !root.equals(a.root) || !eligible(a)) return Result.DENIED;
        try (var c = db.getConnection()) {
            c.setAutoCommit(false);
            try {
                long minute = Math.floorDiv(a.at.getEpochSecond(), 60);
                LocalDate day = a.at.atZone(ZONE).toLocalDate();
                lockAccount(c, a, day);
                var pending = ledgerCheck(c, a);
                if (pending != null) { c.rollback(); return pending; }
                try (var q = c.prepareStatement("SELECT root_id,owner,delta_id,event_source FROM skill_key_action WHERE root_id=? OR delta_id=?")) {
                    q.setString(1, root.toString());
                    q.setString(2, Objects.toString(a.delta, null));
                    try (var r = q.executeQuery()) {
                        if (r.next()) {
                            boolean same = root.toString().equals(r.getString(1)) && a.owner.toString().equals(r.getString(2))
                                    && Objects.equals(Objects.toString(a.delta, null), r.getString(3)) && a.source.name().equals(r.getString(4));
                            c.rollback();
                            return same ? Result.REPLAY : Result.DENIED;
                        }
                    }
                }
                var state = load(c, a.owner, day);
                if (state == null) { c.rollback(); return Result.DENIED; }
                boolean limited = !policy.available(state, a.source, minute);
                String key = policy.advance(state, a.source, minute, a.verifiedLevel, roll);
                var result = limited ? Result.LIMITED : key == null ? Result.COUNTED : policy.mode == Mode.SIMULATE ? Result.SIMULATED : Result.PENDING;
                try (var q = c.prepareStatement("INSERT INTO skill_key_action(root_id,delta_id,owner,event_source,event_minute,decision,key_id,mode_id) VALUES(?,?,?,?,?,?,?,?)")) {
                    q.setString(1, root.toString());
                    q.setString(2, Objects.toString(a.delta, null));
                    q.setString(3, a.owner.toString());
                    q.setString(4, a.source.name());
                    q.setLong(5, minute);
                    q.setString(6, result.name());
                    q.setString(7, key);
                    q.setString(8, policy.mode.name());
                    requireOne(q);
                }
                save(c, a.owner, day, state);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    private void lockAccount(Connection c, Action a, LocalDate day) throws SQLException {
        boolean sqlite = c.getMetaData().getDatabaseProductName().equalsIgnoreCase("SQLite");
        String suffix = sqlite ? " ON CONFLICT(owner) DO UPDATE SET revision=revision+1"
                               : " ON DUPLICATE KEY UPDATE revision=revision+1";
        try (var q = c.prepareStatement("INSERT INTO skill_key_account VALUES(?,?,?,0,0,0,0,0,0,1,-1,1)" + suffix)) {
            q.setString(1, a.owner.toString());
            q.setString(2, policy.mode.name());
            q.setLong(3, day.toEpochDay());
            if (q.executeUpdate() < 1) throw new SQLException("account lock failed");
        }
    }

    private State load(Connection c, UUID owner, LocalDate day) throws SQLException {
        try (var q = c.prepareStatement("SELECT * FROM skill_key_account WHERE owner=?")) {
            q.setString(1, owner.toString());
            try (var r = q.executeQuery()) {
                if (!r.next() || !policy.mode.name().equals(r.getString("mode_id"))) return null;
                var prior = LocalDate.ofEpochDay(r.getLong("day_id"));
                if (day.isBefore(prior)) return null;
                var s = new State();
                s.dungeonMissed = r.getBoolean("dungeon_missed");
                if (!prior.isBefore(day.with(DayOfWeek.MONDAY))) s.week = r.getInt("weekly");
                if (day.equals(prior)) {
                    s.today = r.getInt("today");
                    s.marks = r.getInt("marks");
                    s.earned = r.getInt("earned");
                    s.missed = r.getBoolean("missed");
                    s.allHigh = r.getBoolean("all_high");
                    s.lastMinute = r.getLong("last_minute");
                }
                return s;
            }
        }
    }

    private static void save(Connection c, UUID owner, LocalDate day, State s) throws SQLException {
        try (var q = c.prepareStatement("""
                UPDATE skill_key_account SET day_id=?,today=?,weekly=?,marks=?,earned=?,missed=?,
                dungeon_missed=?,all_high=?,last_minute=? WHERE owner=?
                """)) {
            q.setLong(1, day.toEpochDay());
            q.setInt(2, s.today);
            q.setInt(3, s.week);
            q.setInt(4, s.marks);
            q.setInt(5, s.earned);
            q.setBoolean(6, s.missed);
            q.setBoolean(7, s.dungeonMissed);
            q.setBoolean(8, s.allHigh);
            q.setLong(9, s.lastMinute);
            q.setString(10, owner.toString());
            requireOne(q);
        }
    }

    static void requireOne(PreparedStatement q) throws SQLException {
        if (q.executeUpdate() != 1) throw new SQLException("expected one row");
    }
}
