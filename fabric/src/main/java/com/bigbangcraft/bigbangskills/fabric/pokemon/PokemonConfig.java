package com.bigbangcraft.bigbangskills.fabric.pokemon;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

record PokemonConfig(Mode mode, boolean hunter, boolean breeder, boolean trainer,
                     boolean researcher, boolean clues, boolean compareIvs, boolean trainerCredit, boolean fieldRoute, boolean camp, boolean pulse, boolean activeContext) {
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
        for (String effect : new String[]{"reembolso", "incubacao", "bonus-xp", "eclosao-xp"}) {
            if (flag(props, effect, false)) throw new IllegalArgumentException("Efeito ainda não homologado: " + effect);
        }
        // An installed activity requires a certified area/queue provider before active mode.
        // The active allowlist is intentionally limited to the minimal test stack.
        boolean minimal = FabricLoader.getInstance().getAllMods().stream()
                .allMatch(PokemonConfig::minimalMod);
        return new PokemonConfig(Mode.valueOf(props.getProperty("mode", "observe").trim().toUpperCase(Locale.ROOT)),
                flag(props, "hunter", true), flag(props, "breeder", true), flag(props, "trainer", true),
                flag(props, "researcher", true), flag(props, "clues", false), flag(props, "compare-ivs", false),
                flag(props, "trainer-credit", false), flag(props, "field-route", false),
                flag(props, "acampamento", false), flag(props, "pulso", false), minimal);
    }

    private static boolean minimalMod(ModContainer mod) {
        if (ActivityContexts.ACTIVITY_MODS.contains(mod.getMetadata().getId())) return false;
        var parent = mod.getContainingMod();
        if (parent.isPresent()) return minimalMod(parent.orElseThrow());
        return switch (mod.getMetadata().getId()) {
            case "java", "minecraft", "fabricloader", "fabric-api", "fabric-language-kotlin",
                 "cobblemon", "bigbangskills" -> true;
            default -> false;
        };
    }

    private static boolean flag(Properties props, String name, boolean fallback) {
        String value = props.getProperty(name, Boolean.toString(fallback)).trim();
        if (!value.equals("true") && !value.equals("false")) throw new IllegalArgumentException("Invalid flag " + name);
        return Boolean.parseBoolean(value);
    }
}
