package com.bigbangcraft.bigbangskills.persistence;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.ability.*;
import com.bigbangcraft.bigbangskills.common.progression.*;
import com.bigbangcraft.bigbangskills.common.skill.*;
import com.bigbangcraft.bigbangskills.common.config.*;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import static org.junit.jupiter.api.Assertions.*;

class SkillsJourneyTest {
    private static final SkillRegistry REG = DefaultSkills.registry();
    private static final ProgressionScope SCOPE = ProgressionScope.server("disposable");
    private static final Locale PT = Locale.forLanguageTag("pt-BR");
    static List<SkillId> skills() {
        return REG.snapshot().keySet().stream().sorted(Comparator.comparing(SkillId::path)).toList();
    }
    static List<AbilityDefinition> active() {
        return DefaultAbilityCatalog.all().values().stream().flatMap(List::stream)
                .filter(a -> a.type() == AbilityType.ACTIVE).toList();
    }
    static PlayerProgress newProfile() {
        var player = new PlayerProgress(UUID.randomUUID());
        for (var id : skills()) if (!SkillRelationships.isChild(id))
            player.put(new SkillProgress(id, BigDecimal.ZERO, 0, 0));
        player.refreshDerived();
        return player;
    }

    @ParameterizedTest @MethodSource("skills")
    void menuAndRanks(SkillId id) {
        var player = newProfile();
        var abilities = DefaultAbilityCatalog.all().get(id);
        assertFalse(abilities.isEmpty());
        for (var locale : List.of(PT, Locale.US)) {
            var overview = SkillMessageFormatter.overview(player, REG, locale);
            var detail = SkillMessageFormatter.skill(player, REG, id.path(), locale);
            assertEquals(21, overview.size());
            assertTrue(overview.stream().anyMatch(s -> s.startsWith(detail.getFirst())));
            assertFalse(detail.getFirst().startsWith("bigbangskills."));
            assertFalse(String.join(" ", detail).contains("<ability>"));
            assertEquals(abilities.stream().anyMatch(a -> a.type() == AbilityType.ACTIVE && !a.id().equals("woodcutting.tree_feller")),
                    String.join(" ",detail).contains("/skills ability "));
            for (var a : abilities) {
                var key = "bigbangskills.ability." + a.id();
                assertNotEquals(key, SkillMessages.text(key,locale));
                assertTrue(String.join(" ",detail).contains(SkillMessages.text(key,locale)));
                for (int rank=0;rank<a.rankUnlockLevels().size();rank++)
                    assertEquals(rank+1, a.rankForLevel(a.rankUnlockLevels().get(rank)));
            }
            if (SkillRelationships.isChild(id))
                assertFalse(String.join(" ",detail).contains("11300"));
        }
    }

    @ParameterizedTest @MethodSource("skills")
    void awardAndReload(SkillId id, @TempDir Path tmp) throws Exception {
        var player = newProfile();
        var uuid = player.playerId();
        var game = new GameplayService(REG);
        if (SkillRelationships.isChild(id)) {
            var parents = SkillRelationships.parents(id);
            assertEquals(2,parents.size());
            player.put(new SkillProgress(parents.getFirst(),BigDecimal.valueOf(57200),40,1));
            player.refreshDerived();
            assertEquals(20,player.get(id).level());
            assertEquals(0,player.get(id).totalXp().signum());
            assertEquals(40,new PowerLevelCalculator().calculate(player));
            return;
        }
        var scope = SCOPE;
        var def = REG.get(id).orElseThrow();
        var threshold = def.curve().totalXpForLevel(5);
        assertEquals(4,def.curve().levelAt(threshold.subtract(new BigDecimal("0.0001")),def.maxLevel()));
        assertEquals(5,def.curve().levelAt(threshold,def.maxLevel()));
        var xp = SkillXpTables.defaults();
        var blocks = List.of("mining","woodcutting","excavation","herbalism");
        int b = blocks.indexOf(id.path());
        GameplayService.Outcome result;
        if (b>=0) {
            String block = "minecraft:"+List.of("diamond_ore","oak_log","dirt","wheat").get(b);
            for (int n=0;n<4;n++) {
                var bad = new BlockBreakAction(uuid,block,"overworld",b==0,b==1,n!=0,n==1,n==2,n!=3,false,false,b==2,b==3);
                assertFalse(game.blockBreak(player,bad,scope).accepted());
            }
            result = game.blockBreak(player,new BlockBreakAction(uuid,block,"overworld",b==0,b==1,true,false,false,true,false,false,b==2,b==3),scope);
            assertEquals(0,BigDecimal.valueOf(new int[]{2400,70,40,50}[b]).compareTo(result.amount()));
        } else {
            String k = switch (id.path()) {
                case "taming" -> "animal_taming.wolf";
                case "acrobatics" -> "fall";
                case "repair" -> "base";
                case "alchemy" -> "potion_brewing.stage_1";
                case "fishing" -> "cod";
                default -> null;
            };
            SkillAwardAction action = k!=null
                ? new SkillAwardAction(uuid,id,xp.xpForAction(id,k),XpSource.CUSTOM,k,scope,true,false,false,true)
                : new CombatSkillEngine(()->0.999).resolve(player,
                  new CombatAction(uuid,id,"minecraft:air",BigDecimal.valueOf(2),5,1,false,false,false,scope)).award();
            assertFalse(game.award(player,new SkillAwardAction(uuid,id,BigDecimal.ONE,XpSource.CUSTOM,"cancel",scope,true,true,false,true)).accepted());
            result = game.award(player,action);
        }
        assertTrue(result.accepted(),result.reason());
        assertEquals(id,result.skillId());
        assertTrue(result.amount().signum()>0);
        assertEquals(0,result.previousLevel());
        assertEquals(0,result.amount().compareTo(player.get(id).totalXp()));
        var ds = new org.sqlite.SQLiteDataSource();
        ds.setUrl("jdbc:sqlite:"+tmp.resolve("profile.db"));
        for (boolean first : List.of(true,false)) try (var db = new JdbcProgressRepository(ds)) {
            db.initialize();
            assertEquals(first, db.applyDelta(result.requestId(),uuid,id,scope,result.amount(),XpSource.CUSTOM,"fixture").toCompletableFuture().get());
            var row = db.load(uuid,id,scope).toCompletableFuture().get().orElseThrow();
            assertEquals(1,row.revision());
            assertEquals(0,row.totalXp().compareTo(result.amount()));
            assertTrue(db.load(UUID.randomUUID(),id,scope).toCompletableFuture().get().isEmpty());
        }
    }

    @ParameterizedTest @MethodSource("active")
    void effectLookupAndLogout(AbilityDefinition a) {
        var uuid = UUID.randomUUID();
        var now = Instant.EPOCH;
        var svc = new AbilityService(Clock.fixed(now,ZoneOffset.UTC));
        assertFalse(svc.activate(uuid,a,a.unlockLevel()-1,now));
        assertTrue(svc.activate(uuid,a,100,now));
        assertTrue(svc.isActive(uuid,"bigbangskills:"+a.id(),now));
        assertFalse(svc.isActive(uuid,"other:"+a.id(),now));
        assertFalse(svc.isActive(uuid,a.id(),now.plusSeconds(12)));
        svc.clear(uuid);
        assertFalse(svc.isActive(uuid,a.id(),now));
        assertFalse(svc.activate(uuid,a,100,now));
        assertTrue(svc.activate(UUID.randomUUID(),a,100,now));
    }
    @Test void exponentialWithoutLevelCap() {
        var curve = new McMmoStandardExponentialXpCurve(2000,new BigDecimal("0.1"),new BigDecimal("1.8"));
        for (int level : List.of(2,3,20,50,100)) {
            var xp = curve.totalXpForLevel(level);
            assertEquals(level,curve.levelAt(xp,Integer.MAX_VALUE));
            assertEquals(level-1,curve.levelAt(xp.subtract(BigDecimal.ONE),Integer.MAX_VALUE));
        }
    }
    @Test void idleFishingExpiresButImmediateReturnsStayLimited() {
        var f = new FishingEngine(3,3);
        var player = UUID.randomUUID();
        assertTrue(f.acceptCatch(player,0,0,0,20));
        assertTrue(f.acceptCatch(player,0,0,0,40));
        f.expireIdle(1200);
        assertFalse(f.acceptCatch(player,0,0,0,1220));
        f.expireIdle(38400);
        assertTrue(f.acceptCatch(player,0,0,0,38420));
    }
    @Test void cooldownExpiresOnItsDeadline() {
        var start = Instant.EPOCH;
        var time = new java.util.concurrent.atomic.AtomicReference<>(start);
        var clock = new Clock() {
            public ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(ZoneId zone) { return Clock.fixed(instant(),zone); }
            public Instant instant() { return time.get(); }
        };
        var service = new AbilityService(clock);
        var uuid = UUID.randomUUID();
        var a = active().getFirst();
        assertTrue(service.activate(uuid,a,100,start));
        service.clear(uuid);
        time.set(start.plus(a.cooldown()).minusMillis(1));
        service.expire(time.get());
        assertFalse(service.activate(uuid,a,100,time.get()));
        time.set(start.plus(a.cooldown()));
        assertTrue(service.activate(uuid,a,100,time.get()));
    }
    @ParameterizedTest @ValueSource(ints={50,99,100,500,1000})
    void superBreakerStillWorksAfterBlastUnlock(int level) {
        var p = newProfile();
        var id = SkillId.parse("bigbangskills:mining");
        p.put(new SkillProgress(id, REG.get(id).orElseThrow().curve().totalXpForLevel(level),level,1));
        var action = new BlockBreakAction(p.playerId(),"minecraft:diamond_ore","overworld",
                true,false,true,false,false,true,false,true);
        var hit = new GameplayService(REG, SkillXpTables.defaults(), SkillConfig.defaults(), () -> 0).blockBreak(p,action,SCOPE);
        assertTrue(hit.accepted());
        assertTrue(hit.blockEffect().abilityDurabilityCost());
        assertEquals(2,hit.blockEffect().extraDrops());
    }
}
