package com.bigbangcraft.bigbangskills.platform;

import com.bigbangcraft.bigbangskills.common.antiexploit.BlockKey;
import com.bigbangcraft.bigbangskills.common.antiexploit.BlockProvenanceService;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;

/** Synthetic index on the real server thread. Never touches the world's placement file. */
final class BlockIndexScenario {
    private static final int[] LOADS = {0, 1, 100};
    private static final int WARMUP = 20;
    private static final int SAMPLES = 120;
    private static final int PERIOD = WARMUP + SAMPLES;
    private static final UUID WORLD = new UUID(0, 7);
    private final BlockKey[] keys = new BlockKey[100];
    private final boolean measure = Files.exists(Path.of("measure-ticks"));
    private final List<GarbageCollectorMXBean> collectors = measure ? ManagementFactory.getGarbageCollectorMXBeans() : List.of();
    private final ThreadMXBean threads = measure ? ManagementFactory.getThreadMXBean() : null;
    private final int sections = measure ? 5000 : 100;
    private final BlockProvenanceService index = new BlockProvenanceService(sections + keys.length);
    private final GameTestHelper helper;
    private final PlayerProgressService progress;
    private final StringBuilder csv = new StringBuilder("tick,marks,tick_ns,mark_ns,clear_ns,pending_xp,gc_ms,allocated_bytes\n");

    BlockIndexScenario(GameTestHelper helper, PlayerProgressService progress) {
        this.helper = helper;
        this.progress = progress;
    }

    void start() {
        for (int i = 0; i < sections; i++) index.markPlaced(new BlockKey(WORLD, i * 16 + 1, 79, 15));
        for (int i = 0; i < keys.length; i++) keys[i] = new BlockKey(WORLD, i * 16 + 2, 79, i % 16);
        step(0);
    }

    private void step(int sample) {
        if (sample == LOADS.length * PERIOD) {
            helper.assertTrue(index.size() == sections && index.reliable(), "Inconsistent final index");
            index.close();
            try {
                Files.writeString(Path.of("ticks.csv"), csv, StandardOpenOption.CREATE_NEW);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            helper.succeed();
            return;
        }
        var server = helper.getLevel().getServer();
        int tick = server.getTickCount();
        int count = measure ? LOADS[sample / PERIOD] : keys.length;
        // Checking size() used to scan the whole index, including on idle ticks.
        boolean check = sample % PERIOD < WARMUP;
        long gc = measure ? gcMillis() : 0;
        long bytes = measure ? allocated() : 0;
        long start = System.nanoTime();
        for (int i = 0; i < count; i++) index.markPlaced(keys[i]);
        long marked = System.nanoTime();
        if (check) helper.assertTrue(index.size() == sections + count && index.reliable(), "Missing placement");
        long clearing = System.nanoTime();
        for (int i = 0; i < count; i++) index.clear(keys[i]);
        long end = System.nanoTime();
        if (check) helper.assertTrue(index.size() == sections && index.sectionCount() == sections, "Wrong cleanup");
        if (!measure) {
            index.close();
            helper.succeed();
            return;
        }
        long allocated = allocated() - bytes;
        helper.runAfterDelay(1, () -> {
            // Minecraft stores the completed tick under its own tick number, after the callback.
            var times = server.getTickTimesNanos();
            long elapsed = times[Math.floorMod(tick, times.length)];
            helper.assertTrue(server.getTickCount() == tick + 1 && elapsed >= end - start, "Invalid tick sample");
            if (sample % PERIOD >= WARMUP) {
                csv.append(tick).append(',').append(count).append(',').append(elapsed).append(',')
                        .append(marked - start).append(',').append(end - clearing).append(',')
                        .append(progress.status().pendingOperations()).append(',').append(gcMillis() - gc)
                        .append(',').append(allocated).append('\n');
            }
            step(sample + 1);
        });
    }

    private long gcMillis() {
        long total = 0;
        for (var gc : collectors) total += Math.max(0, gc.getCollectionTime());
        return total;
    }

    private long allocated() {
        return threads instanceof com.sun.management.ThreadMXBean stats && stats.isThreadAllocatedMemoryEnabled()
                ? stats.getCurrentThreadAllocatedBytes() : 0;
    }
}
