package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static com.bigbangcraft.bigbangskills.fabric.pokemon.PokemonSkill.*;
import static org.junit.jupiter.api.Assertions.*;

class ExpansionTest {
    @TempDir Path dir;
    private final UUID player = UUID.randomUUID();
    private final Instant start = Instant.parse("2026-12-21T18:00:00Z");

    private PokemonLedger.Action action(PokemonSkill skill, UUID subject, String fact, String partner, int minute) {
        String root = switch (skill) {
            case BOND -> "friend/" + subject + "/" + fact;
            case POKEANGLER -> "fish/" + subject;
            case EVOLUTIONIST -> "evolve/" + subject + "/" + fact;
            case TRAINER -> "battle/" + UUID.randomUUID() + "/" + player;
            default -> throw new IllegalStateException();
        };
        return new PokemonLedger.Action(root, skill, player, subject, skill == TRAINER ? fact : "pack:species",
                "minecraft:plains", start.plusSeconds(60L * minute), new PokemonLedger.Details("regional", fact, partner, partner.isEmpty() ? "" : "p"));
    }

    @Test void friendshipCountsOnlyCrossingsAgainstTheConfiguredMaximum() {
        assertEquals(25, PokemonSkill.milestone(63, 64, 255));
        assertEquals(75, PokemonSkill.milestone(5, 150, 200));
        assertEquals(100, PokemonSkill.milestone(199, 200, 200));
        assertEquals(0, PokemonSkill.milestone(200, 150, 200));
        assertEquals(0, PokemonSkill.milestone(151, 152, 200));
        assertEquals(0, PokemonSkill.milestone(0, 1, 0));
    }

    @Test void reloadRequiresBothIdentitiesAndNeverRestoresACapturedTarget() {
        UUID entity = UUID.randomUUID(), pokemon = UUID.randomUUID();
        var db = dir.resolve("world.sqlite");
        try (var ledger = new PokemonLedger(db)) {
            ledger.remember(new PokemonLedger.Origin(entity, pokemon, "a", "home")).join();
        }
        try (var ledger = new PokemonLedger(db)) {
            assertNull(ledger.restore(UUID.randomUUID(), pokemon, "a").join());
            assertNull(ledger.restore(entity, UUID.randomUUID(), "a").join());
            assertNull(ledger.restore(entity, pokemon, "b").join());
            assertEquals("home", ledger.restore(entity, pokemon, "a").join());
            ledger.submit(new PokemonLedger.Action("capture/" + pokemon, HUNTER, player, pokemon, "a", "home", start)).join();
            assertNull(ledger.restore(entity, pokemon, "a").join());
        }
    }

    @Test void independentModesRespectContextAndMasterSwitch() throws Exception {
        var path = dir.resolve("pokemon.properties");
        Files.writeString(path, "mode=active\nevolutionist=active\nbond=off\nexperimental-capture=true\nbattle-capture=true");
        var lab = PokemonConfig.load(path, true);
        assertEquals(PokemonConfig.Mode.ACTIVE, lab.modeFor(EVOLUTIONIST));
        assertEquals(PokemonConfig.Mode.OBSERVE, lab.modeFor(POKEANGLER));
        assertFalse(lab.skillEnabled(BOND));
        assertTrue(lab.battleCapture());
        var invalid = PokemonConfig.load(path, false);
        assertEquals(PokemonConfig.Mode.OBSERVE, invalid.modeFor(EVOLUTIONIST));
        assertFalse(invalid.battleCapture());
        Files.writeString(path, "mode=observe\nevolutionist=active\nfishing-encounters=true");
        assertEquals(PokemonConfig.Mode.OBSERVE, PokemonConfig.load(path, true).modeFor(EVOLUTIONIST));
        assertFalse(PokemonConfig.load(path, true).fishing());
    }

    @Test void perPathDiscoveryAndGlobalIdentitySurviveRestart() {
        var db = dir.resolve("discovery.sqlite");
        var first = action(EVOLUTIONIST, UUID.randomUUID(), "a>b", "", 0);
        try (var ledger = new PokemonLedger(db)) {
            assertEquals(36, ledger.submitReceipt(first, 10).join().xp());
            assertEquals(PokemonLedger.Result.REPLAY, ledger.submit(first).join());
            assertEquals(24, ledger.submitReceipt(action(EVOLUTIONIST, UUID.randomUUID(), "a>b", "", 1), 10).join().xp());
        }
        try (var ledger = new PokemonLedger(db)) {
            assertEquals(24, ledger.submitReceipt(action(EVOLUTIONIST, UUID.randomUUID(), "a>b", "", 2), 0).join().xp());
            assertEquals(0, ledger.submitReceipt(action(EVOLUTIONIST, UUID.randomUUID(), "a>b", "", 3), 0).join().xp());
            assertEquals(36, ledger.submitReceipt(action(EVOLUTIONIST, UUID.randomUUID(), "b>c", "", 4), 0).join().xp());
            assertEquals(PokemonLedger.Result.REPLAY, ledger.submit(first).join());
            assertEquals(24, ledger.submitReceipt(action(EVOLUTIONIST, UUID.randomUUID(), "a>b", "", 1440), 0).join().xp());
        }
    }

    @Test void fishingIsIndependentOfCaptureAndFossilsDoNotGiveXp() {
        try (var ledger = new PokemonLedger(dir.resolve("fishing.sqlite"))) {
            int minute = 0;
            for (int expected : new int[]{10,10,10,5,5,0}) {
                var a = action(POKEANGLER, UUID.randomUUID(), "bait", "", minute++);
                var receipt = ledger.submitReceipt(a, 10).join();
                assertEquals(expected, receipt.xp());
                assertNull(receipt.credit());
                assertEquals(PokemonLedger.Result.REPLAY, ledger.submit(a).join());
            }
            var fossil = UUID.randomUUID();
            assertTrue(ledger.fossil(player, fossil, "a").join());
            assertFalse(ledger.fossil(player, UUID.randomUUID(), "a").join());
            assertFalse(ledger.fossil(UUID.randomUUID(), fossil, "a").join());
            var view = ledger.view(player).join();
            assertEquals(40, view.xp().get(POKEANGLER));
            assertEquals(0, view.xp().get(HUNTER));
            assertEquals(0, view.xp().get(RESEARCHER));
        }
    }

    @Test void aJumpConsumesLowerMilestonesAndCappedPeaksRemainConsumed() {
        var db = dir.resolve("bond.sqlite");
        UUID partner = UUID.randomUUID(), second = UUID.randomUUID();
        try (var ledger = new PokemonLedger(db)) {
            assertEquals(18, ledger.submitReceipt(action(BOND, partner, "75", "", 0), 10).join().xp());
            assertEquals(18, ledger.submitReceipt(action(BOND, partner, "100", "", 0), 0).join().xp());
            assertEquals(0, ledger.submitReceipt(action(BOND, second, "75", "", 0), 0).join().xp());
        }
        try (var ledger = new PokemonLedger(db)) {
            assertEquals(0, ledger.submitReceipt(action(BOND, partner, "25", "", 1), 0).join().xp());
            assertEquals(0, ledger.submitReceipt(action(BOND, second, "50", "", 1), 0).join().xp());
            assertEquals(36, ledger.view(player).join().xp().get(BOND));
        }
    }

    @Test void duoRequiresDistinctOpponentSpeciesAndChosenParticipant() {
        var partner = UUID.randomUUID();
        try (var ledger = new PokemonLedger(dir.resolve("duo.sqlite"))) {
            ledger.submit(action(TRAINER, UUID.randomUUID(), "a", partner.toString(), 0)).join();
            ledger.submit(action(TRAINER, UUID.randomUUID(), "a", partner.toString(), 1)).join();
            ledger.submit(action(TRAINER, UUID.randomUUID(), "b", "", 2)).join();
            assertEquals(0, ledger.view(player).join().xp().get(BOND));
            var win = action(TRAINER, UUID.randomUUID(), "b", partner.toString(), 3);
            assertEquals(30, ledger.submitReceipt(win, 0).join().duoXp());
            assertEquals(0, ledger.submitReceipt(win, 0).join().duoXp());
            assertEquals(0, ledger.submitReceipt(action(TRAINER, UUID.randomUUID(), "c", partner.toString(), 4), 0).join().duoXp());
            assertEquals(0, ledger.submitReceipt(action(TRAINER, UUID.randomUUID(), "c", partner.toString(), 1440), 0).join().duoXp());
            assertEquals(30, ledger.view(player).join().xp().get(BOND));
        }
    }

    @Test void failureWhileAwardingDuoRollsBackVictoryAndRetryPaysOnce() throws Exception {
        var db = dir.resolve("transaction.sqlite");
        var member = UUID.randomUUID().toString();
        try (var ledger = new PokemonLedger(db)) {
            ledger.submit(action(TRAINER, UUID.randomUUID(), "a", member, 0)).join();
            var second = action(TRAINER, UUID.randomUUID(), "b", member, 1);
            try (var connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + db);
                 var st = connection.createStatement()) {
                st.execute("CREATE TRIGGER stop_bond BEFORE INSERT ON pokemon_action WHEN NEW.skill='bond' BEGIN SELECT RAISE(ABORT,'stop'); END");
                assertThrows(java.util.concurrent.CompletionException.class, () -> ledger.submit(second).join());
                assertEquals(10, ledger.view(player).join().xp().get(TRAINER));
                st.execute("DROP TRIGGER stop_bond");
            }
            var result = ledger.submitReceipt(second, 10).join();
            assertEquals(11, result.xp());
            assertEquals(30, result.duoXp());
            assertEquals(0, ledger.submitReceipt(second, 10).join().duoXp());
        }
    }
    @Test void pendingDeliverySurvivesInterruptionWithoutCreditOrOwnershipTransfer() throws Exception {
        var db = dir.resolve("delivery.sqlite");
        var subject = UUID.randomUUID();
        var capture = new PokemonLedger.Action("capture/" + subject, HUNTER, player, subject, "pack:b", "a", start);
        try (var ledger = new PokemonLedger(db)) {
            ledger.view(player).join();
            try (var connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + db);
                 var st = connection.createStatement()) {
                st.execute("CREATE TRIGGER fail_save BEFORE INSERT ON pokemon_action BEGIN SELECT RAISE(ABORT,'stop'); END");
                assertThrows(java.util.concurrent.CompletionException.class, () -> ledger.submit(capture).join());
                st.execute("DROP TRIGGER fail_save");
            }
        }
        try (var ledger = new PokemonLedger(db)) {
            assertEquals(1, ledger.pendingCaptures(player).join());
            assertEquals(0, ledger.view(player).join().xp().get(HUNTER));
            for (var other : java.util.List.of(UUID.randomUUID(), player)) {
                var moved = new PokemonLedger.Action(capture.root(), HUNTER, other, subject, "pack:b", "a", start.plusSeconds(60));
                assertEquals(PokemonLedger.Result.CONFLICT, ledger.submit(moved).join());
            }
            assertEquals(PokemonLedger.Result.APPLIED, ledger.submit(capture).join());
        }
        try (var ledger = new PokemonLedger(db)) {
            assertEquals(PokemonLedger.Result.REPLAY, ledger.submit(capture).join());
            assertEquals(12, ledger.view(player).join().xp().get(HUNTER));
            assertEquals(0, ledger.pendingCaptures(player).join());
        }
    }
    @Test void onlyThreeSelectedPairsPerDayAndNoBonusOrTestMarks() {
        var db = dir.resolve("ranking.sqlite");
        try (var ledger = new PokemonLedger(db, java.util.Set.of(player), true)) {
            for (int i = 0; i < 4; i++) {
                String id = UUID.randomUUID().toString();
                var first = action(TRAINER, UUID.randomUUID(), "a" + i, id, i * 2);
                var second = action(TRAINER, UUID.randomUUID(), "b" + i, id, i * 2 + 1);
                assertEquals(0, ledger.submitReceipt(first, 10).join().duoXp());
                var paid = ledger.submitReceipt(second, 10).join();
                assertEquals(i < 3 ? 30 : 0, paid.duoXp());
                assertEquals(11, paid.xp());
            }
            assertEquals(90, ledger.view(player).join().xp().get(BOND));
            assertEquals(88, ledger.view(player).join().xp().get(TRAINER));
            var open = new com.bigbangcraft.bigbangskills.common.config.PilotAccess(false, java.util.Set.of());
            for (var skill : java.util.List.of(BOND, TRAINER)) {
                assertEquals(1, ledger.ranking(skill, open).join().position(player));
                assertEquals(0, ledger.ranking(skill, com.bigbangcraft.bigbangskills.common.config.PilotAccess.CLOSED).join().size());
            }
        }
    }

    @Test void existingPublicProfileOnlyGrantsNewSkillsWithExplicitSwitchAndProviders() throws Exception {
        var file = dir.resolve("pack.properties");
        String flags = "bigmon-field=true\nmode=active\nexperimental-capture=true\ntrainer-credit=true\neclosao-xp=true\n";
        Files.writeString(file, flags);
        var existing = PokemonConfig.load(file, false, false, false, true, true);
        for (var skill : PokemonSkill.values()) {
            assertEquals(skill.expansion() ? PokemonConfig.Mode.OBSERVE : PokemonConfig.Mode.ACTIVE, existing.modeFor(skill));
        }
        Files.writeString(file, flags + "evolutionist=active\npokeangler=active\nbond=active\n");
        var allowed = PokemonConfig.load(file, false, false, false, true, true);
        var unavailable = PokemonConfig.load(file, false, false, false, true, false);
        for (var skill : PokemonSkill.values()) {
            assertEquals(PokemonConfig.Mode.ACTIVE, allowed.modeFor(skill));
            assertNotEquals(PokemonConfig.Mode.ACTIVE, unavailable.modeFor(skill));
        }
    }
}
