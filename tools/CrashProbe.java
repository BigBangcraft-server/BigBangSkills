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
                new RuntimePersistenceConfig(600, 2, 8, 8, List.of(Duration.ofMinutes(5))),
                main::add, Executors.newSingleThreadScheduledExecutor(), System.err::println);
        if (args[2].equals("inspect")) {
            // Model recovery of a temporarily unavailable database.
            try (var c = ds.getConnection(); var s = c.createStatement()) {
                s.execute("DROP TRIGGER IF EXISTS bbs_probe_reject");
            }
        }
        service.enableRecovery(dir.resolve("pending"), "lab");
        service.start(() -> CompletableFuture.completedFuture(null));
        main.poll(5, TimeUnit.SECONDS).run();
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
            try (var c = ds.getConnection(); var s = c.createStatement()) {
                s.execute("CREATE TRIGGER bbs_probe_reject BEFORE INSERT ON xp_ledger " + (mysql
                        ? "FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='blocked'"
                        : "BEGIN SELECT RAISE(ABORT,'blocked'); END"));
            }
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
}
