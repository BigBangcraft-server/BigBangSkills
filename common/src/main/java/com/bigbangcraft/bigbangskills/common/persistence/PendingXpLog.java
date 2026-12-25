package com.bigbangcraft.bigbangskills.common.persistence;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService.PendingSave;
import java.io.*;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32C;

/**
 * Local redo for abrupt JVM exit. One writer per world. Writes reach the OS before
 * acceptance, not a power-loss barrier. JDBC and startup replay stay off the game thread.
 */
final class PendingXpLog {
    private static final int FORMAT = 0x42585031;
    private static final int MAX_FRAME = 32 * 1024;
    private static final int ROTATE = 512 * 1024;
    private static final long MAX_TOTAL = 64L * 1024 * 1024;
    private final Path directory;
    private final String partition;
    private final Map<UUID, Segment> pending = new HashMap<>();
    private long total;
    private final UUID session = UUID.randomUUID();
    private long sequence;
    private Segment current;
    private FileChannel writer;
    private boolean disabled;

    private static final class Segment {
        final Path file;
        int outstanding;
        int bytes;
        Segment(Path file) { this.file = file; }
    }

    PendingXpLog(Path directory, String partition) {
        this.directory = Objects.requireNonNull(directory);
        this.partition = Objects.requireNonNull(partition);
    }

    // Invoked by the runtime scheduler before schema readiness opens any profile.
    void recover(ProgressRepository repository) {
        try {
            // Never silently strand a checkpoint from the experimental shutdown-only build.
            var legacy = directory.resolveSibling("bigbangskills-pending-xp.dat");
            if (!Files.notExists(legacy, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Drain legacy bigbangskills-pending-xp.dat with its original build before startup");
            }
            Files.createDirectories(directory);
            List<Path> paths;
            try (var files = Files.list(directory)) {
                paths = files.filter(p -> p.getFileName().toString().endsWith(".bbxp")).sorted().toList();
            }
            for (var path : paths) {
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) < 8
                        || Files.size(path) > ROTATE + MAX_FRAME + 8)
                    throw new IOException("Invalid XP segment " + path.getFileName());
                var events = decode(Files.readAllBytes(path));
                for (var event : events) {
                    try {
                        event.persist(repository).toCompletableFuture().join();
                    } catch (java.util.concurrent.CompletionException failure) {
                        throw new IOException("Unconfirmed recovered XP event " + event.eventId(), failure);
                    }
                }
                Files.delete(path);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("XP recovery incomplete: " + failure.getMessage(), failure);
        }
    }

    private List<PendingSave> decode(byte[] bytes) throws IOException {
        var events = new ArrayList<PendingSave>();
        try (var input = new DataInputStream(new ByteArrayInputStream(bytes))) {
            while (input.available() > 0) {
                int length = input.readInt();
                int checksum = input.readInt();
                if (length <= 0 || length > MAX_FRAME || length > input.available()) throw new IOException("Truncated XP frame");
                var data = input.readNBytes(length);
                var crc = new CRC32C();
                crc.update(data);
                if ((int) crc.getValue() != checksum) throw new IOException("Invalid XP frame checksum");
                try (var in = new DataInputStream(new ByteArrayInputStream(data))) {
                    if (in.readInt() != FORMAT || !partition.equals(in.readUTF())) throw new IOException("XP partition or format mismatch");
                    int count = in.readUnsignedByte();
                    if (count < 1 || count > 2) throw new IOException("Invalid XP action size");
                    for (int i = 0; i < count; i++) {
                        events.add(new PendingSave(new UUID(in.readLong(), in.readLong()), new UUID(in.readLong(), in.readLong()),
                                SkillId.parse(in.readUTF()), new ProgressionScope(ProgressionScope.Type.valueOf(in.readUTF()), in.readUTF()),
                                new BigDecimal(in.readUTF()), XpSource.valueOf(in.readUTF()), in.readUTF()));
                    }
                    if (in.available() != 0) throw new IOException("Trailing data in XP frame");
                }
            }
        }
        return events;
    }

    private ByteBuffer encode(List<PendingSave> events) throws IOException {
        if (events.isEmpty() || events.size() > 2) throw new IOException("Invalid XP action size");
        var bytes = new ByteArrayOutputStream(256);
        try (var out = new DataOutputStream(bytes)) {
            out.writeInt(FORMAT);
            out.writeUTF(partition);
            out.writeByte(events.size());
            for (var event : events) {
                out.writeLong(event.eventId().getMostSignificantBits());
                out.writeLong(event.eventId().getLeastSignificantBits());
                out.writeLong(event.playerId().getMostSignificantBits());
                out.writeLong(event.playerId().getLeastSignificantBits());
                out.writeUTF(event.skillId().toString());
                out.writeUTF(event.scope().type().name());
                out.writeUTF(event.scope().id());
                out.writeUTF(event.amount().toString());
                out.writeUTF(event.source().name());
                out.writeUTF(event.reason());
            }
        }
        if (bytes.size() > MAX_FRAME) throw new IOException("XP frame too large");
        var data = bytes.toByteArray();
        var crc = new CRC32C();
        crc.update(data);
        return ByteBuffer.allocate(data.length + 8).putInt(data.length).putInt((int) crc.getValue()).put(data).flip();
    }

    synchronized boolean append(List<PendingSave> events) {
        if (disabled) return false;
        try {
            var frame = encode(events);
            int size = frame.remaining();
            if (total + size > MAX_TOTAL) throw new IOException("XP recovery storage full");
            if (current == null || current.bytes >= ROTATE) {
                seal();
                var path = directory.resolve(String.format(Locale.ROOT, "%016x-%s.bbxp", sequence++, session));
                writer = FileChannel.open(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                current = new Segment(path);
            }
            while (frame.hasRemaining()) writer.write(frame);
            current.bytes += size;
            total += size;
            current.outstanding += events.size();
            for (var event : events) pending.put(event.eventId(), current);
            return true;
        } catch (IOException | RuntimeException failure) {
            disabled = true;
            System.getLogger(getClass().getName()).log(System.Logger.Level.ERROR,
                    "Cannot append XP. New awards suspended pending recovery.", failure);
            return false;
        }
    }

    synchronized void acknowledge(List<PendingSave> events) {
        for (var event : events) {
            var segment = pending.remove(event.eventId());
            if (segment == null || --segment.outstanding != 0) continue;
            try {
                if (current == segment) seal();
                Files.delete(segment.file);
                total -= segment.bytes;
            } catch (IOException failure) {
                // Confirmed entries are safe to replay by their original event IDs.
                System.getLogger(getClass().getName()).log(System.Logger.Level.WARNING, "XP segment retained", failure);
            }
        }
    }

    private void seal() throws IOException {
        if (writer != null) writer.close();
        writer = null;
        current = null;
    }

    synchronized void close() {
        disabled = true;
        try {
            try { seal(); }
            finally {
                // Include rotated, unacknowledged segments. No second checkpoint or fresh event IDs.
                for (var segment : new HashSet<>(pending.values())) {
                    try (var file = FileChannel.open(segment.file, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                        file.force(true);
                    }
                }
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
