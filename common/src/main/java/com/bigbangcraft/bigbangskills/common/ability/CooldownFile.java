package com.bigbangcraft.bigbangskills.common.ability;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.CRC32C;

/** One world, one game server. Only successful activation attempts write, never the tick sweep. */
final class CooldownFile {
    private static final int MAGIC = 0x42424331;
    private static final int LIMIT = 8 * 1024 * 1024;
    private final Path file;

    CooldownFile(Path file) { this.file = file.toAbsolutePath(); }

    void restore(Map<UUID, Map<String, Instant>> states, Instant now) throws IOException {
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return;
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > LIMIT)
            throw new IOException("Invalid cooldown snapshot");
        var bytes = Files.readAllBytes(file);
        if (bytes.length < 8) throw new IOException("Truncated cooldown snapshot");
        var crc = new CRC32C();
        crc.update(bytes, 0, bytes.length - 4);
        if ((int) crc.getValue() != ByteBuffer.wrap(bytes).getInt(bytes.length - 4))
            throw new IOException("Invalid cooldown checksum");
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes, 0, bytes.length - 4))) {
            if (in.readInt() != MAGIC) throw new IOException("Unknown cooldown format");
            while (in.available() > 0) {
                var player = new UUID(in.readLong(), in.readLong());
                var id = in.readUTF();
                var deadline = Instant.ofEpochSecond(in.readLong(), in.readInt());
                if (deadline.isAfter(now)) states.computeIfAbsent(player, ignored -> new ConcurrentHashMap<>())
                        .merge(id, deadline, (a, b) -> a.isAfter(b) ? a : b);
            }
        }
    }

    void persist(Map<UUID, Map<String, Instant>> states, Instant now) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeInt(MAGIC);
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
        var parent = file.getParent();
        Files.createDirectories(parent);
        var temp = Files.createTempFile(parent, "bbs-cooldown-", ".tmp");
        try {
            try (var channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                var buffer = ByteBuffer.wrap(bytes.toByteArray());
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            try (var directory = FileChannel.open(parent, StandardOpenOption.READ)) {
                directory.force(true);
            } catch (UnsupportedOperationException | java.nio.file.AccessDeniedException unsupported) {
                // Some platforms cannot open directories. Atomic replacement still precedes activation.
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
