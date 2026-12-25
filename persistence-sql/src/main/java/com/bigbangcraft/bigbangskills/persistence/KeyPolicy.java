package com.bigbangcraft.bigbangskills.persistence;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntSupplier;

/** Server-side laboratory policy. No command, economy, inventory or virtual-key fallback. */
public final class KeyPolicy {
    public enum Mode { OFF, FIXED, SIMULATE }
    public enum Source { ORE, VANILLA_FISH, DUNGEON_WIN, AFK_FISH, ADMIN, DERIVED }
    public static final String COPPER = "crate_cobre_key";
    public static final String IRON = "crate_ferro_key";
    public static final String DEFAULTS = """
            # Laboratory only. OFF, FIXED or SIMULATE. Simulation cannot issue items.
            mode=OFF
            # One shared mark per server minute. Day/week in America/Sao_Paulo.
            daily=18
            weekly=126
            fixed.marks=8
            fixed.ironEvery=4
            # Only simulated draws. Failure guarantees the next eligible attempt.
            simulation.marks=5
            simulation.firstPercent=50
            simulation.ironPercent=20
            simulation.specialistIronPercent=30
            simulation.level=5
            # Dungeon has a separate guarantee. Never count a ticket or an admission.
            dungeon.firstPercent=50
            dungeon.ironPercent=25
            # Zero disables that source. Mining and manual fishing are separate allowlists.
            mining.enabled=1
            fishing.enabled=0
            dungeon.enabled=0
            """;
    final Mode mode;
    private final Map<String, Integer> values;
    private KeyPolicy(Mode mode, Map<String, Integer> values) {
        this.mode = mode;
        this.values = Map.copyOf(values);
    }

    public static KeyPolicy loadOrCreate(Path file) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        if (Files.notExists(file)) Files.writeString(file, DEFAULTS, java.nio.file.StandardOpenOption.CREATE_NEW);
        return parse(Files.readString(file));
    }

    static KeyPolicy parse(String text) {
        var values = new HashMap<String, Integer>();
        Mode mode = null;
        for (var line : text.lines().map(String::trim).toList()) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            var parts = line.split("=", -1);
            if (parts.length != 2) throw new IllegalArgumentException(line);
            var key = parts[0].trim();
            var value = parts[1].trim();
            if (key.equals("mode") && mode == null) {
                mode = Mode.valueOf(value);
                continue;
            }
            int max = switch (key) {
                case "daily" -> 18;
                case "weekly" -> 126;
                case "mining.enabled", "fishing.enabled", "dungeon.enabled" -> 1;
                case "fixed.marks", "fixed.ironEvery", "simulation.marks", "simulation.level" -> 1000;
                case "simulation.firstPercent", "simulation.ironPercent", "simulation.specialistIronPercent",
                     "dungeon.firstPercent", "dungeon.ironPercent" -> 100;
                default -> throw new IllegalArgumentException(key);
            };
            int n = Integer.parseInt(value);
            if (n < (key.endsWith("Percent") || key.endsWith(".enabled") ? 0 : 1)
                    || n > max || values.put(key, n) != null) throw new IllegalArgumentException(key);
        }
        if (mode == null || values.size() != 14) throw new IllegalArgumentException("Incomplete key policy");
        return new KeyPolicy(mode, values);
    }

    boolean enabled(Source source) {
        return mode != Mode.OFF && switch (source) {
            case ORE -> values.get("mining.enabled") == 1;
            case VANILLA_FISH -> values.get("fishing.enabled") == 1;
            case DUNGEON_WIN -> values.get("dungeon.enabled") == 1;
            default -> false;
        };
    }

    static final class State {
        int today, week, marks, earned;
        boolean missed, dungeonMissed, allHigh = true;
        long lastMinute = -1;
    }

    private static boolean hit(int percent, IntSupplier roll) {
        int n = roll.getAsInt();
        if (n < 0 || n >= 100) throw new IllegalArgumentException("Roll outside 0..99");
        return n < percent;
    }

    boolean available(State s, Source source, long minute) {
        return enabled(source) && s.today < values.get("daily") && s.week < values.get("weekly")
                && (source == Source.DUNGEON_WIN || minute > s.lastMinute);
    }

    String advance(State s, Source source, long minute, int level, IntSupplier roll) {
        Objects.requireNonNull(s);
        if (!available(s, source, minute)) return null;
        boolean iron;
        if (source == Source.DUNGEON_WIN) {
            if (!s.dungeonMissed && (mode == Mode.FIXED || !hit(values.get("dungeon.firstPercent"), roll))) {
                s.dungeonMissed = true;
                return null;
            }
            s.dungeonMissed = false;
            iron = mode == Mode.SIMULATE && hit(values.get("dungeon.ironPercent"), roll);
        } else {
            s.lastMinute = minute;
            s.allHigh &= level >= values.get("simulation.level");
            if (++s.marks < values.get(mode == Mode.FIXED ? "fixed.marks" : "simulation.marks")) return null;
            s.marks = 0;
            int ironPercent = values.get(s.allHigh ? "simulation.specialistIronPercent" : "simulation.ironPercent");
            s.allHigh = true;
            if (mode == Mode.SIMULATE && !s.missed && !hit(values.get("simulation.firstPercent"), roll)) {
                s.missed = true;
                return null;
            }
            s.missed = false;
            s.earned++;
            iron = mode == Mode.FIXED ? s.earned % values.get("fixed.ironEvery") == 0 : hit(ironPercent, roll);
        }
        s.today++;
        s.week++;
        return iron ? IRON : COPPER;
    }
}
