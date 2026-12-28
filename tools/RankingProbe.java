import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.config.*;
import com.bigbangcraft.bigbangskills.common.persistence.*;
import com.bigbangcraft.bigbangskills.common.skill.*;
import com.bigbangcraft.bigbangskills.persistence.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

public class RankingProbe {
    private static final ProgressionScope SCOPE = ProgressionScope.server("lab");
    private static final PilotAccess OPEN = new PilotAccess(false, Set.of());

    public static void main(String[] args) throws Exception {
        int rounds = Integer.getInteger("bigbangskills.rank.rounds", 4);
        if (rounds < 1) throw new IllegalArgumentException("At least one round required");
        System.out.println("profiles,skills,round,readers,elapsed_ms,sql_batches,sql_ms,compute_ms,sort_ms,write_ms,copy_ms,queue_ms");
        for (int players : new int[]{100,1000,5000}) for (int skills : new int[]{1,17}) run(players,skills,rounds);
    }

    private static void run(int players,int skills,int rounds) throws Exception {
        var registry = DefaultSkills.registry();
        var ids = registry.snapshot().keySet().stream().filter(id -> !SkillRelationships.isChild(id))
                .sorted(Comparator.comparing(SkillId::path)).limit(skills).toList();
        var file = Files.createTempFile("rank-", ".db");
        var properties = new Properties();
        properties.setProperty("database.sqlite.file", file.toString());
        var ds = Boolean.getBoolean("bigbangskills.rank.pool")
                ? DatabaseConfig.from(properties).createDataSource()
                : new DriverManagerDataSource("jdbc:sqlite:"+file);
        var main = new LinkedBlockingQueue<Runnable>();
        var clock = new Clock() {
            Instant time = Instant.EPOCH;
            public Instant instant() { return time; }
            public ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(ZoneId zone) { return Clock.fixed(time,zone); }
        };
        try (var scheduler = new ScheduledThreadPoolExecutor(1);var db = new JdbcProgressRepository(ds)) {
            var service = new PlayerProgressService(db,registry,new GameplayService(registry),
                    RuntimePersistenceConfig.defaults(),main::add,scheduler,msg -> {},clock);
            service.start(db::initializeAsync);
            main.poll(30,TimeUnit.SECONDS).run();
            try (var c = ds.getConnection();var p = c.prepareStatement("INSERT INTO player_progress VALUES (?,?,?,?,?,1,1,?)")) {
                c.setAutoCommit(false);
                for (int i=1;i<=players;i++) {
                    for (var skill : ids) {
                        p.setString(1,new UUID(0,i).toString());
                        p.setString(2,skill.toString());
                        p.setString(3,SCOPE.type().name());
                        p.setString(4,SCOPE.id());
                        p.setInt(5,(players+1-i)*1000);
                        p.setTimestamp(6,Timestamp.from(Instant.EPOCH));
                        p.addBatch();
                    }
                    if (i%100==0) p.executeBatch();
                }
                c.commit();
            }
            for (int round=0;round<rounds;round++) {
                clock.time = clock.time.plusSeconds(31);
                long batches=SkillMetrics.RANK_READ.calls();
                long sql=SkillMetrics.RANK_READ.nanos(), compute=SkillMetrics.RANK_COMPUTE.nanos(), sort=SkillMetrics.RANK_SORT.nanos();
                long copy=SkillMetrics.RANK_COPY.nanos(), queue=SkillMetrics.RANK_QUEUE.nanos();
                long start=System.nanoTime();
                var result = service.rankings(SCOPE, OPEN);
                for (int n=1;n<30;n++) if (service.rankings(SCOPE, OPEN)!=result) throw new AssertionError("Duplicate build");
                var save = db.applyDelta(UUID.randomUUID(),new UUID(1,1),ids.getFirst(),ProgressionScope.server("concurrent"),
                        BigDecimal.TEN,XpSource.ADMIN,"concurrent").toCompletableFuture().thenApply(ok -> System.nanoTime());
                var boards=result.toCompletableFuture().get(60,TimeUnit.SECONDS);
                long end=System.nanoTime();
                if (boards.overall().size()!=players) throw new AssertionError("Size");
                for (int i=1;i<=players;i++) {
                    var player = new UUID(0,i);
                    if (boards.overall().position(player)!=i) throw new AssertionError("Power order");
                    for (var id: ids) if (boards.skills().get(id).position(player)!=i) throw new AssertionError("Skill order");
                }
                long requests=SkillMetrics.RANK_READ.calls()-batches;
                if (requests!=players*skills/512+1) throw new AssertionError("Batch count "+requests);
                System.out.printf(Locale.ROOT,"%d,%d,%d,30,%.3f,%d,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f%n",players,skills,round,
                        (end-start)/1e6,requests,(SkillMetrics.RANK_READ.nanos()-sql)/1e6,(SkillMetrics.RANK_COMPUTE.nanos()-compute)/1e6,
                        (SkillMetrics.RANK_SORT.nanos()-sort)/1e6,(save.get()-start)/1e6,
                        (SkillMetrics.RANK_COPY.nanos()-copy)/1e6, (SkillMetrics.RANK_QUEUE.nanos()-queue)/1e6);
            }
            service.shutdown().toCompletableFuture().get();
        } finally { Files.delete(file); }
    }
}
