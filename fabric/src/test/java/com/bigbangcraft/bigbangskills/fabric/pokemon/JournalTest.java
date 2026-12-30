package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static com.bigbangcraft.bigbangskills.fabric.pokemon.PokemonSkill.*;
import static org.junit.jupiter.api.Assertions.*;

class JournalTest {
    @TempDir Path dir;
    private final Instant now = Instant.parse("2026-12-30T17:00:00Z");
    private final UUID owner = UUID.randomUUID();

    @Test void firstSpeciesAndFossilUseSingular() {
        try (var ledger = new PokemonLedger(dir.resolve("singular.sqlite"))) {
            var target = UUID.randomUUID();
            ledger.submit(new PokemonLedger.Action("capture/" + target, HUNTER, owner, target,
                    "pack:first", "pack:forest", now)).join();
            assertTrue(ledger.journal(owner, HUNTER, 1, now).join().summary().getFirst().endsWith("1 espécie no diário"));
            ledger.fossil(owner, UUID.randomUUID(), "pack:first").join();
            assertTrue(ledger.journal(owner, RESEARCHER, 1, now).join().summary()
                    .contains("Paleontologia · 1 selo · pack:first"));
            ledger.fossil(owner, UUID.randomUUID(), "pack:second").join();
            assertTrue(ledger.journal(owner, RESEARCHER, 1, now).join().summary()
                    .contains("Paleontologia · 2 selos · pack:first, pack:second"));
        }
    }

    @Test void historyIsPrivateStableAndPaged() {
        var db = dir.resolve("pages.sqlite");
        try (var ledger = new PokemonLedger(db)) {
            for (int i = 0; i < 14; i++) {
                var target = UUID.randomUUID();
                ledger.submit(new PokemonLedger.Action("capture/" + target, HUNTER, owner, target,
                        "pack:p" + i, "pack:desert", now.minusSeconds(60L * (13 - i)),
                        new PokemonLedger.Details("regional", "", ""))).join();
            }
        }
        try (var ledger = new PokemonLedger(db)) {
            var front = ledger.journal(owner, HUNTER, 1, now).join();
            assertTrue(front.more());
            assertEquals(7, front.entries().size());
            assertTrue(front.entries().getFirst().contains("pack:p13 · +12 XP · regional · pack:desert"));
            assertTrue(front.summary().contains("Recorde de espécies sem repetir · 14"));
            var back = ledger.journal(owner, HUNTER, 2, now).join();
            assertFalse(back.more());
            assertEquals(7, back.entries().size());
            assertTrue(back.entries().getLast().startsWith("pack:p0 "));
            for (var skill : values()) assertTrue(ledger.journal(UUID.randomUUID(), skill, 1, now).join().entries().isEmpty());
        }
    }

    @Test void dailySpeciesQuotaAndRollingMinuteAreIndependent() {
        try (var ledger = new PokemonLedger(dir.resolve("quota.sqlite"))) {
            for (int i = 0; i < 6; i++) {
                var target = UUID.randomUUID();
                ledger.submit(new PokemonLedger.Action("fish/" + target, POKEANGLER, owner, target,
                        "pack:fish", "pack:river", now.minusSeconds(30L * (5 - i)))).join();
            }
            var page = ledger.journal(owner, POKEANGLER, 1, now).join();
            assertTrue(page.summary().contains("pack:fish · 5/5 · libera à meia-noite"));
            assertTrue(page.summary().getFirst().contains("40/720"));
            assertEquals(5, page.entries().size());
            assertEquals(1, ledger.journal(owner, POKEANGLER, 1, now.plusSeconds(86400)).join().summary().size());
        }
    }
    @Test void badgesUseOneSubjectAndNeverGrantMoreXp() {
        try (var ledger = new PokemonLedger(dir.resolve("badges.sqlite"))) {
            var id = UUID.randomUUID();
            for (var skill : java.util.List.of(RESEARCHER, HUNTER, POKEANGLER)) {
                String root = switch (skill) {
                    case HUNTER -> "capture/" + id;
                    case POKEANGLER -> "fish/" + id;
                    default -> "scan/" + owner + "/" + id;
                };
                ledger.submit(new PokemonLedger.Action(root, skill, owner, id, "pack:fish", "pack:river", now)).join();
            }
            for (int i = 0; i < 2; i++) {
                var badge = ledger.journal(owner, HUNTER, 1, now).join().summary();
                assertEquals(1, badge.stream().filter(s -> s.contains("Jornada das águas")).count());
                assertEquals(40, ledger.view(owner).join().xp().values().stream().mapToInt(Integer::intValue).sum());
            }
            assertFalse(ledger.journal(UUID.randomUUID(), HUNTER, 1, now).join().summary().toString().contains("Jornada"));
        }
    }

    @Test void revisitsRespectSaoPauloMondayAndCannotRepeatInWeek() {
        var sunday = Instant.parse("2026-12-28T02:59:00Z");
        try (var ledger = new PokemonLedger(dir.resolve("week.sqlite"))) {
            int i = 0;
            for (int expected : new int[] {18, 6, 0}) {
                var id = UUID.randomUUID();
                var action = new PokemonLedger.Action("scan/" + owner + "/" + id, RESEARCHER, owner, id,
                        "pack:variant", "pack:river", sunday.plusSeconds(60L * i++));
                assertEquals(expected, ledger.submitReceipt(action, 0).join().xp());
            }
        }
    }
}
