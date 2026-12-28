import com.bigbangcraft.bigbangskills.common.antiexploit.BlockKey;
import com.bigbangcraft.bigbangskills.common.antiexploit.BlockProvenanceService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;

/** Run through tools/provenance.sh, which instruments a disposable copy of the index. */
public class ProvenanceProbe {
    private static final UUID WORLD = new UUID(0, 7);
    private static final int SECTIONS = 5000;
    private static final int CAPACITY = 200_000;
    private static final BlockKey[] BURST = new BlockKey[100];

    private static BlockKey seed(int i) {
        return new BlockKey(WORLD, i * 16 + 1, 79, 15);
    }

    private static void verify(BlockProvenanceService index, boolean marked) {
        if (!index.reliable() || index.size() != SECTIONS + (marked ? BURST.length : 0)
                || index.sectionCount() != SECTIONS) throw new AssertionError("Wrong index");
        for (int i = 0; i < SECTIONS; i++) {
            if (!index.wasPlaced(seed(i))) throw new AssertionError("Missing seed " + i);
        }
        for (var key : BURST) {
            if (index.wasPlaced(key) != marked) throw new AssertionError("Wrong mark " + key);
        }
    }

    private static void restart(Path file, boolean marked) {
        try (var index = new BlockProvenanceService(CAPACITY, file)) {
            index.loadAsync().toCompletableFuture().join();
            verify(index, marked);
        }
    }

    public static void main(String[] args) throws Exception {
        for (int i = 0; i < BURST.length; i++) BURST[i] = new BlockKey(WORLD, i * 16 + 2, 79, i % 16);
        System.out.println("mode,run,mark_ns,lock_ns,wait_ns,flush_ns,copies,caller_copy_ns,writer_copy_ns,file_bytes");
        run(null);
        run(Path.of(args[0], "index.dat"));
    }

    private static void run(Path file) throws Exception {
        try (var index = new BlockProvenanceService(CAPACITY, file)) {
            for (int i = 0; i < SECTIONS; i++) index.markPlaced(seed(i));
            index.loadAsync().toCompletableFuture().join();
            index.flushAsync().toCompletableFuture().join();
            verify(index, false);
            for (int i = -5; i < 31; i++) {
                index.resetProbe();
                long start = System.nanoTime();
                for (var key : BURST) index.markPlaced(key);
                long marked = System.nanoTime();
                index.flushAsync().toCompletableFuture().join();
                long flushed = System.nanoTime();
                verify(index, true);
                if (file != null && i == 30) restart(file, true);
                if (i >= 0) System.out.printf("%s,%d,%d,%d,%d,%d,%d,%d,%d,%d%n",
                        file == null ? "memory" : "disk", i + 1, marked - start, index.lockNs,
                        index.waitNs, flushed - marked, index.copies, index.callerNs, index.writerNs,
                        file == null ? 0 : Files.size(file));
                for (var key : BURST) index.clear(key);
                index.flushAsync().toCompletableFuture().join();
                verify(index, false);
            }
            index.shutdown(Duration.ofSeconds(10)).toCompletableFuture().join();
        }
        if (file != null) restart(file, false);
    }
}
