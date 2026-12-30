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
    record Details(String variant, String fact, String partner, String partnerSpecies) {
        Details(String variant, String fact, String partner) { this(variant, fact, partner, ""); }
        static final Details EMPTY = new Details("", "", "");
    }
    record Action(String root, PokemonSkill skill, UUID player, UUID subject, String species, String biome,
                  Instant time, Details details) {
        Action(String root, PokemonSkill skill, UUID player, UUID subject, String species, String biome, Instant time) {
            this(root, skill, player, subject, species, biome, time, Details.EMPTY);
        }
    }
    enum Result { APPLIED, REPLAY, CONFLICT, CAPPED }
    enum Limit { LEVEL, DAY, FREQUENCY, SPECIES, REPEAT }
    record Receipt(Result result, int xp, int beforeLevel, int level, TestKeyLedger.Credit credit, Limit limit, int duoXp, int extra) {
        static Receipt duplicate(Result result) { return new Receipt(result, 0, 0, 0, null, null, 0, 0); }
    }
    private record Award(int amount, Limit limit) {
        static Award pay(int amount) { return new Award(amount, amount == 0 ? Limit.REPEAT : null); }
        static Award cap(Limit limit) { return new Award(0, limit); }
    }
    record View(Map<PokemonSkill, Integer> xp, List<String> habitats, int teste1, int teste2, int marks) {}
    static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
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
    private volatile long lastDelayMs;
    private volatile long lastQueryMs;
    private final java.util.concurrent.atomic.LongAdder failed = new java.util.concurrent.atomic.LongAdder();

    String diagnostics() {
        return "SQLite · fila " + writer.getQueue().size() + "/256 · espera " + lastDelayMs
                + " ms · última operação " + lastQueryMs + " ms · falhas " + failed.sum();
    }

    CompletableFuture<Integer> pendingCaptures(UUID owner) {
        return execute(c -> count(c, "SELECT count(*) FROM pokemon_delivery WHERE player=?", owner.toString()));
    }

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

    record Origin(UUID entity, UUID pokemon, String species, String biome) {}

    CompletableFuture<Void> remember(Origin origin) {
        return execute(c -> {
            try (var q = c.prepareStatement("""
                    INSERT INTO pokemon_origin VALUES(?,?,?,?,?)
                    ON CONFLICT(entity) DO UPDATE SET stamp=excluded.stamp
                      WHERE pokemon=excluded.pokemon AND species=excluded.species AND biome=excluded.biome
                    """)) {
                bind(q, origin.entity().toString(), origin.pokemon().toString(), origin.species(), origin.biome());
                q.setLong(5, System.currentTimeMillis());
                if (q.executeUpdate() != 1) throw new SQLException("Conflicting encounter identity");
            }
            return null;
        });
    }

    CompletableFuture<String> restore(UUID entity, UUID pokemon, String species) {
        return execute(c -> {
            try (var q = c.prepareStatement("""
                    SELECT biome FROM pokemon_origin WHERE entity=? AND pokemon=? AND species=?
                    AND NOT EXISTS (SELECT 1 FROM pokemon_action WHERE subject=? AND skill IN ('hunter','trainer'))
                    AND NOT EXISTS (SELECT 1 FROM pokemon_delivery WHERE root='capture/'||pokemon_origin.pokemon)
                    """)) {
                bind(q, entity.toString(), pokemon.toString(), species, pokemon.toString());
                try (var row = q.executeQuery()) { return row.next() ? row.getString(1) : null; }
            }
        });
    }

    CompletableFuture<Boolean> fossil(UUID player, UUID subject, String species) {
        return execute(c -> {
            try (var q = c.prepareStatement("INSERT INTO pokemon_fossil VALUES(?,?,?) ON CONFLICT DO NOTHING")) {
                bind(q, subject.toString(), player.toString(), species);
                return q.executeUpdate() == 1;
            }
        });
    }

    CompletableFuture<Result> submit(Action action) {
        return submit(action, 0);
    }

    CompletableFuture<Result> submit(Action action, int percent) {
        return submitReceipt(action, percent).thenApply(Receipt::result);
    }

    CompletableFuture<Receipt> submitReceipt(Action action, int percent) {
        return execute(c -> {
            // A durable receipt for the observation, not proof of the Cobblemon world's save.
            // Only the original actor and original instant may retry an interrupted transaction.
            if (action.skill() == PokemonSkill.HUNTER && action.root().equals("capture/" + action.subject())) {
                try (var insert = c.prepareStatement("""
                        INSERT OR IGNORE INTO pokemon_delivery(root,player,species,biome,stamp,percent)
                        SELECT ?,?,?,?,?,? WHERE NOT EXISTS (SELECT 1 FROM pokemon_action WHERE root=?)
                        """)) {
                    bind(insert, action.root(), action.player().toString(), action.species(), action.biome());
                    insert.setLong(5, action.time().toEpochMilli());
                    insert.setInt(6, percent);
                    insert.setString(7, action.root());
                    if (insert.executeUpdate() == 0 && count(c, """
                            SELECT count(*) FROM pokemon_delivery WHERE root=? AND
                            (player<>? OR species<>? OR biome<>? OR stamp<>? OR percent<>?)
                            """, action.root(), action.player().toString(), action.species(), action.biome(),
                            Long.toString(action.time().toEpochMilli()), Integer.toString(percent)) != 0)
                        return Receipt.duplicate(Result.CONFLICT);
                }
            }
            return apply(c, action, percent);
        });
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

    CompletableFuture<FieldBook> book(UUID player, PokemonSkill skill, List<String> team) {
        var now = Instant.now();
        return execute(c -> FieldBook.read(c, player, skill, now, team));
    }

    CompletableFuture<String> preference(UUID player, boolean pin, String value) {
        return execute(c -> {
            String id = player.toString();
            if (count(c, "SELECT coalesce(sum(xp),0) FROM pokemon_action WHERE player=? AND skill=? AND xp>0",
                        id, pin ? "researcher" : "breeder") < PokemonSkill.MAX_XP) return "Disponível no nível 50.";
            if (pin) {
                try (var q = c.prepareStatement("DELETE FROM pokemon_preference WHERE player=? AND kind='pin' AND value=?")) {
                    bind(q, id, value);
                    if (q.executeUpdate() != 0) return "Removida da lista · " + value;
                }
                if (count(c, "SELECT count(*) FROM pokemon_preference WHERE player=? AND kind='pin'", id) >= 6)
                    return "Lista cheia. Use fixar novamente em uma espécie para removê-la.";
            }
            try (var q = c.prepareStatement("INSERT OR REPLACE INTO pokemon_preference VALUES(?,?,?)")) {
                bind(q, id, pin ? "pin" : "ivs", value);
                q.executeUpdate();
            }
            return pin ? "Pesquisa fixada · " + value : "Referência de IVs salva · " + value;
        });
    }

    CompletableFuture<PokemonJournal> journal(UUID player, PokemonSkill skill, int page, Instant now) {
        return execute(c -> PokemonJournal.read(c, player, skill, page, now));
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
        try (var tx = c.createStatement()) {
            tx.execute("BEGIN IMMEDIATE");
            try {
                var result = write(c, a, percent);
                var partner = a.details().partner();
                if (result.xp() > 0 && a.skill() == PokemonSkill.TRAINER && !partner.isEmpty()
                        && !a.details().partnerSpecies().isEmpty()) {
                    String day = a.time().atZone(ZONE).toLocalDate().toString();
                    int wins = count(c, """
                            SELECT count(DISTINCT a.species) FROM pokemon_action a JOIN pokemon_detail d USING(root)
                            WHERE a.player=? AND a.skill='trainer' AND a.day=? AND a.xp>0 AND d.partner=?
                            """, a.player().toString(), day, partner);
                    if (wins >= 2) {
                        var duo = new Action("duo/" + a.player() + "/" + partner + "/" + day, PokemonSkill.BOND,
                                a.player(), UUID.fromString(partner), a.details().partnerSpecies(), "skills:duo",
                                a.time(), new Details("", "dupla", ""));
                        var bonus = write(c, duo, 0);
                        result = new Receipt(result.result(), result.xp(), result.beforeLevel(), result.level(),
                                result.credit(), result.limit(), bonus.xp(), result.extra());
                    }
                }
                if (a.skill() == PokemonSkill.HUNTER && result.result() != Result.CONFLICT) {
                    try (var clear = c.prepareStatement("DELETE FROM pokemon_delivery WHERE root=? AND player=?")) {
                        bind(clear, a.root(), a.player().toString());
                        clear.executeUpdate();
                    }
                }
                tx.execute("COMMIT");
                if (result.extra() > 0) System.getLogger("bigbangskills.head").log(System.Logger.Level.INFO,
                        "committed skill={0} base={1} extra={2}", a.skill().id, result.xp() - result.extra(), result.extra());
                return result;
            } catch (SQLException | RuntimeException failure) {
                try { tx.execute("ROLLBACK"); }
                catch (SQLException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
        }
    }

    private Receipt write(Connection c, Action a, int percent) throws SQLException {
        var day = a.time().atZone(ZONE).toLocalDate();
        String week = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString();
        String owner = a.player().toString();
        String subject = a.subject().toString();
        String skill = a.skill().id;
        // Time of a replay is incidental. The original decision is conserved.
        try (var q = c.prepareStatement(
                "SELECT player,skill,subject,species,biome FROM pokemon_action WHERE root=?")) {
            q.setString(1, a.root());
            try (var rows = q.executeQuery()) {
                if (rows.next()) {
                    boolean same = rows.getString(1).equals(owner) && rows.getString(2).equals(skill)
                            && rows.getString(3).equals(subject) && rows.getString(4).equals(a.species())
                            && rows.getString(5).equals(a.biome());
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
        // New tracks never inherit classic bonuses or the crown.
        if (a.skill().expansion()) percent = 0;
        int extra = percent > 0 && percent <= 10 ? Math.min(room - baseXp, baseXp * percent / 100) : 0;
        int xp = baseXp + extra;
        try (var insert = c.prepareStatement("INSERT INTO pokemon_action VALUES(?,?,?,?,?,?,?,?,?,?)")) {
            bind(insert, a.root(), owner, skill, subject, a.species(), a.biome(), day.toString(), week);
            insert.setLong(9, a.time().toEpochMilli());
            insert.setInt(10, xp);
            if (insert.executeUpdate() != 1) throw new SQLException("Expected one Pokémon receipt");
        }
        try (var insert = c.prepareStatement("INSERT INTO pokemon_detail(root,variant,fact,partner,base) VALUES(?,?,?,?,?)")) {
            bind(insert, a.root(), a.details().variant(), a.details().fact(), a.details().partner());
            insert.setInt(5, award.amount());
            insert.executeUpdate();
        }
        var credit = issue && (publicTestPlayers || testPlayers.contains(a.player()))
                ? TestKeyLedger.record(c, a, baseXp, day.toString(), week) : null;
        var limit = total >= PokemonSkill.MAX_XP ? Limit.LEVEL : daily >= 720 ? Limit.DAY : award.limit();
        return new Receipt(xp > 0 ? Result.APPLIED : Result.CAPPED, xp,
                PokemonSkill.level(total), PokemonSkill.level(total + xp), credit, limit, 0, extra);
    }

    private Award base(Connection c, Action a, String day, String week) throws SQLException {
        String player = a.player().toString();
        if (a.skill() == PokemonSkill.BOND && a.root().startsWith("friend/")) {
            int mark = switch (a.details().fact()) {
                case "25" -> 25;
                case "50" -> 50;
                case "75" -> 75;
                case "100" -> 100;
                default -> 0;
            };
            if (mark == 0 || !a.root().equals("friend/" + a.subject() + "/" + mark)) return Award.cap(Limit.REPEAT);
            // Consume lower milestones even when a jump or a cap prevents payment.
            try (var q = c.prepareStatement("""
                    INSERT INTO pokemon_bond(subject,peak) VALUES(?,?)
                    ON CONFLICT(subject) DO UPDATE SET peak=excluded.peak WHERE excluded.peak>pokemon_bond.peak
                    """)) {
                q.setString(1, a.subject().toString());
                q.setInt(2, mark);
                if (q.executeUpdate() != 1) return Award.cap(Limit.REPEAT);
            }
        }
        if (recent(c, a, 60) >= 2) return Award.cap(Limit.FREQUENCY);
        return switch (a.skill()) {
            case EVOLUTIONIST -> {
                String path = a.details().fact();
                if (path.isEmpty() || !a.root().equals("evolve/" + a.subject() + "/" + path)) yield Award.cap(Limit.REPEAT);
                String match = " FROM pokemon_action a JOIN pokemon_detail d USING(root)"
                        + " WHERE a.player=? AND a.skill='evolutionist' AND d.fact=? AND a.xp>0";
                if (count(c, "SELECT count(*)" + match + " AND a.day=?", player, path, day) >= 3)
                    yield Award.cap(Limit.SPECIES);
                yield Award.pay(count(c, "SELECT count(*)" + match, player, path) == 0 ? 36 : 24);
            }
            case POKEANGLER -> {
                if (!a.root().equals("fish/" + a.subject())) yield Award.cap(Limit.REPEAT);
                int n = count(c, """
                        SELECT count(*) FROM pokemon_action
                        WHERE player=? AND skill='pokeangler' AND species=? AND day=? AND xp>0
                        """, player, a.species(), day);
                yield n >= 5 ? Award.cap(Limit.SPECIES) : Award.pay(n < 3 ? 10 : 5);
            }
            case BOND -> {
                if (a.root().startsWith("friend/")) yield Award.pay(18);
                if (!a.root().equals("duo/" + player + "/" + a.subject() + "/" + day)
                        || count(c, """
                            SELECT count(DISTINCT a.species) FROM pokemon_action a JOIN pokemon_detail d USING(root)
                            WHERE a.player=? AND a.skill='trainer' AND a.day=? AND a.xp>0 AND d.partner=?
                            """, player, day, a.subject().toString()) < 2) yield Award.cap(Limit.REPEAT);
                int completed = count(c, """
                        SELECT count(*) FROM pokemon_action
                        WHERE player=? AND skill='bond' AND root LIKE 'duo/%' AND day=? AND xp>0
                        """, player, day);
                yield completed >= 3 ? Award.cap(Limit.DAY) : Award.pay(30);
            }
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
                SELECT count(*) FROM pokemon_action LEFT JOIN pokemon_detail USING(root)
                WHERE player=? AND skill='researcher' AND day=? AND xp>0 AND coalesce(base,xp)=6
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
        long submitted = System.nanoTime();
        try {
            writer.execute(() -> {
                long started = System.nanoTime();
                lastDelayMs = TimeUnit.NANOSECONDS.toMillis(started - submitted);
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
                    failed.increment();
                    future.completeExceptionally(failure);
                } finally {
                    lastQueryMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException busy) {
            failed.increment();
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
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS pokemon_detail(
                      root TEXT PRIMARY KEY REFERENCES pokemon_action(root), variant TEXT NOT NULL,
                      fact TEXT NOT NULL, partner TEXT NOT NULL, base INTEGER NOT NULL)
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS pokemon_origin(
                      entity TEXT PRIMARY KEY, pokemon TEXT UNIQUE NOT NULL, species TEXT NOT NULL,
                      biome TEXT NOT NULL, stamp INTEGER NOT NULL)
                    """);
            statement.execute("DELETE FROM pokemon_origin WHERE stamp<" + Instant.now().minus(Duration.ofDays(30)).toEpochMilli());
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS pokemon_preference(
                      player TEXT NOT NULL, kind TEXT NOT NULL, value TEXT NOT NULL, PRIMARY KEY(player,kind,value))
                    """);
            statement.execute("CREATE UNIQUE INDEX IF NOT EXISTS pokemon_ivs ON pokemon_preference(player) WHERE kind='ivs'");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS pokemon_delivery(
                      root TEXT PRIMARY KEY, player TEXT NOT NULL, species TEXT NOT NULL,
                      biome TEXT NOT NULL, stamp INTEGER NOT NULL, percent INTEGER NOT NULL)
                    """);
            statement.execute("CREATE TABLE IF NOT EXISTS pokemon_bond(subject TEXT PRIMARY KEY, peak INTEGER NOT NULL)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS pokemon_fossil(
                      subject TEXT PRIMARY KEY, player TEXT NOT NULL, species TEXT NOT NULL, UNIQUE(player,species))
                    """);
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
