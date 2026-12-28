package com.bigbangcraft.bigbangskills.fabric;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class UltimineXpTest {
    @TempDir Path directory;
    @AfterEach void clean() { UltimineXp.clear(); }

    @Test void defaultAwardsOnlyTheFirstAcceptedBlockInEachSelection() throws Exception {
        var config = directory.resolve("ultimine.properties");
        UltimineXp.configure(config);
        assertTrue(Files.readString(config).contains("extra_block_xp=false"));
        assertTrue(UltimineXp.allowed());
        UltimineXp.begin();
        assertTrue(UltimineXp.allowed());
        // A rejected break doesn't consume the one permitted credit.
        assertTrue(UltimineXp.allowed());
        UltimineXp.credited();
        for (int i = 1; i < 64; i++) assertFalse(UltimineXp.allowed());
        UltimineXp.end();
        assertTrue(UltimineXp.allowed());
        UltimineXp.begin();
        assertTrue(UltimineXp.allowed());
        UltimineXp.end();
    }

    @Test void enabledAwardsEveryBlockAndInvalidValuesFail() throws Exception {
        var config = directory.resolve("ultimine.properties");
        Files.writeString(config, "extra_block_xp=true\n");
        UltimineXp.configure(config);
        UltimineXp.begin();
        UltimineXp.credited();
        assertTrue(UltimineXp.allowed());
        UltimineXp.end();
        Files.writeString(config, "extra_block_xp=typo\n");
        assertThrows(IllegalArgumentException.class, () -> UltimineXp.configure(config));
    }

    @Test void nestedSelectionsAndTickCleanupCannotLeak() throws Exception {
        UltimineXp.configure(directory.resolve("ultimine.properties"));
        UltimineXp.begin();
        UltimineXp.begin();
        UltimineXp.credited();
        UltimineXp.end();
        assertFalse(UltimineXp.allowed());
        UltimineXp.clear();
        assertTrue(UltimineXp.allowed());
    }
}
