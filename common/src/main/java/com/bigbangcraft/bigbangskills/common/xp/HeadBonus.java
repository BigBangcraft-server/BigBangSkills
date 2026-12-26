package com.bigbangcraft.bigbangskills.common.xp;

import com.bigbangcraft.bigbangskills.common.skill.SkillAwardAction;
import com.bigbangcraft.bigbangskills.common.skill.SkillRelationships;
import java.math.BigDecimal;
import java.math.RoundingMode;

public final class HeadBonus {
    private HeadBonus() {}

    public static boolean eligible(SkillAwardAction action) {
        if (!action.realPlayer() || action.eventCancelled() || action.pvp() || !action.pve()
                || action.amount().signum() <= 0 || SkillRelationships.isChild(action.skillId())) return false;
        return switch (action.source()) {
            case INTEGRATION -> "combat_hit".equals(action.reason());
            case BLOCK_BREAK, FISHING, ALCHEMY, REPAIR, TAMING, FALL -> true;
            default -> false;
        };
    }

    public static BigDecimal extra(BigDecimal diminished, BigDecimal normal, int percent) {
        if (percent <= 0 || percent > 10 || diminished.signum() <= 0 || normal.signum() <= 0) return BigDecimal.ZERO;
        return diminished.min(normal).multiply(BigDecimal.valueOf(percent, 2))
                .setScale(4, RoundingMode.DOWN).stripTrailingZeros();
    }
}
