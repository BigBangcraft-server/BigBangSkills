package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.bigbangcraft.bigbangskills.common.config.ResearchCoverage;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiPredicate;
import java.util.function.Function;

/** Only field XP requires this activity coverage. ActivityContexts checks live sessions. */
final class FieldPack {
    private FieldPack() {}

    static Set<String> unavailable(Function<String,String> version, BiPredicate<String,String> initialized) {
        var missing = new TreeSet<String>();
        for (String id : ResearchCoverage.ids()) {
            if (!initialized.test(id, version.apply(id))) missing.add(id);
        }
        for (String id : Set.of("bigbangeventos", "cobblemon_battle_tower")) {
            if (version.apply(id) == null) missing.add(id);
        }
        return missing;
    }
}
