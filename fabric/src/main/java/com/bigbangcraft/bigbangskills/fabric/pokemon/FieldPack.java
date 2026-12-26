package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.bigbangcraft.bigbangskills.common.config.ResearchCoverage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class FieldPack {
    private FieldPack() {}

    static Set<String> difference(Map<String,String> mods) throws IOException {
        try (var input = FieldPack.class.getResourceAsStream("/bigmon-field.tsv")) {
            if (input == null) return Set.of("missing-manifest");
            var diff = new TreeSet<>(mods.keySet());
            for (var line : new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList()) {
                var pair = line.split("\t", 2);
                String id = pair[0];
                // Provider changes require independently reviewed builds AND a live initialized gate.
                if (pair[1].equals(mods.get(id)) || ResearchCoverage.supported(id, mods.get(id))) diff.remove(id);
                else diff.add(pair[0]);
            }
            return diff;
        }
    }
}
