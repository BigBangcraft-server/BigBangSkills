package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class PublicCreditsTest {
    @TempDir Path dir;
    private static PokemonLedger.Action scan(UUID player, int minute) {
        UUID subject = UUID.randomUUID();
        return new PokemonLedger.Action("scan/" + player + "/" + subject, PokemonSkill.RESEARCHER,
                player, subject, "cobblemon:fixture" + minute, "minecraft:plains",
                Instant.parse("2026-12-25T03:00:00Z").plusSeconds(minute * 61L));
    }
    @Test void publicCreditIsIsolatedIdempotentAndPersists() {
        var first=UUID.randomUUID(); var second=UUID.randomUUID(); var path=dir.resolve("public.sqlite");
        var last=scan(first,6);
        try (var ledger=new PokemonLedger(path, Set.of(), true, true)) {
            for (int i=0;i<6;i++) assertEquals(PokemonLedger.Result.APPLIED, ledger.submit(scan(first,i)).join());
            for (int i=0;i<7;i++) assertEquals(PokemonLedger.Result.APPLIED, ledger.submit(scan(second,i)).join());
            assertEquals(PokemonLedger.Result.APPLIED, ledger.submit(last).join());
            assertEquals(PokemonLedger.Result.REPLAY, ledger.submit(last).join());
            assertEquals(1,ledger.view(first).join().teste1());
            assertEquals(1,ledger.view(second).join().teste1());
        }
        try (var reopened=new PokemonLedger(path, Set.of(), true, true)) {
            assertEquals(PokemonLedger.Result.REPLAY,reopened.submit(last).join());
            assertEquals(1,reopened.view(first).join().teste1());
            assertEquals(1,reopened.view(second).join().teste1());
        }
    }
    @Test void unknownContextCannotIssueAndExperimentalFlagsStayRejected() throws Exception {
        var player=UUID.randomUUID(); var p=dir.resolve("pokemon.properties");
        Files.writeString(p,"mode=active\nresearcher=true\ntest-keys=true\n");
        var cfg=PokemonConfig.load(p,false,false,false,true);
        assertTrue(cfg.testKeys()); assertFalse(cfg.activeContext());
        try (var ledger=new PokemonLedger(dir.resolve("unknown.sqlite"),Set.of(),false,true)) {
            for (int i=0;i<7;i++) ledger.submit(scan(player,i)).join();
            assertEquals(0,ledger.view(player).join().teste1());
            assertEquals(0,ledger.view(player).join().marks());
        }
        for (var effect : new String[]{"trainer-credit","experimental-capture","pulso","reembolso","incubacao","bonus-xp","eclosao-xp","acampamento","field-route","compare-ivs","clues"}) {
            Files.writeString(p,"mode=active\ntest-keys=true\n"+effect+"=true\n");
            assertThrows(IllegalArgumentException.class,()->PokemonConfig.load(p,true,true,false,true),effect);
        }
    }
}
