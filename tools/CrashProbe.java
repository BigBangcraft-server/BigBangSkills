import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.ability.*;
import com.bigbangcraft.bigbangskills.common.config.RuntimePersistenceConfig;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService;
import com.bigbangcraft.bigbangskills.common.skill.*;
import com.bigbangcraft.bigbangskills.persistence.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

/** Run only in its own test JVM through tools/test-runtime-crash.sh. Disposable databases and world only. */
class CrashProbe {
    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args[0]);
        var clock = Clock.fixed(Instant.EPOCH.plusSeconds(Long.parseLong(args[1])), ZoneOffset.UTC);
        var actor = UUID.nameUUIDFromBytes(dir.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var skill = SkillId.parse("bigbangskills:mining");
        var scope = ProgressionScope.server("crash-test");
        var definition = new AbilityDefinition("mining.super_breaker", skill, AbilityType.ACTIVE, 5,
                Duration.ofSeconds(240), Duration.ofSeconds(3));
        var abilities = AbilityService.persistent(clock, dir.resolve("cooldowns.dat"));
        var url = System.getenv("BBS_CRASH_PROBE_PRIVATE_MYSQL");
        boolean mysql = url != null;
        if (mysql && (!"1".equals(System.getenv("SKILLS_DISPOSABLE"))
                || !url.matches("jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/bbs_hml7")
                || java.net.NetworkInterface.networkInterfaces().anyMatch(n -> !n.getName().equals("lo"))))
            throw new IllegalStateException("Only the private loopback test namespace is allowed");
        var ds = mysql ? new DriverManagerDataSource(url).property("user", "root")
                : new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve("probe.db"));
        var repository = new JdbcProgressRepository(ds, "lab");
        repository.initialize();
        var main = new LinkedBlockingQueue<Runnable>();
        var registry = DefaultSkills.registry();
        var service = new PlayerProgressService(repository, registry, new GameplayService(registry),
                new RuntimePersistenceConfig(600, 2, 8, args[2].startsWith("volume") ? 64 : 8, List.of(Duration.ofMinutes(5))),
                main::add, Executors.newSingleThreadScheduledExecutor(), System.err::println);
        if (args[2].equals("inspect") || args[2].endsWith("-check")) {
            // Model recovery of a temporarily unavailable database.
            try (var c = ds.getConnection(); var s = c.createStatement()) {
                s.execute("DROP TRIGGER IF EXISTS bbs_probe_reject");
            }
        }
        service.enableRecovery(dir.resolve("pending"), "lab");
        service.start(() -> CompletableFuture.completedFuture(null));
        main.poll(5, TimeUnit.SECONDS).run();
        if (args[2].startsWith("volume") || args[2].startsWith("ordered")) {
            verifyQueues(dir, args[2], ds, mysql, service, main, scope, skill);
            return;
        }
        service.load(actor, scope);
        main.poll(5, TimeUnit.SECONDS).run();
        boolean activated = abilities.activate(actor, definition, 5, clock.instant());
        if (args[2].equals("inspect")) {
            var row = repository.load(actor, skill, scope).toCompletableFuture().get();
            int xp = row.map(value -> value.totalXp().intValueExact()).orElse(0);
            System.out.println("time=" + args[1] + " activated=" + activated + " XP=" + xp + " revision=" + row.map(value -> value.revision()).orElse(0L));
            service.shutdown().toCompletableFuture().get();
            if (activated != Boolean.parseBoolean(args[3]) || xp != Integer.parseInt(args[4])
                    || row.orElseThrow().revision() != 1L) System.exit(1);
            return;
        }
        if (!activated) throw new AssertionError("first activation");
        var ore = new BlockBreakAction(actor, "minecraft:iron_ore", "overworld", true, false, true, false, false, true);
        var outcome = service.blockBreak(ore);
        if (!outcome.accepted() || outcome.amount().intValueExact() != 900) throw new AssertionError(outcome);
        if (args[2].equals("reject")) {
            rejectWrites(ds, mysql);
            service.flush();
            main.poll(5, TimeUnit.SECONDS).run();
            if (service.status().saveFailures() != 1) throw new AssertionError("expected rejected flush");
        }
        if (args[2].equals("committed")) {
            service.flush();
            if (main.poll(5, TimeUnit.SECONDS) == null) throw new AssertionError("missing flush callback");
            // Deliberately discard ACK before it is processed by the main executor.
        }
        System.out.println(args[2] + " accepted=900 pending=" + service.status().pendingOperations());
        System.out.flush();
        Runtime.getRuntime().halt(72);
    }

    private static void rejectWrites(javax.sql.DataSource ds, boolean mysql) throws Exception {
        try (var c = ds.getConnection(); var s = c.createStatement()) {
            s.execute("CREATE TRIGGER bbs_probe_reject BEFORE INSERT ON xp_ledger " + (mysql
                    ? "FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='blocked'"
                    : "BEGIN SELECT RAISE(ABORT,'blocked'); END"));
        }
    }

    private static void tick(BlockingQueue<Runnable> main) throws Exception {
        var task = main.poll(10, TimeUnit.SECONDS);
        if (task == null) throw new AssertionError("missing server callback");
        task.run();
    }

    private static void verifyQueues(Path dir, String mode, javax.sql.DataSource ds, boolean mysql,
            PlayerProgressService service, BlockingQueue<Runnable> main, ProgressionScope scope, SkillId skill) throws Exception {
        boolean volume = mode.startsWith("volume");
        var actors = new ArrayList<UUID>();
        for (int i = 0; i < 4; i++) actors.add(UUID.nameUUIDFromBytes((dir + "/" + i).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        var receipts = dir.resolve("expected.txt");
        var expected = new HashSet<String>();
        int perActor = volume ? 84 : 8;
        if (mode.endsWith("-check")) {
            expected.addAll(Files.readAllLines(receipts));
            var actual = new HashSet<String>();
            for (var actor : actors) {
                service.load(actor, scope);
                tick(main);
                var row = service.progress(actor).orElseThrow().get(skill);
                if (row.revision() != perActor || row.totalXp().intValueExact() != 15 * perActor)
                    throw new AssertionError(row);
                try (var c = ds.getConnection(); var q = c.prepareStatement(
                        "SELECT event_id,delta_xp,skill_id,source,reason FROM xp_ledger WHERE player_uuid=?")) {
                    q.setString(1, actor.toString());
                    try (var r = q.executeQuery()) {
                        while (r.next()) {
                            if (r.getBigDecimal(2).intValueExact() != 15 || !skill.toString().equals(r.getString(3))
                                    || !"BLOCK_BREAK".equals(r.getString(4)) || !"minecraft:stone".equals(r.getString(5))
                                    || !actual.add(actor + "/" + r.getString(1))) throw new AssertionError("bad receipt");
                        }
                    }
                }
            }
            if (actual.size() != perActor * 4 || !actual.equals(expected)) throw new AssertionError("different receipt set");
            service.shutdown().toCompletableFuture().join();
            try (var files = Files.list(dir.resolve("pending"))) {
                if (files.findAny().isPresent()) throw new AssertionError("journal still pending");
            }
            System.out.println(mode + " exact receipts=" + actual.size() + " XP=" + 15 * actual.size());
            return;
        }
        int refused = 0;
        for (int round = 0; round < (volume ? 2 : 1); round++) {
            for (var actor : actors) {
                service.load(actor, scope);
                tick(main);
                var action = new BlockBreakAction(actor, "minecraft:stone", round == 0 ? "overworld" : "the_nether",
                        true, false, true, false, false, true);
                for (int i = 0; i < (volume ? 42 : 12); i++) {
                    if (!volume && i == 1) {
                        if (actor.equals(actors.getFirst())) rejectWrites(ds, mysql);
                        service.flush();
                        tick(main);
                        if (service.state(actor) != PlayerProgressService.State.FAILED) throw new AssertionError("flush not rejected");
                    }
                    var result = service.blockBreak(action, java.math.BigDecimal.valueOf(15), java.math.BigDecimal.ZERO);
                    if (!volume && i >= 8) {
                        if (result.accepted() || !"persistence_queue_full".equals(result.reason()) || result.requestId() != null
                                || !BlockBreakEffect.none().equals(result.blockEffect())) throw new AssertionError(result);
                        refused++;
                    } else if (!result.accepted() || result.amount().intValueExact() != 15
                            || !expected.add(actor + "/" + result.requestId())) throw new AssertionError(result);
                }
            }
            if (volume) {
                for (var actor : actors) {
                    int prior = service.status().pendingOperations();
                    var out = service.unload(actor);
                    tick(main);
                    if (!out.toCompletableFuture().isDone() || prior - service.status().pendingOperations() != 42
                            || service.status().saving() != 0) throw new AssertionError("disconnect flushed another profile");
                }
            }
        }
        if (expected.size() != perActor * 4 || refused != (volume ? 0 : 16)) throw new AssertionError("unexpected queue size");
        Files.write(receipts, expected);
        try {
            service.shutdown().toCompletableFuture().join();
            if (!volume) throw new AssertionError("SQL outage masked");
        } catch (CompletionException failed) {
            if (volume || service.status().pendingOperations() != 32) throw failed;
        }
        if (!main.isEmpty()) throw new AssertionError("unexpected game callback");
        System.out.println(mode + " accepted=" + expected.size() + " refused=" + refused);
    }
}
