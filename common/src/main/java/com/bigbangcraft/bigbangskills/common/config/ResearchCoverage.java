package com.bigbangcraft.bigbangskills.common.config;

import java.util.Map;
import java.util.Set;

/** Only versions whose live player and location checks are handled by ClassicGate. */
public final class ResearchCoverage {
    private static final Map<String, Set<String>> COVERED = Map.ofEntries(
            Map.entry("bigbang_tournaments", Set.of("1.1.0")),
            Map.entry("cobblemonraiddens", Set.of("0.14.6+1.21.1", "0.14.7+1.21.1")),
            Map.entry("bigbangsafari", Set.of("0.1.2", "0.1.2+vitrine.1", "0.1.4")),
            Map.entry("bigbanggyms", Set.of("0.5.4", "0.5.5", "0.5.6", "0.5.7")),
            Map.entry("bigbangdungeon", Set.of("1.7.4+pesca.1", "1.7.5")),
            Map.entry("bigminecraftaddons", Set.of("0.8.17+porto.3", "0.8.17+porto.5", "0.8.17+porto.6", "0.8.17+vitrine.1")),
            Map.entry("bigbang_instances", Set.of("1.0.0")),
            Map.entry("bigbangessentials", Set.of("1.0.2.6+build.1625", "1.0.2.6+build.1628", "1.0.2.6+build.1629", "1.0.2.6+build.1630", "1.0.2.6+build.1678", "1.0.2.6+build.1690")),
            Map.entry("rctapi", Set.of("0.16.2-beta")),
            Map.entry("rctmod", Set.of("0.19.2-beta"))
    );
    private ResearchCoverage() {}

    public static boolean currentAddons(String version) {
        return version != null && version.matches("0[.]8[.]22([+][a-zA-Z0-9.-]+)?");
    }

    public static boolean supported(String id, String version) {
        return id != null && version != null && (COVERED.getOrDefault(id, Set.of()).contains(version)
                || id.equals("bigminecraftaddons") && currentAddons(version));
    }

    public static boolean covers(String id, String version, Map<String, String> initialized) {
        return initialized != null && supported(id, version)
                && version.equals(initialized.get(id));
    }

    public static Set<String> ids() { return COVERED.keySet(); }
}
