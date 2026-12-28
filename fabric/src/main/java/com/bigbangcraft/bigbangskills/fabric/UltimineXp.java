package com.bigbangcraft.bigbangskills.fabric;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Scoped to the server thread while Ultimine processes one selection. */
public final class UltimineXp {
    private static final ThreadLocal<State> CURRENT = new ThreadLocal<>();
    private static volatile boolean extraXp;
    private record State(int depth, boolean credited) {}

    private UltimineXp() {}

    public static void configure(Path file) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            if (Files.notExists(file)) Files.writeString(file,
                    "# true credita XP de Skills em todos os blocos do Ultimine. Reinicie para aplicar.\nextra_block_xp=false\n");
            var properties = new Properties();
            try (var reader = Files.newBufferedReader(file)) { properties.load(reader); }
            String value = properties.getProperty("extra_block_xp", "false").trim();
            if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false"))
                throw new IllegalArgumentException("extra_block_xp must be true or false");
            extraXp = Boolean.parseBoolean(value);
        } catch (IOException failure) { throw new IllegalStateException("Cannot read Ultimine XP configuration", failure); }
    }

    public static void begin() {
        var state = CURRENT.get();
        CURRENT.set(state == null ? new State(1, false) : new State(state.depth() + 1, state.credited()));
    }

    public static void end() {
        var state = CURRENT.get();
        if (state == null || state.depth() == 1) CURRENT.remove();
        else CURRENT.set(new State(state.depth() - 1, state.credited()));
    }

    public static boolean allowed() { var state = CURRENT.get(); return extraXp || state == null || !state.credited(); }
    public static void credited() { var state = CURRENT.get(); if (state != null) CURRENT.set(new State(state.depth(), true)); }
    public static void clear() { CURRENT.remove(); }
}
