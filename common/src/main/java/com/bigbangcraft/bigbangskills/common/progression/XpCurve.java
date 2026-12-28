package com.bigbangcraft.bigbangskills.common.progression;

import java.math.BigDecimal;

public interface XpCurve {
    default int initialLevel() { return 1; }
    BigDecimal totalXpForLevel(int level);
    int levelAt(BigDecimal totalXp, int maxLevel);
}
