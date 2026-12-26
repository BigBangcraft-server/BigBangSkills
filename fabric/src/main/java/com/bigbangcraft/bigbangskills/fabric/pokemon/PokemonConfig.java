package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

record PokemonConfig(Mode mode, boolean hunter, boolean breeder, boolean trainer,
                     boolean researcher, boolean clues, boolean compareIvs, boolean trainerCredit, boolean fieldRoute, boolean camp, boolean pulse, boolean activeContext, boolean testKeys) {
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

    static PokemonConfig load(Path file, boolean minimal) throws IOException {
        return load(file, minimal, minimal, false);
    }

    static PokemonConfig load(Path file, boolean minimal, boolean restricted) throws IOException {
        return load(file, minimal, minimal, restricted);
    }

    static PokemonConfig load(Path file, boolean minimal, boolean researchContext, boolean restricted) throws IOException {
        return load(file, minimal, researchContext, restricted, false);
    }

    static PokemonConfig load(Path file, boolean minimal, boolean researchContext, boolean restricted, boolean publicBeta) throws IOException {
        var props = new Properties();
        if (Files.exists(file)) {
            try (var reader = Files.newBufferedReader(file)) { props.load(reader); }
        }
        for (String effect : new String[]{"reembolso", "incubacao", "bonus-xp", "eclosao-xp"}) {
            if (flag(props, effect, false)) throw new IllegalArgumentException("Efeito ainda não homologado: " + effect);
        }
        var mode = Mode.valueOf(props.getProperty("mode", "off").trim().toUpperCase(Locale.ROOT));
        // In-memory party/PC membership does not prove durable ownership. Legacy flags cannot opt in.
        boolean hunter = flag(props, "hunter", true);
        boolean capture = flag(props, "experimental-capture", false) && hunter && minimal && mode == Mode.ACTIVE;
        boolean pulse = flag(props, "pulso", false) && capture;
        boolean testKeys = flag(props, "test-keys", false);
        if (testKeys && !restricted && !publicBeta) throw new IllegalArgumentException("Test credits require a pilot roster or public test build");
        if ((restricted || publicBeta) && (flag(props, "trainer-credit", false) || flag(props, "experimental-capture", false) || flag(props, "pulso", false)
                || flag(props, "acampamento", false) || flag(props, "field-route", false)
                || flag(props, "compare-ivs", false) || flag(props, "clues", false)))
            throw new IllegalArgumentException("Experimental effects disabled in pilot");
        return new PokemonConfig(mode, capture, flag(props, "breeder", true), flag(props, "trainer", true),
                flag(props, "researcher", true), flag(props, "clues", false) && minimal, flag(props, "compare-ivs", false) && minimal,
                flag(props, "trainer-credit", false) && minimal, flag(props, "field-route", false) && minimal,
                flag(props, "acampamento", false) && minimal, pulse, researchContext, testKeys);
    }

    private static boolean flag(Properties props, String name, boolean fallback) {
        String value = props.getProperty(name, Boolean.toString(fallback)).trim();
        if (!value.equals("true") && !value.equals("false")) throw new IllegalArgumentException("Invalid flag " + name);
        return Boolean.parseBoolean(value);
    }
}
