package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.bigbangcraft.bigbangskills.common.leaderboard.Rankings;
import com.bigbangcraft.bigbangskills.common.config.PilotAccess;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Instant;
import java.time.Duration;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class PokemonLedger implements AutoCloseable {
    record Action(String root, PokemonSkill skill, UUID player, UUID subject, String species, String biome, Instant time) {}
    enum Result { APPLIED, REPLAY, CONFLICT, CAPPED }
    enum Limit { LEVEL, DAY, FREQUENCY, SPECIES, REPEAT }
    record Receipt(Result result, int xp, int beforeLevel, int level, TestKeyLedger.Credit credit, Limit limit) {
        static Receipt duplicate(Result result) { return new Receipt(result, 0, 0, 0, null, null); }
    }
    private record Award(int amount, Limit limit) {
        static Award pay(int amount) { return new Award(amount, amount == 0 ? Limit.REPEAT : null); }
        static Award cap(Limit limit) { return new Award(0, limit); }
    }
    record View(Map<PokemonSkill, Integer> xp, List<String> habitats, int teste1, int teste2, int marks) {}
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private final String url;
    private final ThreadPoolExecutor writer = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(256), task -> {
                var thread = new Thread(task, "bigbangskills-pokemon-sql");
                thread.setDaemon(true);
                return thread;
            });

    private final Set<UUID> testPlayers;
    private final boolean publicTestPlayers;
    private final boolean issue;
    private boolean schemaReady;

    PokemonLedger(Path path) {
        this(path, Set.of());
    }

    PokemonLedger(Path path, Set<UUID> testPlayers) {
        this(path, testPlayers, true);
    }

    PokemonLedger(Path path, Set<UUID> testPlayers, boolean issue) {
        this(path, testPlayers, issue, false);
    }

    PokemonLedger(Path path, Set<UUID> testPlayers, boolean issue, boolean publicTestPlayers) {
        this.issue = issue;
        this.publicTestPlayers = publicTestPlayers;
        if (testPlayers.size() > 4) throw new IllegalArgumentException("Invalid pilot roster");
        this.testPlayers = Set.copyOf(testPlayers);
        var file = path.toAbsolutePath();
        try {
            java.nio.file.Files.createFile(file);
        } catch (java.nio.file.FileAlreadyExistsException present) {
            if (!java.nio.file.Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalArgumentException("Pokémon ledger must be a regular file", present);
            }
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
        url = "jdbc:sqlite:" + file;
    }

    CompletableFuture<Result> submit(Action action) {
        return submit(action, 0);
    }

    CompletableFuture<Result> submit(Action action, int percent) {
        return submitReceipt(action, percent).thenApply(Receipt::result);
    }

    CompletableFuture<Receipt> submitReceipt(Action action, int percent) {
        return execute(c -> apply(c, action, percent));
    }

    CompletableFuture<Rankings.Board> ranking(PokemonSkill skill, PilotAccess access) {
        return execute(c -> {
            var scores = new ArrayList<Rankings.Score>();
            try (var q = c.prepareStatement("""
                    SELECT player, sum(xp), max(stamp) FROM pokemon_action
                    WHERE skill=? AND xp>0 GROUP BY player
                    """)) {
                q.setString(1, skill.id);
                try (var rows = q.executeQuery()) {
                    while (rows.next()) {
                        var id = UUID.fromString(rows.getString(1));
                        if (!access.admits(id)) continue;
                        int xp = rows.getInt(2);
                        scores.add(new Rankings.Score(id, PokemonSkill.level(xp), java.math.BigDecimal.valueOf(xp),
                                Instant.ofEpochMilli(rows.getLong(3))));
                    }
                }
            }
            return Rankings.Board.byXp(scores);
        });
    }

    CompletableFuture<View> view(UUID player) {
        return view(player, null);
    }

    CompletableFuture<View> view(UUID player, String species) {
        return execute(c -> {
            Map<PokemonSkill, Integer> xp = new EnumMap<>(PokemonSkill.class);
            for (var skill : PokemonSkill.values()) {
                xp.put(skill, count(c, "SELECT coalesce(sum(xp), 0) FROM pokemon_action WHERE player=? AND skill=? AND xp>0",
                        player.toString(), skill.id));
            }
            List<String> habitats = new ArrayList<>();
            String habitatsSql = """
                    SELECT biome FROM pokemon_action WHERE player=? AND skill='researcher' AND xp>0
                    """ + (species == null ? "" : " AND species=? ")
                    + " GROUP BY biome ORDER BY max(stamp) DESC, biome";
            try (var q = c.prepareStatement(habitatsSql)) {
                q.setString(1, player.toString());
                if (species != null) q.setString(2, species);
                try (var results = q.executeQuery()) {
                    while (results.next()) habitats.add(results.getString(1));
                }
            }
            var keys = (publicTestPlayers || testPlayers.contains(player)) ? TestKeyLedger.balance(c, player) : TestKeyLedger.EMPTY;
            return new View(Map.copyOf(xp), List.copyOf(habitats), keys.teste1(), keys.teste2(), keys.marks());
        });
    }

    enum Effect {
        ROUTE("route", 10, Duration.ofHours(1)), CAMP("camp", 6, null), PULSE("pulse", 8, Duration.ofHours(1));
        final String id;
        final int limit;
        final Duration window;
        Effect(String id, int limit, Duration window) {
            this.id = id;
            this.limit = limit;
            this.window = window;
        }
    }

    enum Use { RESERVED, REPLAY, COOLDOWN, LIMIT, INELIGIBLE }

    CompletableFuture<Use> reserveEffect(Effect effect, UUID player, String root, Instant time, Duration cooldown) {
        return execute(c -> {
            String owner = player.toString();
            String day = time.atZone(ZONE).toLocalDate().toString();
            String floor = Long.toString(time.minus(cooldown).toEpochMilli());
            try (var tx = c.createStatement()) {
                tx.execute("BEGIN IMMEDIATE");
                try {
                    Use result;
                    if (count(c, "SELECT count(*) FROM pokemon_effect WHERE effect=? AND root=?", effect.id, root) > 0) {
                        result = Use.REPLAY;
                    } else if (!eligibleEffect(c, effect, owner, root)) {
                        result = Use.INELIGIBLE;
                    } else if (count(c, "SELECT count(*) FROM pokemon_effect WHERE player=? AND effect=? AND stamp>?",
                            owner, effect.id, floor) > 0) {
                        result = Use.COOLDOWN;
                    } else if (effectCount(c, effect, owner, day, time) >= effect.limit) {
                        result = Use.LIMIT;
                    } else {
                        try (var insert = c.prepareStatement("INSERT INTO pokemon_effect VALUES(?,?,?,?,?)")) {
                            bind(insert, effect.id, root, owner, day);
                            insert.setLong(5, time.toEpochMilli());
                            if (insert.executeUpdate() != 1) throw new SQLException("Expected one effect reservation");
                        }
                        result = Use.RESERVED;
                    }
                    tx.execute("COMMIT");
                    return result;
                } catch (SQLException | RuntimeException failure) {
                    try { tx.execute("ROLLBACK"); }
                    catch (SQLException rollback) { failure.addSuppressed(rollback); }
                    throw failure;
                }
            }
        });
    }

    private static boolean eligibleEffect(Connection c, Effect effect, String player, String root) throws SQLException {
        return switch (effect) {
            case ROUTE -> count(c, "SELECT count(*) FROM pokemon_action WHERE player=? AND skill='researcher' AND xp>0",
                    player) > 0;
            case CAMP -> count(c, "SELECT count(*) FROM pokemon_action WHERE player=? AND skill='trainer' AND root=? AND xp>0",
                    player, root) == 1;
            case PULSE -> count(c, "SELECT coalesce(sum(xp), 0) FROM pokemon_action WHERE player=? AND skill='hunter' AND xp>0",
                    player) >= PokemonSkill.threshold(10);
        };
    }

    private static int effectCount(Connection c, Effect effect, String player, String day, Instant time) throws SQLException {
        if (effect.window == null) return count(c, "SELECT count(*) FROM pokemon_effect WHERE player=? AND effect=? AND day=?",
                player, effect.id, day);
        return count(c, "SELECT count(*) FROM pokemon_effect WHERE player=? AND effect=? AND stamp>?",
                player, effect.id, Long.toString(time.minus(effect.window).toEpochMilli()));
    }

    private Receipt apply(Connection c, Action a, int percent) throws SQLException {
        var day = a.time().atZone(ZONE).toLocalDate();
        String week = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString();
        String owner = a.player().toString();
        String subject = a.subject().toString();
        String skill = a.skill().id;
        try (var tx = c.createStatement()) {
            tx.execute("BEGIN IMMEDIATE");
            try {
                // Time of a replay is incidental. The original decision is conserved.
                try (var q = c.prepareStatement(
                        "SELECT player,skill,subject,species,biome FROM pokemon_action WHERE root=?")) {
                    q.setString(1, a.root());
                    try (var rows = q.executeQuery()) {
                        if (rows.next()) {
                            boolean same = rows.getString(1).equals(owner) && rows.getString(2).equals(skill)
                                    && rows.getString(3).equals(subject) && rows.getString(4).equals(a.species())
                                    && rows.getString(5).equals(a.biome());
                            tx.execute("ROLLBACK");
                            return Receipt.duplicate(same ? Result.REPLAY : Result.CONFLICT);
                        }
                    }
                }
                var award = base(c, a, day.toString(), week);
                int daily = count(c, """
                        SELECT coalesce(sum(xp),0) FROM pokemon_action WHERE player=? AND skill=? AND day=?
                        """, owner, skill, day.toString());
                int total = count(c, """
                        SELECT coalesce(sum(xp),0) FROM pokemon_action WHERE player=? AND skill=? AND xp>0
                        """, owner, skill);
                int room = Math.max(0, Math.min(720 - daily, PokemonSkill.MAX_XP - total));
                int baseXp = Math.max(0, Math.min(award.amount(), room));
                // Round down per action. Six-point research revisits stay identifiable by xp=6.
                int extra = percent > 0 && percent <= 10 ? Math.min(room - baseXp, baseXp * percent / 100) : 0;
                int xp = baseXp + extra;
                try (var insert = c.prepareStatement("INSERT INTO pokemon_action VALUES(?,?,?,?,?,?,?,?,?,?)")) {
                    bind(insert, a.root(), owner, skill, subject, a.species(), a.biome(), day.toString(), week);
                    insert.setLong(9, a.time().toEpochMilli());
                    insert.setInt(10, xp);
                    if (insert.executeUpdate() != 1) throw new SQLException("Expected one Pokémon receipt");
                }
                var credit = issue && (publicTestPlayers || testPlayers.contains(a.player()))
                        ? TestKeyLedger.record(c, a, baseXp, day.toString(), week) : null;
                var limit = total >= PokemonSkill.MAX_XP ? Limit.LEVEL : daily >= 720 ? Limit.DAY : award.limit();
                var receipt = new Receipt(xp > 0 ? Result.APPLIED : Result.CAPPED, xp,
                        PokemonSkill.level(total), PokemonSkill.level(total + xp), credit, limit);
                tx.execute("COMMIT");
                if (extra > 0) System.getLogger("bigbangskills.head").log(System.Logger.Level.INFO,
                        "committed skill={0} base={1} extra={2}", skill, baseXp, extra);
                return receipt;
            } catch (SQLException | RuntimeException failure) {
                try { tx.execute("ROLLBACK"); }
                catch (SQLException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
        }
    }

    private Award base(Connection c, Action a, String day, String week) throws SQLException {
        String player = a.player().toString();
        if (recent(c, a, 60) >= 2) return Award.cap(Limit.FREQUENCY);
        return switch (a.skill()) {
            case HUNTER -> {
                int repeats = count(c, """
                        SELECT count(*) FROM pokemon_action
                        WHERE player=? AND skill='hunter' AND species=? AND day=? AND xp>0
                        """, player, a.species(), day);
                yield repeats >= 5 ? Award.cap(Limit.SPECIES) : Award.pay(repeats < 3 ? 12 : 6);
            }
            case TRAINER -> {
                int prey = count(c, "SELECT count(*) FROM pokemon_action WHERE subject=? AND skill='trainer'",
                        a.subject().toString());
                int sameSpecies = count(c, """
                        SELECT count(*) FROM pokemon_action
                        WHERE player=? AND skill='trainer' AND species=? AND stamp>? AND xp>0
                        """, player, a.species(), Long.toString(a.time().minusSeconds(1800).toEpochMilli()));
                if (prey > 0) yield Award.cap(Limit.REPEAT);
                yield sameSpecies >= 3 ? Award.cap(Limit.SPECIES) : Award.pay(10);
            }
            case RESEARCHER -> Award.pay(research(c, a, day, week));
            case BREEDER -> {
                if (!a.root().equals("egg/" + a.subject()) || !a.biome().equals("cobbreeding:egg"))
                    yield Award.cap(Limit.REPEAT);
                yield count(c, """
                        SELECT count(*) FROM pokemon_action
                        WHERE player=? AND skill='breeder' AND species=? AND day=? AND xp>0
                        """, player, a.species(), day) < 3 ? Award.pay(10) : Award.cap(Limit.SPECIES);
            }
        };
    }

    private int research(Connection c, Action a, String day, String week) throws SQLException {
        String player = a.player().toString();
        int habitats = count(c, """
                SELECT count(DISTINCT biome) FROM pokemon_action
                WHERE player=? AND skill='researcher' AND species=? AND xp>0
                """, player, a.species());
        if (habitats == 0) return 18;
        int existing = count(c, """
                SELECT count(*) FROM pokemon_action
                WHERE player=? AND skill='researcher' AND species=? AND biome=? AND xp>0
                """, player, a.species(), a.biome());
        if (existing == 0) return habitats < 4 ? 8 : 0;
        int current = count(c, """
                SELECT count(*) FROM pokemon_action
                WHERE player=? AND skill='researcher' AND species=? AND biome=? AND (week=? OR day=?) AND xp>0
                """, player, a.species(), a.biome(), week, day);
        int revisits = count(c, """
                SELECT count(*) FROM pokemon_action
                WHERE player=? AND skill='researcher' AND day=? AND xp=6
                """, player, day);
        return current == 0 && revisits < 10 ? 6 : 0;
    }

    private int recent(Connection c, Action a, int seconds) throws SQLException {
        return count(c, """
                SELECT count(*) FROM pokemon_action WHERE player=? AND skill=? AND stamp>? AND xp>0
                """, a.player().toString(), a.skill().id, Long.toString(a.time().minusSeconds(seconds).toEpochMilli()));
    }

    private static int count(Connection c, String query, String... values) throws SQLException {
        try (var q = c.prepareStatement(query)) {
            bind(q, values);
            try (var rows = q.executeQuery()) { return rows.getInt(1); }
        }
    }

    private static void bind(java.sql.PreparedStatement statement, String... values) throws SQLException {
        for (int i = 0; i < values.length; i++) statement.setString(i + 1, values[i]);
    }

    private <T> CompletableFuture<T> execute(SqlTask<T> task) {
        var future = new CompletableFuture<T>();
        try {
            writer.execute(() -> {
                try (var c = DriverManager.getConnection(url); var statement = c.createStatement()) {
                    statement.execute("PRAGMA busy_timeout=3000");
                    statement.execute("PRAGMA synchronous=FULL");
                    statement.execute("PRAGMA foreign_keys=ON");
                    if (!schemaReady) {
                        initialize(statement);
                        schemaReady = true;
                    }
                    future.complete(task.run(c));
                } catch (SQLException | RuntimeException failure) {
                    future.completeExceptionally(failure);
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException busy) {
            future.completeExceptionally(busy);
        }
        return future;
    }

    private void initialize(java.sql.Statement statement) throws SQLException {
        statement.execute("BEGIN IMMEDIATE");
        try {
            statement.execute("""
                            CREATE TABLE IF NOT EXISTS pokemon_action(
                              root TEXT PRIMARY KEY, player TEXT NOT NULL, skill TEXT NOT NULL,
                              subject TEXT NOT NULL, species TEXT NOT NULL, biome TEXT NOT NULL,
                              day TEXT NOT NULL, week TEXT NOT NULL, stamp INTEGER NOT NULL,
                              xp INTEGER NOT NULL CHECK(xp BETWEEN 0 AND 48)
                            )
                            """);
                    statement.execute("""
                            CREATE INDEX IF NOT EXISTS pokemon_profile ON pokemon_action(player,skill,day,species,biome)
                            """);
                    // Zero-XP receipts still enforce replay/ownership. Only positive XP counts toward time and totals.
                    statement.execute("CREATE INDEX IF NOT EXISTS pokemon_recent ON pokemon_action(player,skill,stamp,xp) WHERE xp>0");
                    statement.execute("CREATE INDEX IF NOT EXISTS pokemon_subject ON pokemon_action(subject,skill)");
                    statement.execute("""
                            CREATE TABLE IF NOT EXISTS pokemon_effect(
                              effect TEXT NOT NULL, root TEXT NOT NULL, player TEXT NOT NULL,
                              day TEXT NOT NULL, stamp INTEGER NOT NULL, PRIMARY KEY(effect,root)
                            )
                            """);
                    statement.execute("CREATE INDEX IF NOT EXISTS pokemon_effect_quota ON pokemon_effect(player,effect,stamp)");
            if (publicTestPlayers || !testPlayers.isEmpty()) TestKeyLedger.initialize(statement);
            statement.execute("COMMIT");
        } catch (SQLException failure) {
            try { statement.execute("ROLLBACK"); }
            catch (SQLException rollback) { failure.addSuppressed(rollback); }
            throw failure;
        }
    }

    @Override public void close() {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(5, TimeUnit.SECONDS)) {
                org.slf4j.LoggerFactory.getLogger(PokemonLedger.class).warn("Pokémon SQL queue still draining");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @FunctionalInterface
    private interface SqlTask<T> { T run(Connection connection) throws SQLException; }
}
