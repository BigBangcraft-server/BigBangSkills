package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static com.bigbangcraft.bigbangskills.fabric.pokemon.PokemonSkill.*;
import static org.junit.jupiter.api.Assertions.*;

class FieldBookTest {
    @TempDir Path dir;
    private final UUID owner = UUID.randomUUID();

    @Test void comparisonGatesAndPrivateReferences() throws Exception {
        String a = "31/20/5/7/31/2", b = "31/21/5/7/31/2";
        assertFalse(FieldBook.compare(a,b,4,0).contains("◆"));
        assertTrue(FieldBook.compare(a,b,5,0).contains("◆ Ataque 20/21"));
        assertTrue(FieldBook.compare(a,b,14,2).contains("nível 15"));
        assertEquals("◆ Ataque 20/21", FieldBook.compare(a,b,15,2));
        var path = dir.resolve("journal.sqlite");
        try (var ledger = new PokemonLedger(path)) {
            assertTrue(ledger.preference(owner, false, a).join().contains("nível 50"));
            try (var db = DriverManager.getConnection("jdbc:sqlite:" + path);
                 var stmt = db.prepareStatement("""
                    WITH RECURSIVE n(i) AS (VALUES(1) UNION ALL SELECT i+1 FROM n WHERE i < 515)
                    INSERT INTO pokemon_action SELECT ?||i,?,?,i,'a','b','2025-01-01','w',i,12 FROM n
                    """)) {
                for (var skill : List.of(BREEDER, RESEARCHER)) {
                    stmt.setString(1, skill.id);
                    stmt.setString(2, owner.toString());
                    stmt.setString(3, skill.id);
                    stmt.executeUpdate();
                }
            }
            ledger.preference(owner, false, a).join();
            ledger.preference(owner, false, b).join();
            for (int i = 0; i < 6; i++) ledger.preference(owner, true, "a:" + i).join();
            assertTrue(ledger.preference(owner, true, "b:c").join().contains("cheia"));
            assertTrue(ledger.preference(owner, true, "a:2").join().contains("Removida"));
        }
        try (var ledger = new PokemonLedger(path)) {
            assertEquals(b, ledger.book(owner, BREEDER, List.of()).join().reference());
            assertEquals(5, ledger.book(owner, RESEARCHER, List.of()).join().pins().size());
            var other = ledger.book(UUID.randomUUID(), RESEARCHER, List.of()).join();
            assertTrue(other.pins().isEmpty() && other.reference().isEmpty());
        }
    }

    @Test void peakFollowsPartnerAndAchievementsStayWithThePlayer() {
        String subject = UUID.randomUUID().toString();
        try (var ledger = new PokemonLedger(dir.resolve("bond.sqlite"))) {
            ledger.submit(new PokemonLedger.Action("friend/" + subject + "/75", BOND, owner,
                    UUID.fromString(subject), "pack:a", "skills:friendship", Instant.now(),
                    new PokemonLedger.Details("", "75", ""))).join();
            var mine = ledger.book(owner, BOND, List.of(subject)).join().partners().get(subject);
            var traded = ledger.book(UUID.randomUUID(), BOND, List.of(subject)).join().partners().get(subject);
            assertEquals(75, mine.peak());
            assertEquals(1, mine.achievements());
            assertEquals(75, traded.peak());
            assertEquals(0, traded.achievements());
            assertTrue(ledger.book(owner, BOND, List.of()).join().partners().isEmpty());
        }
    }
}
