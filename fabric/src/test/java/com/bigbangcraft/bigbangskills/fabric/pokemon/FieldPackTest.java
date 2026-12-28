package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class FieldPackTest {
    @TempDir Path temp;

    @Test void absentCobblemonDoesNotRegisterCommandsOrLoadAdapter() throws Exception {
        assertThrows(ClassNotFoundException.class, () -> Class.forName("com.cobblemon.mod.common.Cobblemon"));
        var extension = new PokemonExtension();
        extension.addCommands(null);
        extension.addAdminCommands(null);
    }

    @Test void fieldUsesOnlyInitializedProtectionsAndLiveVetoProviders() {
        var mods = new HashMap<String,String>();
        com.bigbangcraft.bigbangskills.common.config.ResearchCoverage.ids().forEach(id -> mods.put(id, "live"));
        mods.put("bigbangeventos", "live");
        mods.put("cobblemon_battle_tower", "live");
        mods.put("bigminecraftaddons", "0.8.22+porto.galeria.votes.7.avisos.1.caixa.1");
        var initialized = Map.copyOf(mods);
        java.util.function.BiPredicate<String,String> ready = (id, v) -> initialized.get(id).equals(v);
        assertTrue(FieldPack.unavailable(mods::get, ready).isEmpty());
        mods.put("easyvip", "1.6.3+pix");
        mods.put("unrelated", "new");
        assertTrue(FieldPack.unavailable(mods::get, ready).isEmpty());
        mods.remove("bigbangeventos");
        mods.put("bigminecraftaddons", "uninitialized");
        assertEquals(Set.of("bigminecraftaddons", "bigbangeventos"), FieldPack.unavailable(mods::get, ready));
    }

    @Test void optInRequiresPublicBuildAndProtectedContext() throws Exception {
        var file = temp.resolve("pokemon.properties");
        Files.writeString(file, """
                bigmon-field=true
                mode=active
                experimental-capture=true
                pulso=true
                trainer-credit=true
                acampamento=true
                eclosao-xp=true
                compare-ivs=true
                field-route=true
                clues=true
                """);
        for (boolean matched : List.of(false,true)) for (boolean pub : List.of(false,true)) {
            var c = PokemonConfig.load(file, false, false, false, pub, matched);
            for (boolean enabled : List.of(c.activeContext(), c.hunter(), c.pulse(), c.trainerCredit(),
                    c.camp(), c.hatchCredit(), c.compareIvs(), c.fieldRoute(), c.clues()))
                assertEquals(pub && matched, enabled);
        }
        assertThrows(IllegalArgumentException.class, () -> PokemonConfig.load(file,false,false,true,true,true));
    }

    @Test void hatchRequiresEggReceiptAndCannotPayTwice() {
        try (var ledger = new PokemonLedger(temp.resolve("test.db"), Set.of(), true, true)) {
            var owner = UUID.randomUUID();
            var egg = UUID.randomUUID();
            var a = new PokemonLedger.Action("egg/" + egg, PokemonSkill.BREEDER, owner, egg,
                    "cobblemon:wooper", "cobbreeding:egg", Instant.now());
            assertEquals(PokemonLedger.Result.APPLIED, ledger.submit(a).join());
            assertEquals(PokemonLedger.Result.REPLAY, ledger.submit(a).join());
            assertEquals(PokemonLedger.Result.CAPPED, ledger.submit(new PokemonLedger.Action(
                    "hatch/" + egg, a.skill(), owner, egg, a.species(), a.biome(), a.time())).join());
            var view = ledger.view(owner).join();
            assertEquals(10, view.xp().get(PokemonSkill.BREEDER));
            assertEquals(0, view.teste1() + view.teste2() + view.marks());
        }
    }
}
