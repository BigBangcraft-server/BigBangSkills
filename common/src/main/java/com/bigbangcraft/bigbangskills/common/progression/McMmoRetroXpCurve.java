package com.bigbangcraft.bigbangskills.common.progression;

import java.math.BigDecimal;
import java.math.BigInteger;

/** Sum of N integer costs starting at base, with a constant increment. */
public record McMmoRetroXpCurve(int base, int multiplier) implements XpCurve {
    public McMmoRetroXpCurve {
        if (base < 1 || multiplier < 1) throw new IllegalArgumentException("Invalid Retro curve");
    }

    @Override public int initialLevel() { return 0; }

    @Override public BigDecimal totalXpForLevel(int level) {
        if (level <= 0) return BigDecimal.ZERO;
        var twiceAverage = 2L * base + (level - 1L) * multiplier;
        return new BigDecimal(BigInteger.valueOf(twiceAverage).multiply(BigInteger.valueOf(level)).shiftRight(1));
    }

    @Override public int levelAt(BigDecimal totalXp, int maxLevel) {
        if (totalXp.signum() < 0 || maxLevel < 0) throw new IllegalArgumentException("Negative XP or cap");
        if (totalXp.compareTo(BigDecimal.valueOf(base)) < 0) return 0;
        // Solve m*N² + (2b-m)*N - 2*XP <= 0. Costs are integral, so fractions cannot round up.
        var linear = BigInteger.valueOf(2L * base - multiplier);
        var root = linear.multiply(linear).add(totalXp.toBigInteger().multiply(BigInteger.valueOf(8L * multiplier))).sqrt();
        return root.subtract(linear).divide(BigInteger.valueOf(2L * multiplier)).min(BigInteger.valueOf(maxLevel)).intValueExact();
    }
}
