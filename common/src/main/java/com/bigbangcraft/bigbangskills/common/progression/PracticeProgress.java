package com.bigbangcraft.bigbangskills.common.progression;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** One immutable, bounded value per player and craft. Never part of PlayerProgress. */
public record PracticeProgress(long hundredths, long day, List<String> items) {
    public static final int DAILY_TYPES = 10;
    public static final PracticeProgress EMPTY = new PracticeProgress(0, -1, List.of());

    public PracticeProgress {
        items = List.copyOf(items);
        if (hundredths < 0 || day < -1 || items.size() > DAILY_TYPES || new HashSet<>(items).size() != items.size()
                || items.stream().anyMatch(item -> !valid(item))) throw new IllegalArgumentException("Invalid practice");
    }

    private static boolean valid(String item) {
        return item != null && item.length() <= 128 && item.matches("[a-z0-9_.-]+:[a-z0-9_./-]+");
    }

    public static boolean wornTool(int count, int damage, int durability) {
        return count == 1 && durability > 0 && damage < durability && 10L * damage >= durability;
    }

    /** One point per distinct item per day. A retry, a clock rollback or changing hats cannot reopen it. */
    public PracticeProgress earn(long today, String item, int percent) {
        if (today < 0 || today < day || !valid(item) || hundredths > Long.MAX_VALUE - 110) return this;
        List<String> seen = today == day ? items : List.of();
        if (seen.size() >= DAILY_TYPES || seen.contains(item)) return this;
        var next = new ArrayList<>(seen);
        next.add(item);
        int extra = percent >= 0 && percent <= 10 ? percent : 0;
        return new PracticeProgress(hundredths + 100 + extra, today, next);
    }

    public String display() {
        return BigDecimal.valueOf(hundredths, 2).toPlainString().replace('.', ',');
    }
}
