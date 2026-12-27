package com.bigbangcraft.bigbangskills.common.skill;

import com.bigbangcraft.bigbangskills.api.SkillId;
import java.text.Normalizer;
import java.util.*;

/** Localized command arguments only. Configuration and stored IDs remain canonical. */
public final class SkillNames {
    private final Map<String, SkillId> aliases = new TreeMap<>();

    public SkillNames(SkillRegistry registry) {
        for (var def : registry.snapshot().values()) {
            var id = def.id();
            aliases.put(id.path(), id);
            aliases.put(normalize(SkillMessages.text(def.nameKey(), SkillMessages.PT_BR)), id);
        }
        alias("swords", "espada", "sword");
        alias("axes", "machado", "axe");
        alias("woodcutting", "lenhador", "madeira", "woodcut", "woodcuting");
        alias("archery", "arqueiro", "arquearia");
        alias("crossbows", "besta", "crossbow");
        alias("maces", "maca", "mace");
        alias("spears", "lanca", "spear");
        alias("tridents", "tridente", "trident");
        alias("unarmed", "punhos");
        alias("mining", "mineracao", "minerar");
        alias("taming", "domesticacao");
    }

    private void alias(String path, String... names) {
        var skill = aliases.get(path);
        if (skill != null) for (var name : names) aliases.put(name, skill);
    }

    private static String normalize(String input) {
        return Normalizer.normalize(input.strip().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replaceAll("[ _-]+", "");
    }

    public SkillId resolve(String input) {
        String value = input.strip().toLowerCase(Locale.ROOT);
        if (value.startsWith("bigbangskills:")) value = value.substring("bigbangskills:".length());
        return aliases.get(normalize(value));
    }

    public Set<String> suggestions() { return Collections.unmodifiableSet(aliases.keySet()); }
}
