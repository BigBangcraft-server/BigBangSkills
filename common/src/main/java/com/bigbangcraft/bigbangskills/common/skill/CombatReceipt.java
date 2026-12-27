package com.bigbangcraft.bigbangskills.common.skill;

import java.math.BigDecimal;

/** Single-use server-side observation. Fabric sends death instead of AFTER_DAMAGE for a lethal hit. */
public final class CombatReceipt {
    private final CombatResolution resolution;
    private final BigDecimal baseXp;
    private final float healthBefore;
    private boolean consumed;

    public CombatReceipt(CombatResolution resolution, BigDecimal baseXp, float healthBefore) {
        this.resolution = resolution;
        this.baseXp = baseXp;
        this.healthBefore = healthBefore;
    }

    public CombatResolution settle(CombatSkillEngine combat, boolean died, float damage, float healthAfter) {
        if (consumed) return null;
        consumed = true;
        if (!Float.isFinite(healthBefore) || healthBefore <= 0 || !Float.isFinite(healthAfter)
                || resolution.award().amount().signum() <= 0 || resolution.award().eventCancelled()) return null;
        // Count no more than the HP at stake. Never credit overkill, blocked or negated damage.
        if (died && healthAfter > 0) return null;
        // Fabric may report pre-armor damage. Absorbed or resisted damage never removed HP.
        float dealt = died ? healthBefore : Math.min(damage, healthBefore - Math.max(0, healthAfter));
        if (!Float.isFinite(dealt) || dealt <= 0) return null;
        return resolution.withAwardAmount(combat.xpForDamage(baseXp, dealt));
    }
}
