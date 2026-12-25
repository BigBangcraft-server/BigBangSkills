package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class PokemonLedger implements AutoCloseable {
    record Action(String root, PokemonSkill skill, UUID player, UUID subject, String species, String biome, Instant time) {}
    enum Result { APPLIED, REPLAY, CONFLICT, CAPPED }
    record View(Map<PokemonSkill, Integer> xp, List<String> habitats) {}
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private final String url;
    private final ThreadPoolExecutor writer = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(256), task -> {
                var thread = new Thread(task, "bigbangskills-pokemon-sql");
                thread.setDaemon(true);
                return thread;
            });

    PokemonLedger(Path path) {
        url = "jdbc:sqlite:" + path.toAbsolutePath();
    }

    CompletableFuture<Result> submit(Action action) {
        return execute(c -> apply(c, action));
    }

    CompletableFuture<View> view(UUID player) {
        return execute(c -> {
            Map<PokemonSkill, Integer> xp = new EnumMap<>(PokemonSkill.class);
            for (var skill : PokemonSkill.values()) {
                xp.put(skill, count(c, "SELECT coalesce(sum(xp), 0) FROM pokemon_action WHERE player=? AND skill=?",
                        player.toString(), skill.id));
            }
            List<String> habitats = new ArrayList<>();
            try (var q = c.prepareStatement("""
                    SELECT DISTINCT biome FROM pokemon_action
                    WHERE player=? AND skill='researcher' AND xp>0 ORDER BY biome LIMIT 12
                    """)) {
                q.setString(1, player.toString());
                try (var results = q.executeQuery()) {
                    while (results.next()) habitats.add(results.getString(1));
                }
            }
            return new View(Map.copyOf(xp), List.copyOf(habitats));
        });
    }

    private Result apply(Connection c, Action a) throws SQLException {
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
                            return same ? Result.REPLAY : Result.CONFLICT;
                        }
                    }
                }
                int xp = base(c, a, day.toString(), week);
                int daily = count(c, """
                        SELECT coalesce(sum(xp),0) FROM pokemon_action WHERE player=? AND skill=? AND day=?
                        """, owner, skill, day.toString());
                int total = count(c, """
                        SELECT coalesce(sum(xp),0) FROM pokemon_action WHERE player=? AND skill=?
                        """, owner, skill);
                xp = Math.max(0, Math.min(xp, Math.min(720 - daily, PokemonSkill.MAX_XP - total)));
                try (var insert = c.prepareStatement("INSERT INTO pokemon_action VALUES(?,?,?,?,?,?,?,?,?,?)")) {
                    bind(insert, a.root(), owner, skill, subject, a.species(), a.biome(), day.toString(), week);
                    insert.setLong(9, a.time().toEpochMilli());
                    insert.setInt(10, xp);
                    if (insert.executeUpdate() != 1) throw new SQLException("Expected one Pokémon receipt");
                }
                tx.execute("COMMIT");
                return xp > 0 ? Result.APPLIED : Result.CAPPED;
            } catch (SQLException | RuntimeException failure) {
                try { tx.execute("ROLLBACK"); }
                catch (SQLException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
        }
    }

    private int base(Connection c, Action a, String day, String week) throws SQLException {
        String player = a.player().toString();
        return switch (a.skill()) {
            case HUNTER -> {
                int repeats = count(c, """
                        SELECT count(*) FROM pokemon_action
                        WHERE player=? AND skill='hunter' AND species=? AND day=? AND xp>0
                        """, player, a.species(), day);
                yield recent(c, a, 60) >= 2 ? 0 : repeats < 3 ? 12 : repeats < 5 ? 6 : 0;
            }
            case TRAINER -> {
                int prey = count(c, "SELECT count(*) FROM pokemon_action WHERE subject=? AND skill='trainer'",
                        a.subject().toString());
                int sameSpecies = count(c, """
                        SELECT count(*) FROM pokemon_action
                        WHERE player=? AND skill='trainer' AND species=? AND stamp>? AND xp>0
                        """, player, a.species(), Long.toString(a.time().minusSeconds(1800).toEpochMilli()));
                yield prey > 0 || sameSpecies >= 3 || recent(c, a, 60) >= 2 ? 0 : 10;
            }
            case RESEARCHER -> research(c, a, day, week);
            case BREEDER -> 0;
        };
    }

    private int research(Connection c, Action a, String day, String week) throws SQLException {
        if (recent(c, a, 60) >= 2) return 0;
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
                    statement.execute("CREATE INDEX IF NOT EXISTS pokemon_subject ON pokemon_action(subject,skill)");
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
