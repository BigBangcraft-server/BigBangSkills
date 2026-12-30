package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class PokemonConfigTest {
    @TempDir Path dir;

    @Test void reloadHonorsCurrentSpawnSources() throws Exception {
        var file = dir.resolve("pokemon.properties");
        for (int flags = 0; flags < 8; flags++) {
            boolean restore = (flags & 1) != 0, snack = (flags & 2) != 0, fish = (flags & 4) != 0;
            Files.writeString(file, "bigmon-field=true\nmode=active\nrestore-wild=" + restore
                    + "\nsnack-encounters=" + snack + "\nfishing-encounters=" + fish);
            var config = PokemonConfig.load(file, false, false, false, true, true);
            assertEquals(restore, config.restores("natural"));
            assertEquals(restore && snack, config.restores("snack"));
            assertEquals(restore && fish, config.restores("fishing"));
            assertEquals(restore && fish, config.restores(""));
            assertFalse(config.restores("unknown"));
        }
    }

    @Test void classicPilotAndOldActiveConfigDoNotAuthorizeCapture() throws Exception {
        var file = dir.resolve("pokemon.properties");
        assertEquals(PokemonConfig.Mode.OFF, PokemonConfig.load(file, true).mode());
        Files.writeString(file, "mode=active\nhunter=true\npulso=true\n");
        var old = PokemonConfig.load(file, true);
        assertFalse(old.skillEnabled(PokemonSkill.HUNTER));
        assertFalse(old.pulse());
        assertTrue(old.skillEnabled(PokemonSkill.RESEARCHER));
    }

    @Test void explicitLabOptInCannotOverrideContextModeOrSkill() throws Exception {
        var file = dir.resolve("pokemon.properties");
        var pilot = "experimental-capture=true\npulso=true\n";
        for (var mode : PokemonConfig.Mode.values()) {
            for (var minimal : new boolean[]{true, false}) {
                for (var hunter : new boolean[]{true, false}) {
                    Files.writeString(file, pilot + "mode=" + mode + "\nhunter=" + hunter + "\n");
                    var config = PokemonConfig.load(file, minimal);
                    var allowed = minimal && hunter && mode == PokemonConfig.Mode.ACTIVE;
                    assertEquals(allowed, config.hunter());
                    assertEquals(allowed, config.pulse());
                }
            }
        }
        Files.writeString(file, "mode=active\nexperimental-capture=yes\n");
        assertThrows(IllegalArgumentException.class, () -> PokemonConfig.load(file, true));
    }
}
