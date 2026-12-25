package com.bigbangcraft.bigbangskills.fabric.pokemon;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class PokemonLedgerTest {
    @TempDir Path temp;
    private static final Instant TIME = Instant.parse("2026-12-21T18:00:00Z");

    @Test void curveHitsAllFiftyThresholds() {
        for (int level = 1; level <= 50; level++) {
            int xp = PokemonSkill.threshold(level);
            assertEquals(level, PokemonSkill.level(xp));
            if (level > 1) assertEquals(level - 1, PokemonSkill.level(xp - 1));
        }
        assertEquals(6174, PokemonSkill.MAX_XP);
    }

    @Test void concurrentReplayAndConflictSurviveReopening() {
        var file = temp.resolve("progress.sqlite");
        UUID player = UUID.randomUUID();
        UUID subject = UUID.randomUUID();
        var a = scan(player, subject, "swamp", TIME);
        try (var first = new PokemonLedger(file); var second = new PokemonLedger(file)) {
            var runs = new ArrayList<CompletableFuture<PokemonLedger.Result>>();
            for (int i = 0; i < 100; i++) runs.add((i % 2 == 0 ? first : second).submit(a));
            long commits = runs.stream().map(CompletableFuture::join).filter(PokemonLedger.Result.APPLIED::equals).count();
            assertEquals(1, commits);
            assertEquals(18, first.view(player).join().xp().get(PokemonSkill.RESEARCHER));
        }
        try (var ledger = new PokemonLedger(file)) {
            assertEquals(PokemonLedger.Result.REPLAY, ledger.submit(a).join());
            var changed = new PokemonLedger.Action(a.root(), a.skill(), UUID.randomUUID(),
                    a.subject(), a.species(), a.biome(), TIME);
            assertEquals(PokemonLedger.Result.CONFLICT, ledger.submit(changed).join());
            assertEquals(0, ledger.view(changed.player()).join().xp().get(PokemonSkill.RESEARCHER));
        }
    }

    @Test void separatePlayersAndExclusiveFieldCategories() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), creature = UUID.randomUUID();
        try (var ledger = new PokemonLedger(temp.resolve("progress.sqlite"))) {
            ledger.submit(scan(a, creature, "swamp", TIME)).join();
            ledger.submit(scan(b, creature, "swamp", TIME)).join();
            ledger.submit(scan(a, UUID.randomUUID(), "river", TIME.plusSeconds(61))).join();
            assertEquals(PokemonLedger.Result.CAPPED,
                    ledger.submit(scan(a, UUID.randomUUID(), "swamp", TIME.plusSeconds(122))).join());
            ledger.submit(scan(a, UUID.randomUUID(), "swamp", TIME.plusSeconds(604800))).join();
            assertEquals(32, ledger.view(a).join().xp().get(PokemonSkill.RESEARCHER));
            assertEquals(18, ledger.view(b).join().xp().get(PokemonSkill.RESEARCHER));
        }
    }

    @Test void rejectedWriteRollsBackAndSameRootCanRetry() throws Exception {
        var file = temp.resolve("progress.sqlite");
        UUID p = UUID.randomUUID();
        try (var ledger = new PokemonLedger(file)) {
            ledger.view(p).join();
            var a = scan(p, UUID.randomUUID(), "swamp", TIME);
            try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
                s.execute("CREATE TRIGGER injected BEFORE INSERT ON pokemon_action BEGIN SELECT RAISE(IGNORE); END");
                assertThrows(java.util.concurrent.CompletionException.class, () -> ledger.submit(a).join());
                assertEquals(0, ledger.view(p).join().xp().get(PokemonSkill.RESEARCHER));
                s.execute("DROP TRIGGER injected");
            }
            assertEquals(PokemonLedger.Result.APPLIED, ledger.submit(a).join());
        }
    }

    @Test void captureIsGlobalAndVictoryConsumesPreyIdentity() {
        UUID animal = UUID.randomUUID(), a = UUID.randomUUID(), b = UUID.randomUUID();
        try (var ledger = new PokemonLedger(temp.resolve("field.sqlite"))) {
            var capture = new PokemonLedger.Action("capture/" + animal, PokemonSkill.HUNTER, a, animal,
                    "cobblemon:bidoof", "minecraft:plains", TIME);
            assertEquals(PokemonLedger.Result.APPLIED, ledger.submit(capture).join());
            assertEquals(PokemonLedger.Result.REPLAY, ledger.submit(capture).join());
            assertEquals(PokemonLedger.Result.CONFLICT, ledger.submit(new PokemonLedger.Action(capture.root(),
                    capture.skill(), b, animal, capture.species(), capture.biome(), TIME)).join());
            UUID prey = UUID.randomUUID();
            assertEquals(PokemonLedger.Result.APPLIED, ledger.submit(new PokemonLedger.Action("battle/first/" + a,
                    PokemonSkill.TRAINER, a, prey, capture.species(), capture.biome(), TIME)).join());
            assertEquals(PokemonLedger.Result.CAPPED, ledger.submit(new PokemonLedger.Action("battle/second/" + b,
                    PokemonSkill.TRAINER, b, prey, capture.species(), capture.biome(), TIME)).join());
            assertEquals(10, ledger.view(a).join().xp().get(PokemonSkill.TRAINER));
            assertEquals(12, ledger.view(a).join().xp().get(PokemonSkill.HUNTER));
            assertEquals(0, ledger.view(b).join().xp().get(PokemonSkill.TRAINER));
        }
    }

    @Test void capsAreAppliedInsideTheReceiptEvenAtTheLastLevel() {
        UUID player = UUID.randomUUID();
        try (var ledger = new PokemonLedger(temp.resolve("capped.sqlite"))) {
            for (int day = 0; day < 9; day++) {
                for (int encounter = 0; encounter < 61; encounter++) {
                    UUID animal = UUID.randomUUID();
                    var action = new PokemonLedger.Action("capture/" + animal, PokemonSkill.HUNTER, player,
                            animal, "cobblemon:fixture" + encounter, "minecraft:plains",
                            TIME.plusSeconds(day * 86400L + encounter * 61L));
                    var result = ledger.submit(action).join();
                    if (encounter == 60) assertEquals(PokemonLedger.Result.CAPPED, result);
                }
                assertEquals(Math.min((day + 1) * 720, PokemonSkill.MAX_XP),
                        ledger.view(player).join().xp().get(PokemonSkill.HUNTER));
            }
        }
    }

    private static PokemonLedger.Action scan(UUID player, UUID pokemon, String biome, Instant when) {
        return new PokemonLedger.Action("scan/" + player + "/" + pokemon, PokemonSkill.RESEARCHER,
                player, pokemon, "cobblemon:wooper", "minecraft:" + biome, when);
    }
}
