package com.bigbangcraft.bigbangskills.fabric.pokemon;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

record PokemonConfig(Mode mode, boolean hunter, boolean breeder, boolean trainer,
                     boolean researcher, boolean clues, boolean activeContext) {
    enum Mode {
        OFF("desligado"), OBSERVE("observação"), ACTIVE("piloto");
        final String label;
        Mode(String label) { this.label = label; }
    }

    boolean skillEnabled(PokemonSkill skill) {
        return switch (skill) {
            case HUNTER -> hunter;
            case BREEDER -> breeder;
            case TRAINER -> trainer;
            case RESEARCHER -> researcher;
        };
    }

    static PokemonConfig load(Path file) throws IOException {
        var props = new Properties();
        if (Files.exists(file)) {
            try (var reader = Files.newBufferedReader(file)) { props.load(reader); }
        }
        // An installed activity requires a certified area/queue provider before active mode.
        // The active allowlist is intentionally limited to the minimal test stack.
        boolean minimal = FabricLoader.getInstance().getAllMods().stream()
                .map(mod -> mod.getMetadata().getId())
                .allMatch(PokemonConfig::minimalMod);
        return new PokemonConfig(Mode.valueOf(props.getProperty("mode", "observe").trim().toUpperCase(Locale.ROOT)),
                flag(props, "hunter", true), flag(props, "breeder", true), flag(props, "trainer", true),
                flag(props, "researcher", true), flag(props, "clues", false), minimal);
    }

    private static boolean minimalMod(String id) {
        return id.startsWith("fabric-") || switch (id) {
            case "java", "minecraft", "fabricloader", "cobblemon", "cobbreeding", "bigbangskills",
                 "mixinextras", "sqlite-jdbc", "hikaricp", "mariadb_jdbc", "mysql_connector_j" -> true;
            default -> false;
        };
    }

    private static boolean flag(Properties props, String name, boolean fallback) {
        String value = props.getProperty(name, Boolean.toString(fallback)).trim();
        if (!value.equals("true") && !value.equals("false")) throw new IllegalArgumentException("Invalid flag " + name);
        return Boolean.parseBoolean(value);
    }
}
