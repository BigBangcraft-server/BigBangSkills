package com.bigbangcraft.bigbangskills.common.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;

/** Only the configured BigBangRegions IDs and explicitly selected dimensions are excluded. */
public record ClassicScope(Set<String> dimensions, Set<String> regions, Set<String> required) {
    private static final String DIMENSION = "[a-z0-9_.-]+:[a-z0-9_./-]+";
    private static final java.util.regex.Pattern WORLD = java.util.regex.Pattern.compile(DIMENSION);

    public static ClassicScope load(Path file) throws IOException {
        var props = new Properties();
        if (!Files.notExists(file)) {
            try (var reader = Files.newBufferedReader(file)) { props.load(reader); }
        }
        if (!Set.of("dimensions", "regions", "required").containsAll(props.stringPropertyNames()))
            throw new IllegalArgumentException("Unknown classic protection setting");
        return new ClassicScope(values(props, "dimensions", DIMENSION), values(props, "regions", "[A-Za-z0-9_.:-]+"),
                values(props, "required", "[a-z0-9_-]+"));
    }

    private static Set<String> values(Properties props, String key, String format) {
        var text = props.getProperty(key, "").strip();
        if (text.isEmpty()) return Set.of();
        var result = new HashSet<String>();
        for (var token : text.split(",", -1)) {
            var value = token.strip();
            if (!value.matches(format)) throw new IllegalArgumentException("Invalid protection " + key);
            result.add(value);
        }
        return Set.copyOf(result);
    }

    // Exact public getters in TournamentPosition 1.1.0. A positive is a veto only.
    public static boolean nearby(Object position, String dimension, double x, double y, double z, int radius,
                          boolean spectator) throws ReflectiveOperationException {
        if (position == null) return false;
        var type = position.getClass();
        var world = (String) type.getMethod("getDimension").invoke(position);
        if (world == null || !WORLD.matcher(world).matches() || radius <= 0) throw new IllegalArgumentException("Invalid arena");
        if (!dimension.equals(world)) return false;
        double dx = x - (double) type.getMethod("getX").invoke(position);
        double dy = y - (double) type.getMethod("getY").invoke(position);
        double dz = z - (double) type.getMethod("getZ").invoke(position);
        double squared = dx * dx + dy * dy + dz * dz;
        if (!Double.isFinite(squared)) throw new IllegalArgumentException("Invalid arena coordinates");
        // Match TournamentBattleService.isWithinSpectatorRange, not a fixed arena radius.
        double range = spectator ? Math.max(24D, 6D * radius) : radius;
        return squared <= range * range;
    }

}
