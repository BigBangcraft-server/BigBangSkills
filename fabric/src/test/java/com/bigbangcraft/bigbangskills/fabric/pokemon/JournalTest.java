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
}
