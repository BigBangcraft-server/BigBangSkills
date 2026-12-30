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

    @Test void habitatsUseTheRequestedSpeciesAndDoNotTruncateTheAtlas() {
        var owner = UUID.randomUUID();
        try (var ledger = new PokemonLedger(temp.resolve("atlas.sqlite"))) {
            for (int i = 0; i < 15; i++) {
                var subject = UUID.randomUUID();
                var scan = new PokemonLedger.Action("scan/" + owner + "/" + subject, PokemonSkill.RESEARCHER,
                        owner, subject, "pack:species" + i, "pack:habitat" + i, TIME.plusSeconds(i * 61L));
                assertEquals(18, ledger.submitReceipt(scan, 0).join().xp());
            }
            assertEquals(15, ledger.view(owner).join().habitats().size());
            assertEquals(java.util.List.of("pack:habitat0"), ledger.view(owner, "pack:species0").join().habitats());
            assertTrue(ledger.view(owner, "cobblemon:magikarp").join().habitats().isEmpty());
            assertTrue(ledger.view(UUID.randomUUID(), "pack:species0").join().habitats().isEmpty());
            assertFalse(PokemonSkill.PULSE_TARGETS.contains("cobblemon:pikachu"));
            assertTrue(PokemonSkill.PULSE_TARGETS.contains("cobblemon:bidoof"));
        }
    }

    @Test void receiptShowsOnlyCommittedRewardsAndTheCorrectLimit() {
        UUID owner = UUID.randomUUID();
        try (var ledger = new PokemonLedger(temp.resolve("receipts.sqlite"), java.util.Set.of(owner), true)) {
            for (int i = 0; i < 7; i++) {
                var subject = UUID.randomUUID();
                var action = new PokemonLedger.Action("battle/" + UUID.randomUUID() + "/" + owner,
                        PokemonSkill.TRAINER, owner, subject, "species" + i, "plains", TIME.plusSeconds(i * 61L));
                var receipt = ledger.submitReceipt(action, 10).join();
                assertEquals(11, receipt.xp());
                assertEquals(PokemonSkill.level(i * 11), receipt.beforeLevel());
                assertEquals(PokemonSkill.level((i + 1) * 11), receipt.level());
                assertEquals((i + 1) % 7, receipt.credit().marks());
                assertEquals(i == 6 ? "teste1" : null, receipt.credit().key());
                var replay = ledger.submitReceipt(action, 10).join();
                assertEquals(PokemonLedger.Result.REPLAY, replay.result());
                assertNull(replay.credit());
                assertEquals(0, replay.xp());
            }
            assertEquals(1, ledger.view(owner).join().teste1());
            for (int second : new int[] {0, 1, 2, 62, 63}) {
                UUID egg = UUID.randomUUID();
                var action = new PokemonLedger.Action("egg/" + egg, PokemonSkill.BREEDER, owner, egg,
                        "species", "cobbreeding:egg", TIME.plusSeconds(second));
                var receipt = ledger.submitReceipt(action, 0).join();
                assertNull(receipt.credit());
                assertEquals(second == 2 ? PokemonLedger.Limit.FREQUENCY : second == 63
                        ? PokemonLedger.Limit.SPECIES : null, receipt.limit());
                assertEquals(receipt.limit() == null ? 10 : 0, receipt.xp());
            }
            assertEquals(30, ledger.view(owner).join().xp().get(PokemonSkill.BREEDER));
            var open = new com.bigbangcraft.bigbangskills.common.config.PilotAccess(false, java.util.Set.of());
            var board = ledger.ranking(PokemonSkill.BREEDER, open).join();
            assertEquals(1, board.size());
            var row = board.page(1).getFirst();
            assertEquals(owner, row.player());
            assertEquals(30, row.xp().intValueExact());
            assertEquals(PokemonSkill.level(30), row.level());
            assertEquals(0, ledger.ranking(PokemonSkill.BREEDER,
                    com.bigbangcraft.bigbangskills.common.config.PilotAccess.CLOSED).join().size());
        }
    }

    @Test void headRateUsesOneReceiptAndRespectsDailyRoom() {
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        try (var ledger = new PokemonLedger(temp.resolve("head.sqlite"))) {
            for (int i = 0; i < 57; i++) {
                UUID animal = UUID.randomUUID();
                var action = new PokemonLedger.Action("capture/" + animal, PokemonSkill.HUNTER, owner,
                        animal, "cobblemon:fixture" + i, "minecraft:plains", TIME.plusSeconds(i * 61L));
                assertEquals(i < 56 ? PokemonLedger.Result.APPLIED : PokemonLedger.Result.CAPPED,
                        ledger.submit(action, 10).join());
                assertEquals(PokemonLedger.Result.REPLAY, ledger.submit(action, 0).join());
                assertEquals(Math.min(720, 13 * (i + 1)), ledger.view(owner).join().xp().get(PokemonSkill.HUNTER));
            }
            var scan = scan(other, UUID.randomUUID(), "swamp", TIME);
            assertEquals(PokemonLedger.Result.APPLIED, ledger.submit(scan, 99).join());
            assertEquals(18, ledger.view(other).join().xp().get(PokemonSkill.RESEARCHER));
            assertEquals(0, ledger.view(other).join().xp().get(PokemonSkill.HUNTER));
        }
    }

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

    @Test void routeRequiresFieldReceiptAndPersistsCooldown() {
        var file = temp.resolve("effects.sqlite");
        UUID player = UUID.randomUUID();
        var delay = java.time.Duration.ofMinutes(5);
        try (var ledger = new PokemonLedger(file)) {
            assertEquals(PokemonLedger.Use.INELIGIBLE,
                    ledger.reserveEffect(PokemonLedger.Effect.ROUTE, player, "first", TIME, delay).join());
            ledger.submit(scan(player, UUID.randomUUID(), "plains", TIME)).join();
            assertEquals(PokemonLedger.Use.RESERVED,
                    ledger.reserveEffect(PokemonLedger.Effect.ROUTE, player, "first", TIME, delay).join());
        }
        try (var ledger = new PokemonLedger(file)) {
            assertEquals(PokemonLedger.Use.REPLAY,
                    ledger.reserveEffect(PokemonLedger.Effect.ROUTE, player, "first", TIME.plusSeconds(400), delay).join());
            assertEquals(PokemonLedger.Use.COOLDOWN,
                    ledger.reserveEffect(PokemonLedger.Effect.ROUTE, player, "second", TIME.plusSeconds(299), delay).join());
            for (int i = 1; i <= 10; i++) {
                assertEquals(i == 10 ? PokemonLedger.Use.LIMIT : PokemonLedger.Use.RESERVED,
                        ledger.reserveEffect(PokemonLedger.Effect.ROUTE, player, "hint/" + i,
                                TIME.plusSeconds(i * 300L), delay).join());
            }
        }
    }

    @Test void campRequiresOwnVictoryAndAllowsOnlyOneReservationAcrossWriters() {
        var file = temp.resolve("camp.sqlite");
        UUID owner = UUID.randomUUID();
        var root = "battle/receipt/" + owner;
        var delay = java.time.Duration.ofMinutes(15);
        try (var first = new PokemonLedger(file); var second = new PokemonLedger(file)) {
            first.submit(new PokemonLedger.Action(root, PokemonSkill.TRAINER, owner, UUID.randomUUID(),
                    "cobblemon:bidoof", "minecraft:plains", TIME)).join();
            assertEquals(PokemonLedger.Use.INELIGIBLE,
                    second.reserveEffect(PokemonLedger.Effect.CAMP, UUID.randomUUID(), root, TIME, delay).join());
            var a = first.reserveEffect(PokemonLedger.Effect.CAMP, owner, root, TIME, delay);
            var b = second.reserveEffect(PokemonLedger.Effect.CAMP, owner, root, TIME, delay);
            assertEquals(java.util.Set.of(PokemonLedger.Use.RESERVED, PokemonLedger.Use.REPLAY),
                    java.util.Set.of(a.join(), b.join()));
        }
    }

    private static PokemonLedger.Action scan(UUID player, UUID pokemon, String biome, Instant when) {
        return new PokemonLedger.Action("scan/" + player + "/" + pokemon, PokemonSkill.RESEARCHER,
                player, pokemon, "cobblemon:wooper", "minecraft:" + biome, when);
    }
}
