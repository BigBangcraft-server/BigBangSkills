package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

record PokemonConfig(Mode mode, boolean hunter, boolean breeder, boolean trainer,
                     boolean researcher, boolean clues, boolean compareIvs, boolean trainerCredit, boolean fieldRoute, boolean camp, boolean pulse, boolean activeContext, boolean testKeys, boolean pack, boolean hatchCredit,
                     Mode evolutionist, Mode pokeangler, Mode bond, boolean fossils, boolean fishing,
                     boolean snacks, boolean battleCapture, boolean restoreWild) {
    enum Mode {
        OFF("desligado"), OBSERVE("observação"), ACTIVE("piloto");
        final String label;
        Mode(String label) { this.label = label; }
    }

    boolean restores(String source) {
        return restoreWild && switch (source) {
            case "natural" -> true;
            case "snack" -> snacks;
            case "fishing" -> fishing;
            // Older test builds marked natural and fishing encounters identically.
            case "" -> fishing;
            default -> false;
        };
    }

    boolean skillEnabled(PokemonSkill skill) {
        return modeFor(skill) != Mode.OFF;
    }

    Mode modeFor(PokemonSkill skill) {
        Mode requested = switch (skill) {
            case EVOLUTIONIST -> evolutionist;
            case POKEANGLER -> pokeangler;
            case BOND -> bond;
            default -> legacy(skill) ? mode : Mode.OFF;
        };
        if (requested == Mode.OFF || mode == Mode.OFF) return Mode.OFF;
        if (!activeContext || mode == Mode.OBSERVE || skill == PokemonSkill.TRAINER && !trainerCredit
                || skill == PokemonSkill.BREEDER && !hatchCredit) return Mode.OBSERVE;
        return requested;
    }

    private boolean legacy(PokemonSkill skill) {
        return switch (skill) {
            case EVOLUTIONIST, POKEANGLER, BOND -> throw new IllegalArgumentException(skill.id);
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
        return load(file, minimal, researchContext, restricted, publicBeta, false);
    }

    static PokemonConfig load(Path file, boolean minimal, boolean researchContext, boolean restricted,
                              boolean publicBeta, boolean matched) throws IOException {
        var props = new Properties();
        if (Files.exists(file)) {
            try (var reader = Files.newBufferedReader(file)) { props.load(reader); }
        }
        boolean requested = flag(props, "bigmon-field", false);
        boolean pack = requested && matched && publicBeta && !restricted;
        boolean effects = requested ? pack : minimal;
        boolean hatch = flag(props, "eclosao-xp", false);
        if (hatch && !requested) throw new IllegalArgumentException("Eclosão requer BigMon");
        for (String effect : new String[]{"reembolso", "incubacao", "bonus-xp"}) {
            if (flag(props, effect, false)) throw new IllegalArgumentException("Efeito ainda não homologado: " + effect);
        }
        var mode = Mode.valueOf(props.getProperty("mode", "off").trim().toUpperCase(Locale.ROOT));
        // In-memory party/PC membership does not prove durable ownership. Legacy flags cannot opt in.
        boolean hunter = flag(props, "hunter", true);
        boolean capture = flag(props, "experimental-capture", false) && hunter && effects && mode == Mode.ACTIVE;
        boolean pulse = flag(props, "pulso", false) && capture;
        boolean testKeys = flag(props, "test-keys", false);
        if (testKeys && !restricted && !publicBeta) throw new IllegalArgumentException("Test credits require a pilot roster or public test build");
        if ((restricted || publicBeta && !requested) && (flag(props, "trainer-credit", false) || flag(props, "experimental-capture", false) || flag(props, "pulso", false)
                || flag(props, "acampamento", false) || flag(props, "field-route", false)
                || flag(props, "compare-ivs", false) || flag(props, "clues", false)))
            throw new IllegalArgumentException("Experimental effects disabled in pilot");
        boolean permit = effects && mode == Mode.ACTIVE && !restricted && (!publicBeta || pack);
        return new PokemonConfig(mode, capture, flag(props, "breeder", true), flag(props, "trainer", true),
                flag(props, "researcher", true), flag(props, "clues", false) && effects, flag(props, "compare-ivs", false) && effects,
                flag(props, "trainer-credit", false) && effects, flag(props, "field-route", false) && effects,
                flag(props, "acampamento", false) && effects, pulse, requested ? pack : researchContext, testKeys, pack, pack && hatch,
                extension(props, "evolutionist", permit), extension(props, "pokeangler", permit),
                extension(props, "bond", permit), flag(props, "fossils", false) && permit,
                flag(props, "fishing-encounters", false) && permit, flag(props, "snack-encounters", false) && permit,
                flag(props, "battle-capture", false) && permit && capture,
                flag(props, "restore-wild", false) && permit);
    }

    private static Mode extension(Properties props, String id, boolean permit) {
        Mode requested = Mode.valueOf(props.getProperty(id, "observe").trim().toUpperCase(Locale.ROOT));
        return !permit && requested == Mode.ACTIVE ? Mode.OBSERVE : requested;
    }

    private static boolean flag(Properties props, String name, boolean fallback) {
        String value = props.getProperty(name, Boolean.toString(fallback)).trim();
        if (!value.equals("true") && !value.equals("false")) throw new IllegalArgumentException("Invalid flag " + name);
        return Boolean.parseBoolean(value);
    }
}
