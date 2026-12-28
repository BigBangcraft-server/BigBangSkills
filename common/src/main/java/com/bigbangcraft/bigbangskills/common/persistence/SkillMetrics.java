package com.bigbangcraft.bigbangskills.common.persistence;

import java.util.concurrent.atomic.LongAdder;

/** Process-wide timings for isolated measurements. No player, world, position or event labels. */
public enum SkillMetrics {
    ACCEPT, JOURNAL, SAVE_QUEUE, SQL_WRITE, COMMIT, ACK, FLUSH,
    RANK_COPY, RANK_QUEUE, RANK_READ, RANK_COMPUTE, RANK_SORT, RANK_RESPONSE;

    private static final boolean ENABLED = Boolean.getBoolean("bigbangskills.measure");
    private final LongAdder nanos = new LongAdder();
    private final LongAdder count = new LongAdder();

    public static long start() { return ENABLED ? System.nanoTime() : 0; }

    public void finish(long start) {
        if (!ENABLED) return;
        nanos.add(System.nanoTime() - start);
        count.increment();
    }

    public long calls() { return count.sum(); }
    public long nanos() { return nanos.sum(); }
}
