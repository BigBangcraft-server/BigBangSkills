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

    @Test void inventoryRejectsMissingNestedExtraOrChangedMods() throws Exception {
        var mods = new TreeMap<String,String>();
        var manifest = Path.of("src/public-test/bigmon-field.tsv");
        if (!Files.exists(manifest)) manifest = Path.of("fabric").resolve(manifest);
        for (var line : Files.readAllLines(manifest)) {
            var pair = line.split("\t", 2);
            assertNull(mods.put(pair[0], pair[1]));
        }
        assertEquals(239, mods.size());
        assertTrue(FieldPack.difference(mods).isEmpty());
        var ranked = new TreeMap<>(mods);
        ranked.put("bigbangessentials", "1.0.2.6+build.1629");
        ranked.put("bigbangsafari", "0.1.4");
        ranked.put("bigbangdungeon", "1.7.5");
        ranked.put("bigbangfishing", "0.3.6");
        assertEquals(Set.of("bigbangleaderboards"), FieldPack.difference(ranked));
        ranked.put("bigbangleaderboards", "0.2.0");
        assertEquals(240, ranked.size());
        assertTrue(FieldPack.difference(ranked).isEmpty());
        for (String id : List.of("bigbangsafari", "bigbangdungeon", "bigbangessentials")) {
            assertTrue(com.bigbangcraft.bigbangskills.common.config.ResearchCoverage.covers(id, ranked.get(id), ranked));
            assertFalse(com.bigbangcraft.bigbangskills.common.config.ResearchCoverage.covers(id, ranked.get(id), Map.of()));
        }
        for (String id : List.of("bigbangleaderboards", "bigbangsafari", "bigbangdungeon", "bigbangfishing", "org_xerial_sqlite-jdbc")) {
            var changed = new TreeMap<>(ranked);
            changed.put(id, mods.getOrDefault(id, "unknown"));
            if (id.equals("org_xerial_sqlite-jdbc")) changed.put(id, "3.46.0.0");
            assertEquals(Set.of(id), FieldPack.difference(changed));
        }
        var vitrine = new TreeMap<>(ranked);
        vitrine.put("bigbangessentials", "1.0.2.6+build.1690");
        vitrine.put("easyvip", "1.6.2");
        assertEquals(Set.of("bigminecraftaddons", "bigbanggyms"), FieldPack.difference(vitrine));
        vitrine.put("bigminecraftaddons", "0.8.22+porto.galeria.votes.7.avisos.1");
        assertEquals(Set.of("bigbanggyms"), FieldPack.difference(vitrine));
        vitrine.put("bigbanggyms", "0.5.5");
        assertEquals(Set.of("bigbanggyms"), FieldPack.difference(vitrine));
        vitrine.put("bigbanggyms", "0.5.7");
        assertTrue(FieldPack.difference(vitrine).isEmpty());
        var caixa = new TreeMap<>(vitrine);
        caixa.put("bigminecraftaddons", "0.8.22+porto.galeria.votes.7.avisos.1.caixa.1");
        for (var essentials : List.of("1.0.2.6+build.1678", "1.0.2.6+build.1690")) {
            caixa.put("bigbangessentials", essentials);
            caixa.remove("easyvip");
            assertTrue(FieldPack.difference(caixa).isEmpty());
            for (var vip : List.of("1.6.1", "1.6.2", "1.7.0+new")) {
                caixa.put("easyvip", vip);
                assertTrue(FieldPack.difference(caixa).isEmpty());
            }
        }
        for (var id : List.of("bigminecraftaddons", "bigbangessentials", "easyvip"))
            assertFalse(VitrinePack.PINS.containsKey(id));
        caixa.remove("bigminecraftaddons");
        assertEquals(Set.of("bigminecraftaddons"), FieldPack.difference(caixa));
        caixa.put("bigminecraftaddons", "0.4.3");
        assertEquals(Set.of("bigminecraftaddons"), FieldPack.difference(caixa));
        var mixed = new TreeMap<>(ranked);
        mixed.put("bigbanggyms", "0.5.7");
        assertFalse(FieldPack.difference(mixed).isEmpty());
        vitrine.put("bigbangessentials", "1.0.2.6+build.1675");
        assertEquals(Set.of("bigbangessentials"), FieldPack.difference(vitrine));
        vitrine.put("bigbangessentials", "1.0.2.6+build.1690");
        assertFalse(FieldPack.difference(ranked, true).isEmpty());
        assertThrows(java.io.IOException.class, () -> VitrinePack.verify(vitrine, id -> List.of()));
        var wrong = Files.writeString(temp.resolve("other.jar"), "different build");
        assertThrows(java.io.IOException.class, () -> VitrinePack.verify(vitrine, id -> List.of(wrong)));
        for (var id : VitrinePack.PINS.keySet()) {
            var partial = new TreeMap<>(vitrine);
            partial.remove(id);
            assertEquals(Set.of(id), FieldPack.difference(partial, true));
        }
        vitrine.put("bigbangessentials", "1.0.2.6+build.1663");
        assertEquals(Set.of("bigbangessentials"), FieldPack.difference(vitrine));
        vitrine.put("bigbangessentials", "1.0.2.6+build.1641");
        assertEquals(Set.of("bigbangessentials"), FieldPack.difference(vitrine));
        vitrine.put("bigbangessentials", "1.0.2.6+build.1636");
        assertEquals(Set.of("bigbangessentials"), FieldPack.difference(vitrine));
        vitrine.put("bigbangessentials", "1.0.2.6+build.1633");
        assertEquals(Set.of("bigbangessentials"), FieldPack.difference(vitrine));
        mods.put("bigbangessentials", "1.0.2.6+build.1630");
        mods.put("bigbangsafari", "0.1.2+vitrine.1");
        mods.put("bigminecraftaddons", "0.8.17+vitrine.1");
        assertTrue(FieldPack.difference(mods).isEmpty());
        mods.put("bigbangessentials", "unknown");
        mods.remove("cardinal-components-base");
        mods.put("unknown-addon", "1");
        assertEquals(Set.of("bigbangessentials", "cardinal-components-base", "unknown-addon"), FieldPack.difference(mods));
    }

    @Test void optInRequiresPublicBuildAndExactContext() throws Exception {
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
