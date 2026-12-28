package com.bigbangcraft.bigbangskills.common.ability;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.CRC32C;

/** Single server writer. BBC2 frames contain one BBC1 snapshot followed by single-entry snapshots. */
final class CooldownFile {
    private static final int LEGACY = 0x42424331;
    private static final int JOURNAL = 0x42424332;
    private static final int LIMIT = 8 * 1024 * 1024;
    private static final int COMPACT_AFTER = 512 * 1024;
    private final Path file;
    private long length;
    private long snapshotLength;

    CooldownFile(Path file) { this.file = file.toAbsolutePath(); }

    void restore(Map<UUID, Map<String, Instant>> states, Instant now) throws IOException {
        read(states, now, true);
    }

    private void read(Map<UUID, Map<String, Instant>> states, Instant now, boolean migrate) throws IOException {
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return;
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > LIMIT)
            throw new IOException("Invalid cooldown file");
        var bytes = Files.readAllBytes(file);
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            int format = in.readInt();
            if (format == LEGACY) {
                readFrame(bytes, states, now);
                // Convert a validated legacy file once during startup, never on a partial read.
                if (migrate) compact(states, now);
                return;
            }
            if (format != JOURNAL) throw new IOException("Unknown cooldown format");
            do {
                int size = in.readInt();
                if (size < 8 || size > in.available()) throw new IOException("Truncated cooldown frame");
                readFrame(in.readNBytes(size), states, now);
                if (snapshotLength == 0) snapshotLength = 8L + size;
            } while (in.available() > 0);
            length = bytes.length;
        }
    }

    private static void readFrame(byte[] bytes, Map<UUID, Map<String, Instant>> states, Instant now) throws IOException {
        if (bytes.length < 8) throw new IOException("Truncated cooldown snapshot");
        var crc = new CRC32C();
        crc.update(bytes, 0, bytes.length - 4);
        if ((int) crc.getValue() != ByteBuffer.wrap(bytes).getInt(bytes.length - 4))
            throw new IOException("Invalid cooldown checksum");
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes, 0, bytes.length - 4))) {
            if (in.readInt() != LEGACY) throw new IOException("Unknown cooldown snapshot");
            while (in.available() > 0) {
                var player = new UUID(in.readLong(), in.readLong());
                var id = in.readUTF();
                var deadline = Instant.ofEpochSecond(in.readLong(), in.readInt());
                if (deadline.isAfter(now)) states.computeIfAbsent(player, ignored -> new ConcurrentHashMap<>())
                        .merge(id, deadline, (a, b) -> a.isAfter(b) ? a : b);
            }
        }
    }

    private static byte[] snapshot(Map<UUID, Map<String, Instant>> states, Instant now) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeInt(LEGACY);
            for (var player : states.entrySet()) {
                for (var entry : player.getValue().entrySet()) {
                    var deadline = entry.getValue();
                    if (!deadline.isAfter(now)) continue;
                    out.writeLong(player.getKey().getMostSignificantBits());
                    out.writeLong(player.getKey().getLeastSignificantBits());
                    out.writeUTF(entry.getKey());
                    out.writeLong(deadline.getEpochSecond());
                    out.writeInt(deadline.getNano());
                    if (bytes.size() > LIMIT - 4) throw new IOException("Cooldown file limit exceeded");
                }
            }
            var crc = new CRC32C();
            crc.update(bytes.toByteArray());
            out.writeInt((int) crc.getValue());
        }
        return bytes.toByteArray();
    }

    void append(UUID player, String id, Instant deadline, Map<UUID, Map<String, Instant>> states, Instant now) throws IOException {
        if (length == 0 || length >= LIMIT - 65536) {
            compact(states, now);
            return;
        }
        var entry = snapshot(Map.of(player, Map.of(id, deadline)), now);
        if (length + 4 + entry.length > LIMIT) {
            compact(states, now);
            return;
        }
        var buffer = ByteBuffer.allocate(4 + entry.length).putInt(entry.length).put(entry).flip();
        try (var channel = FileChannel.open(file, StandardOpenOption.WRITE, StandardOpenOption.APPEND, LinkOption.NOFOLLOW_LINKS)) {
            if (channel.size() != length) throw new IOException("Cooldown file changed on disk");
            while (buffer.hasRemaining()) channel.write(buffer);
            channel.force(true);
            length += 4L + entry.length;
        }
    }

    void maintain(Map<UUID, Map<String, Instant>> states, Instant now) throws IOException {
        if (length - snapshotLength >= COMPACT_AFTER) compact(states, now);
    }

    private void compact(Map<UUID, Map<String, Instant>> states, Instant now) throws IOException {
        var bytes = snapshot(states, now);
        if (bytes.length + 8 > LIMIT) throw new IOException("Cooldown snapshot limit exceeded");
        var buffer = ByteBuffer.allocate(bytes.length + 8).putInt(JOURNAL).putInt(bytes.length).put(bytes).flip();
        replace(file, buffer);
        snapshotLength = length = bytes.length + 8L;
    }

    void exportLegacy(Path target, Instant now) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Missing cooldown journal");
        if (!Files.notExists(target, LinkOption.NOFOLLOW_LINKS)) throw new FileAlreadyExistsException(target.toString());
        var states = new HashMap<UUID, Map<String, Instant>>();
        read(states, now, false);
        replace(target.toAbsolutePath(), ByteBuffer.wrap(snapshot(states, now)));
    }

    private static void replace(Path file, ByteBuffer buffer) throws IOException {
        var parent = file.getParent();
        Files.createDirectories(parent);
        var temp = Files.createTempFile(parent, "bbs-cooldown-", ".tmp");
        try {
            try (var channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            try (var directory = FileChannel.open(parent, StandardOpenOption.READ)) {
                directory.force(true);
            } catch (UnsupportedOperationException | AccessDeniedException unsupported) {
                // Some platforms cannot open directories. Atomic replacement still precedes activation.
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
