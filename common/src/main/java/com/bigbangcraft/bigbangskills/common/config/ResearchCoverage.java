package com.bigbangcraft.bigbangskills.common.config;

import java.util.Map;
import java.util.Set;

/** Minimum activity APIs. Build metadata is irrelevant. ClassicGate checks the live contracts. */
public final class ResearchCoverage {
    private static final Map<String, String> MINIMUM = Map.of(
            "bigbang_tournaments", "1.1.0", "cobblemonraiddens", "0.14.6",
            "bigbangsafari", "0.1.2", "bigbanggyms", "0.5.4",
            "bigbangdungeon", "1.7.4", "bigminecraftaddons", "0.8.17",
            "bigbang_instances", "1.0.0", "bigbangessentials", "1.0.2.6",
            "rctapi", "0.16.2-beta", "rctmod", "0.19.2-beta");

    private ResearchCoverage() {}

    public static boolean supported(String id, String version) {
        return id != null && atLeast(version, MINIMUM.get(id));
    }

    public static boolean atLeast(String version, String minimum) {
        if (version == null || minimum == null) return false;
        String base = version.split("[+]", 2)[0];
        if (base.equals(minimum)) return true;
        if (!base.matches("[0-9]+([.][0-9]+){2,3}")) return false;
        return java.lang.module.ModuleDescriptor.Version.parse(base)
                .compareTo(java.lang.module.ModuleDescriptor.Version.parse(minimum)) >= 0;
    }

    public static boolean covers(String id, String version, Map<String, String> initialized) {
        return initialized != null && supported(id, version)
                && version.equals(initialized.get(id));
    }

    public static Set<String> ids() { return MINIMUM.keySet(); }
}
