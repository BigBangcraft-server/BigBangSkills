package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.bigbangcraft.bigbangskills.common.config.ResearchCoverage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class FieldPack {
    // The four ranking artifacts were exercised together. Reject partial upgrades.
    private static final Map<String,String> RANKINGS = Map.of(
            "bigbangleaderboards", "0.2.0", "bigbangsafari", "0.1.4",
            "bigbangdungeon", "1.7.5", "bigbangfishing", "0.3.6");

    private FieldPack() {}

    static Set<String> difference(Map<String,String> mods) throws IOException {
        return difference(mods, VitrinePack.requested(mods));
    }

    static Set<String> difference(Map<String,String> mods, boolean vitrine) throws IOException {
        try (var input = FieldPack.class.getResourceAsStream("/bigmon-field.tsv")) {
            if (input == null) return Set.of("missing-manifest");
            boolean rankings = vitrine || mods.containsKey("bigbangleaderboards")
                    || RANKINGS.entrySet().stream().anyMatch(e -> e.getValue().equals(mods.get(e.getKey())));
            var diff = new TreeSet<>(mods.keySet());
            // EasyVIP supplies no Skills API. Addons inventory and Essentials claims are checked live.
            diff.remove("easyvip");
            for (var line : new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList()) {
                var pair = line.split("\t", 2);
                String id = pair[0];
                if (rankings && RANKINGS.containsKey(id)) continue;
                if (id.equals("easyvip") || vitrine && VitrinePack.PINS.containsKey(id)) continue;
                if (vitrine && (id.equals("bigminecraftaddons") || id.equals("bigbangessentials"))) {
                    boolean supported = id.equals("bigminecraftaddons")
                            ? ResearchCoverage.currentAddons(mods.get(id))
                            : ResearchCoverage.supported(id, mods.get(id));
                    if (supported) diff.remove(id);
                    else diff.add(id);
                    continue;
                }
                // Provider changes require independently reviewed builds AND a live initialized gate.
                if (pair[1].equals(mods.get(id)) || (!vitrine && ResearchCoverage.supported(id, mods.get(id)))) diff.remove(id);
                else diff.add(pair[0]);
            }
            if (rankings) RANKINGS.forEach((id, version) -> {
                if (version.equals(mods.get(id))) diff.remove(id);
                else diff.add(id);
            });
            if (vitrine) VitrinePack.PINS.forEach((id, pin) -> {
                if (pin.version().equals(mods.get(id))) diff.remove(id);
                else diff.add(id);
            });
            return diff;
        }
    }
}
