package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.bigbangcraft.bigbangskills.common.config.PilotAccess;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

class PilotCreditsTest {
    @TempDir Path dir;
    private final UUID player = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final Instant time = Instant.parse("2026-12-25T03:00:00Z");

    private PokemonLedger.Action action(UUID who, PokemonSkill skill, UUID subject, int minute) {
        String root = skill == PokemonSkill.RESEARCHER ? "scan/" + who + "/" + subject
                : "battle/" + UUID.randomUUID() + "/" + who;
        return new PokemonLedger.Action(root, skill, who, subject, "cobblemon:fixture" + minute,
                "minecraft:plains", time.plusSeconds(minute * 61L));
    }

    @Test void mandatoryRosterDeniesMissingMalformedAndOversized() throws Exception {
        Path p = dir.resolve("pilot-players.txt");
        assertThrows(IOException.class, () -> PilotAccess.load(p, true));
        assertTrue(PilotAccess.load(p, false).admits(other));
        Files.writeString(p, "# no players\n");
        assertFalse(PilotAccess.load(p, true).admits(player));
        for (var bad : List.of("1-2-3-4-5", "not-a-uuid", player + "\n" + player, new UUID(0,0).toString())) {
            Files.writeString(p, bad);
            assertThrows(IllegalArgumentException.class, () -> PilotAccess.load(p, true));
        }
        var four = player + "\n" + UUID.randomUUID() + "\n" + UUID.randomUUID() + "\n" + UUID.randomUUID();
        Files.writeString(p, four);
        var roster = PilotAccess.load(p, true);
        assertTrue(roster.admits(player));
        assertFalse(roster.admits(other));
        Files.writeString(p, four + "\n" + other);
        assertThrows(IllegalArgumentException.class, () -> PilotAccess.load(p, true));
    }

    @Test void testKeysNeverAuthorizeUnknownContextsOrExperimentalEffects() throws Exception {
        Path p = dir.resolve("pokemon.properties");
        String profile = "mode=active\ntest-keys=true\ntrainer-credit=false\n";
        Files.writeString(p, profile);
        assertThrows(IllegalArgumentException.class, () -> PokemonConfig.load(p, true));
        var prod = PokemonConfig.load(p, false, true);
        assertTrue(prod.testKeys());
        assertFalse(prod.activeContext());
        assertFalse(prod.hunter());
        assertTrue(PokemonConfig.load(p, true, true).activeContext());
        for (String effect : List.of("trainer-credit","experimental-capture","pulso","reembolso","incubacao",
                "bonus-xp","eclosao-xp","acampamento","field-route","compare-ivs","clues")) {
            Files.writeString(p, profile.replace("trainer-credit=false\n", "") + effect + "=true\n");
            assertThrows(IllegalArgumentException.class, () -> PokemonConfig.load(p, true, true));
        }
    }

    @Test void exactlyOneCreditAcrossTwoConnectionsRetryAndRestart() throws Exception {
        var path = dir.resolve("keys.sqlite");
        var owners = Set.of(player,other);
        var scan = action(player, PokemonSkill.RESEARCHER, UUID.randomUUID(), 6);
        try (var one = new PokemonLedger(path, owners); var two = new PokemonLedger(path, owners)) {
            for (int m=0;m<6;m++) one.submit(action(player, PokemonSkill.TRAINER, UUID.randomUUID(), m)).join();
            var futures = new ArrayList<CompletableFuture<PokemonLedger.Result>>();
            for (int i=0; i<100; ++i) futures.add((i%2==0?one:two).submit(scan));
            assertEquals(1, futures.stream().map(CompletableFuture::join)
                    .filter(PokemonLedger.Result.APPLIED::equals).count());
            assertEquals(1, one.view(player).join().teste1());
        }
        try (var again = new PokemonLedger(path,owners)) {
            assertEquals(PokemonLedger.Result.REPLAY, again.submit(scan).join());
            var forgery = new PokemonLedger.Action(scan.root(),scan.skill(),other,scan.subject(),
                    scan.species(),scan.biome(),scan.time());
            assertEquals(PokemonLedger.Result.CONFLICT, again.submit(forgery).join());
            assertEquals(0, again.view(other).join().teste1());
            var view = again.view(player).join();
            assertEquals(1,view.teste1());
            assertEquals(0,view.teste2());
            assertEquals(18,view.xp().get(PokemonSkill.RESEARCHER));
        }
    }

    @Test void sharedMinuteAcrossSourcesAndFourthCreditDoesNotReduceXp() {
        try (var ledger = new PokemonLedger(dir.resolve("keys.sqlite"), Set.of(player,other))) {
            for (int minute=0;minute<28;minute++) {
                for (var skill : List.of(PokemonSkill.TRAINER, PokemonSkill.RESEARCHER))
                    assertEquals(PokemonLedger.Result.APPLIED,ledger.submit(action(player,skill,UUID.randomUUID(),minute)).join());
            }
            var v = ledger.view(player).join();
            assertEquals(3,v.teste1());
            assertEquals(1,v.teste2());
            assertEquals(0,v.marks());
            assertEquals(280,v.xp().get(PokemonSkill.TRAINER));
            assertEquals(504,v.xp().get(PokemonSkill.RESEARCHER));
            ledger.submit(action(other,PokemonSkill.TRAINER,UUID.randomUUID(),4)).join();
            assertEquals(1,ledger.view(other).join().marks());
            ledger.submit(action(player,PokemonSkill.TRAINER,UUID.randomUUID(),1440)).join();
            assertEquals(1,ledger.view(player).join().marks());
        }
    }

    @Test void dailyLimitAndClockRegressionDoNotFabricateMarks() {
        try (var ledger = new PokemonLedger(dir.resolve("daily.sqlite"), Set.of(player))) {
            for (int minute=0;minute<130;minute++) {
                var skill = minute < 70 ? PokemonSkill.TRAINER : PokemonSkill.RESEARCHER;
                var event = action(player, skill, UUID.randomUUID(), minute);
                if (skill == PokemonSkill.RESEARCHER) {
                    event = new PokemonLedger.Action(event.root(),skill,player,event.subject(),
                            "cobblemon:fixture" + ((minute-70)/4),"minecraft:habitat" + (minute%4),event.time());
                }
                assertEquals(PokemonLedger.Result.APPLIED,ledger.submit(event).join());
            }
            var before = ledger.view(player).join();
            assertEquals(18,before.teste1()+before.teste2());
            assertEquals(0,before.marks());
            ledger.submit(action(player,PokemonSkill.TRAINER,UUID.randomUUID(),1440)).join();
            assertEquals(1, ledger.view(player).join().marks());
            ledger.submit(action(player,PokemonSkill.TRAINER,UUID.randomUUID(),1439)).join();
            assertEquals(1, ledger.view(player).join().marks());
        }
    }

    @Test void unknownContextDoesNotWritePilotMarksEvenForRosterMember() {
        try (var ledger = new PokemonLedger(dir.resolve("blocked.sqlite"), Set.of(player), false)) {
            ledger.submit(action(player, PokemonSkill.RESEARCHER, UUID.randomUUID(), 0)).join();
            assertEquals(0, ledger.view(player).join().marks());
        }
    }

    @Test void noRetroactivityNoRewardsForCappedOrUnverifiedSources() {
        var path = dir.resolve("keys.sqlite");
        var prior = action(player, PokemonSkill.TRAINER, UUID.randomUUID(), 0);
        try (var off = new PokemonLedger(path)) { off.submit(prior).join(); }
        try (var ledger = new PokemonLedger(path, Set.of(player))) {
            assertEquals(PokemonLedger.Result.REPLAY,ledger.submit(prior).join());
            assertEquals(PokemonLedger.Result.CAPPED,ledger.submit(action(player,PokemonSkill.TRAINER,prior.subject(),1)).join());
            var fake = new PokemonLedger.Action("admin",PokemonSkill.RESEARCHER,player,UUID.randomUUID(),
                    prior.species(),prior.biome(),time);
            ledger.submit(fake).join();
            ledger.submit(action(player,PokemonSkill.HUNTER,UUID.randomUUID(),2)).join();
            ledger.submit(action(other,PokemonSkill.RESEARCHER,UUID.randomUUID(),2)).join();
            assertEquals(0,ledger.view(player).join().teste1());
            assertEquals(0,ledger.view(player).join().teste2());
            assertEquals(0,ledger.view(other).join().marks());
            assertEquals(0,ledger.view(player).join().marks());
        }
    }

    @Test void failedInsertRollsBackWholeReceiptRetryIsClean() throws Exception {
        var path = dir.resolve("keys.sqlite");
        try (var ledger = new PokemonLedger(path, Set.of(player))) {
            ledger.view(player).join();
            var event = action(player,PokemonSkill.RESEARCHER,UUID.randomUUID(),0);
            try (var db = DriverManager.getConnection("jdbc:sqlite:" + path); var s = db.createStatement()) {
                s.execute("CREATE TRIGGER reject_key BEFORE INSERT ON pokemon_test_event BEGIN SELECT RAISE(ABORT,'fail'); END");
                assertThrows(CompletionException.class, () -> ledger.submit(event).join());
                assertEquals(0,ledger.view(player).join().xp().get(PokemonSkill.RESEARCHER));
                s.execute("DROP TRIGGER reject_key");
            }
            assertEquals(PokemonLedger.Result.APPLIED,ledger.submit(event).join());
            assertEquals(1,ledger.view(player).join().marks());
        }
    }
}
