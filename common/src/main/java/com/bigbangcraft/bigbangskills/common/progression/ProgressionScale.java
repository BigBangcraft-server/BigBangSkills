package com.bigbangcraft.bigbangskills.common.progression;

/** Selected once, before any registry, config tables or ability catalog are loaded. */
public enum ProgressionScale {
    STANDARD(1), RETRO(0);

    public static final ProgressionScale CURRENT = valueOf(
            System.getProperty("bigbangskills.scale", "RETRO").trim().toUpperCase(java.util.Locale.ROOT));
    public static final boolean RETRO_MODE = CURRENT == RETRO;
    public final int initialLevel;

    ProgressionScale(int initialLevel) { this.initialLevel = initialLevel; }
}
