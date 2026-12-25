package com.bigbangcraft.bigbangskills.persistence;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.config.*;
import com.bigbangcraft.bigbangskills.common.skill.*;
import com.bigbangcraft.bigbangskills.common.progression.*;
import java.nio.file.Path;
import java.nio.file.Files;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static com.bigbangcraft.bigbangskills.persistence.KeyPolicy.*;
import static com.bigbangcraft.bigbangskills.persistence.PhysicalKeyPilot.*;
import static com.bigbangcraft.bigbangskills.persistence.PhysicalDelivery.*;
import static org.junit.jupiter.api.Assertions.*;

class PhysicalKeyPilotTest {
    private static final Instant START = Instant.parse("2026-12-24T13:00:00Z");
    private final Map<UUID,Action> journal = new HashMap<>();
    private final UUID owner = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final ProgressionScope scope = ProgressionScope.server("pilot");
    private final SkillRegistry registry = DefaultSkills.registry();
    private final GameplayService game = new GameplayService(registry);
    private final PlayerProgress player = new PlayerProgress(owner);
    private final KeyPolicy fixed = KeyPolicy.parse(DEFAULTS.replace("mode=OFF","mode=FIXED")
            .replace("fixed.marks=8","fixed.marks=1").replace("fixed.ironEvery=4","fixed.ironEvery=2"));
    private DriverManagerDataSource db;

    private PhysicalKeyPilot pilot() {
        return new PhysicalKeyPilot(db, fixed, id -> Optional.ofNullable(journal.get(id)), () -> fail("fixed never rolls"), scope, "lab");
    }

    private Action ore(int minute, GameplayService.Outcome result) {
        // A world-generation serial and dimension/position are stable across restarts of this fixture.
        UUID root = UUID.nameUUIDFromBytes(("lab-world-1/overworld/3/7/" + minute).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var a = new Action(root, owner, result.requestId(), Source.ORE, Origin.VERIFIED_FREE,
                START.plusSeconds(60L * minute), 1, true, true, true, false, false, true);
        journal.put(root, a);
        return a;
    }

    private GameplayService.Outcome mine(boolean placed) {
        return game.blockBreak(player, new BlockBreakAction(owner, "minecraft:iron_ore", "minecraft:overworld",
                true,false,true,false,placed,true),scope);
    }

    private void commit(JdbcProgressRepository repo, GameplayService.Outcome result, XpSource source) {
        assertTrue(repo.applyDelta(result.requestId(),owner,result.skillId(),scope,result.amount(),source,
                "minecraft:iron_ore").toCompletableFuture().join());
    }

    @Test void rejectOtherScopeOrServer(@TempDir Path dir) throws Exception {
        db = new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve("bound.db"));
        try (var local = new JdbcProgressRepository(db, "lab"); var remote = new JdbcProgressRepository(db, "other")) {
            local.initialize();
            pilot().initialize();
            var a = mine(false);
            var b = mine(false);
            var wrongScope = ProgressionScope.server("other");
            assertTrue(local.applyDelta(a.requestId(), owner, a.skillId(), wrongScope, a.amount(),
                    XpSource.BLOCK_BREAK, "minecraft:iron_ore").toCompletableFuture().join());
            commit(remote, b, XpSource.BLOCK_BREAK);
            var valid = mine(false);
            commit(local, valid, XpSource.BLOCK_BREAK);
            var unbound = new PhysicalKeyPilot(db, fixed, id -> Optional.ofNullable(journal.get(id)), () -> fail());
            assertEquals(Result.DENIED, unbound.accept(ore(3, valid).root()));
            assertAll(
                    () -> assertEquals(Result.DENIED, pilot().accept(ore(1, a).root())),
                    () -> assertEquals(Result.DENIED, pilot().accept(ore(2, b).root())));
        }
    }

    @Test void sqlite(@TempDir Path dir) throws Exception {
        db = new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve("pilot.db"));
        contract();
    }
    @Test void mysql() throws Exception {
        var url = System.getenv("BIGBANGSKILLS_MYSQL_JDBC_URL");
        Assumptions.assumeTrue(url != null && "1".equals(System.getenv("SKILLS_DISPOSABLE")));
        db = new DriverManagerDataSource(url).property("user",System.getenv("BIGBANGSKILLS_MYSQL_USER"))
                .property("password",System.getenv("BIGBANGSKILLS_MYSQL_PASSWORD"));
        contract();
    }

    void contract() throws Exception {
        try (var repo = new JdbcProgressRepository(db,"lab")) {
            repo.initialize();
            pilot().initialize();
            assertFalse(mine(true).accepted());
            var result = mine(false);
            var one = ore(1,result);
            assertEquals(Result.WAIT_FOR_COMMIT,pilot().accept(one.root()));
            commit(repo,result,XpSource.BLOCK_BREAK);
            try (var pool = Executors.newFixedThreadPool(2)) {
                Callable<Result> task = () -> pilot().accept(one.root());
                var results = pool.invokeAll(List.of(task, task));
                assertEquals(Set.of(Result.PENDING,Result.REPLAY), Set.of(results.get(0).get(), results.get(1).get()));
            }
            assertEquals(Result.REPLAY,pilot().accept(one.root()));
            assertEquals(Result.DENIED,pilot().accept(ore(5,result).root()));
            var next = mine(false);
            var two = ore(2,next);
            commit(repo,next,XpSource.BLOCK_BREAK);
            assertEquals(Result.PENDING,pilot().accept(two.root()));
            var admin = mine(false);
            commit(repo,admin,XpSource.ADMIN);
            assertEquals(Result.DENIED,pilot().accept(ore(3,admin).root()));
            var fake = UUID.randomUUID();
            journal.put(fake,new Action(fake,other,next.requestId(),Source.ORE,Origin.VERIFIED_FREE,
                    START,1,true,true,true,false,false,true));
            assertEquals(Result.DENIED,pilot().accept(fake));

            var provider = new Stub();
            var worker = new PhysicalDelivery(db,provider);
            assertFalse(worker.dispatch(two.root()));
            provider.result = Outcome.FULL;
            assertFalse(worker.dispatch(two.root()));
            provider.result = Outcome.DELIVERED;
            assertTrue(worker.dispatch(two.root()));
            assertFalse(worker.dispatch(two.root()));
            var keyB = new Key(two.root(),owner,IRON);
            assertEquals(List.of(keyB),provider.given);
            UUID opening = UUID.randomUUID();
            provider.receipt = new Consumption(opening,new Key(two.root(),owner,COPPER),Prize.NONE_PROVEN);
            assertFalse(worker.settle(opening));
            provider.receipt = new Consumption(opening,keyB,Prize.NONE_PROVEN);
            assertTrue(worker.settle(opening));
            assertFalse(worker.settle(opening));
            assertTrue(new PhysicalDelivery(db,provider).dispatch(two.root()));
            assertFalse(worker.settle(opening));
            assertEquals(List.of(keyB,keyB),provider.given);
            var ambiguous = UUID.randomUUID();
            provider.receipt = new Consumption(ambiguous,keyB,Prize.UNKNOWN);
            assertTrue(worker.settle(ambiguous));
            assertFalse(worker.dispatch(two.root()));
            provider.result = Outcome.UNKNOWN;
            assertFalse(worker.dispatch(one.root()));
            assertFalse(worker.dispatch(one.root()));
            assertEquals(2,provider.given.size());
        }
    }
    static class Stub implements Provider {
        Outcome result = Outcome.OFFLINE;
        Consumption receipt;
        final List<Key> given = new ArrayList<>();
        final Set<UUID> operations = new HashSet<>();
        public Optional<Consumption> consumed(UUID opening) { return Optional.ofNullable(receipt); }
        public Outcome giveOnce(UUID id, Key key) {
            if (result == Outcome.DELIVERED) {
                assertTrue(operations.add(id));
                given.add(key);
            }
            return result;
        }
    }

    @Test void interruptedDecisionAndDerivedParentReplay(@TempDir Path dir) throws Exception {
        db = new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve("rollback.db"));
        try (var repo = new JdbcProgressRepository(db,"lab"); var c = db.getConnection(); var q = c.createStatement()) {
            repo.initialize();
            pilot().initialize();
            var result = mine(false);
            var receipt = ore(1,result);
            commit(repo,result,XpSource.BLOCK_BREAK);
            q.executeUpdate("CREATE TRIGGER refuse BEFORE UPDATE OF marks ON skill_key_account BEGIN SELECT RAISE(ABORT,'stop'); END");
            assertThrows(SQLException.class, () -> pilot().accept(receipt.root()));
            assertFalse(new PhysicalDelivery(db,new Stub()).dispatch(receipt.root()));
            q.executeUpdate("DROP TRIGGER refuse");
            assertEquals(Result.PENDING,pilot().accept(receipt.root()));
            var replay = mine(false);
            commit(repo,replay,XpSource.BLOCK_BREAK);
            var changed = ore(1,replay);
            assertEquals(receipt.root(),changed.root());
            assertEquals(Result.DENIED,pilot().accept(changed.root()));
            for (String parent : List.of("mining","repair")) {
                var delta = UUID.randomUUID();
                assertTrue(repo.applyDelta(delta,owner,SkillId.parse("bigbangskills:"+parent),scope,
                        java.math.BigDecimal.valueOf(12.5),XpSource.SMELTING,"raw_iron").toCompletableFuture().join());
                journal.put(receipt.root(),new Action(receipt.root(),owner,delta,Source.DERIVED,Origin.VERIFIED_FREE,
                        START,1,true,true,true,false,false,true));
                assertEquals(Result.DENIED,pilot().accept(receipt.root()));
            }
            try (var r = q.executeQuery("SELECT COUNT(*) FROM skill_key_action")) {
                assertTrue(r.next());
                assertEquals(1,r.getInt(1));
            }
        }
    }

    @Test void manualFishHasDistinctEvidenceAndSharesMinute(@TempDir Path dir) throws Exception {
        db = new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve("fishing.db"));
        var policy = KeyPolicy.parse(DEFAULTS.replace("mode=OFF","mode=FIXED").replace("fishing.enabled=0","fishing.enabled=1"));
        var p = new PhysicalKeyPilot(db, policy, id -> Optional.ofNullable(journal.get(id)), () -> fail(), scope, "lab");
        try (var repo = new JdbcProgressRepository(db,"lab")) {
            repo.initialize();
            p.initialize();
            var result = mine(false);
            commit(repo,result,XpSource.BLOCK_BREAK);
            assertEquals(Result.COUNTED,p.accept(ore(1,result).root()));
            for (int i=1;i<=2;i++) {
                var delta = UUID.randomUUID();
                var hook = UUID.randomUUID();
                assertTrue(repo.applyDelta(delta,owner,SkillId.parse("bigbangskills:fishing"),scope,
                        java.math.BigDecimal.valueOf(100),XpSource.FISHING,"minecraft:cod").toCompletableFuture().join());
                journal.put(hook,new Action(hook,owner,delta,Source.VANILLA_FISH,Origin.VERIFIED_FREE,
                        START.plusSeconds(60L*i),1,true,true,true,false,false,true));
                assertEquals(i==1 ? Result.LIMITED : Result.COUNTED,p.accept(hook));
            }
        }
    }

    @Test void disabledAndBadOverrides(@TempDir Path dir) throws Exception {
        var file = dir.resolve("keys.properties");
        var off = KeyPolicy.loadOrCreate(file);
        assertEquals(Mode.OFF,off.mode);
        assertEquals(DEFAULTS,Files.readString(file));
        for (String bad : List.of(DEFAULTS+"daily=2",DEFAULTS+"typo=1",DEFAULTS.replace("daily=18","daily=19"),
                DEFAULTS.replace("Percent=50","Percent=101"), DEFAULTS.replace("fixed.marks=8","fixed.marks=0")))
            assertThrows(IllegalArgumentException.class, () -> KeyPolicy.parse(bad));
    }

    @Test void noPaidAfkAdminSilkOrDerived(@TempDir Path dir) throws Exception {
        db = new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve("deny.db"));
        var p = new PhysicalKeyPilot(db,KeyPolicy.parse(DEFAULTS.replace("mode=OFF","mode=FIXED")
                .replace("fishing.enabled=0","fishing.enabled=1")),id -> Optional.ofNullable(journal.get(id)), () -> fail(), scope, "lab");
        UUID root = UUID.randomUUID();
        for (Origin origin : Origin.values()) for (Source source : Source.values()) {
            if (origin == Origin.VERIFIED_FREE && (source == Source.ORE || source == Source.VANILLA_FISH)) continue;
            journal.put(root,new Action(root,owner,UUID.randomUUID(),source,origin,START,1,true,true,true,false,false,true));
            assertEquals(Result.DENIED,p.accept(root));
        }
        for (int flag=0;flag<6;flag++) {
            journal.put(root,new Action(root,owner,UUID.randomUUID(),Source.ORE,Origin.VERIFIED_FREE,START,1,
                    flag!=0,flag!=1,flag!=2,flag==3,flag==4,flag!=5));
            assertEquals(Result.DENIED,p.accept(root));
        }
    }

    @Test void simulationGuaranteesSurviveRestartAndMidnight(@TempDir Path dir) throws Exception {
        db = new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve("dungeon.db"));
        var policy = KeyPolicy.parse(DEFAULTS.replace("mode=OFF","mode=SIMULATE").replace("dungeon.enabled=0","dungeon.enabled=1"));
        var rolls = new AtomicInteger();
        for (int n=0;n<2;n++) {
            var p = new PhysicalKeyPilot(db,policy,id -> Optional.ofNullable(journal.get(id)),() -> rolls.getAndIncrement()==0 ? 50 : 24);
            p.initialize();
            var root = UUID.randomUUID();
            journal.put(root,new Action(root,owner,null,Source.DUNGEON_WIN,Origin.VERIFIED_FREE,START.plusSeconds(86400L*n),
                    0,true,true,false,false,true,true));
            assertEquals(n==0 ? Result.COUNTED : Result.SIMULATED,p.accept(root));
            assertEquals(Result.REPLAY,p.accept(root));
            assertFalse(new PhysicalDelivery(db,new Stub()).dispatch(root));
        }
        assertEquals(2,rolls.get());
    }

    @Test void globalMinuteOneRollAndCaps() {
        var policy = KeyPolicy.parse(DEFAULTS.replace("mode=OFF","mode=SIMULATE")
                .replace("fishing.enabled=0","fishing.enabled=1").replace("daily=18","daily=1"));
        var s = new State();
        var rolls = new AtomicInteger();
        for (int i=0;i<60;i++) {
            String key = policy.advance(s,Source.ORE,i,5,() -> rolls.getAndIncrement()==0 ? 50 : 29);
            assertEquals(i==9 ? IRON : null,key);
            assertNull(policy.advance(s,Source.VANILLA_FISH,i,1,() -> fail()));
        }
        assertEquals(2,rolls.get());
        assertEquals(1,s.week);
    }
}
