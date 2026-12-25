package com.bigbangcraft.bigbangskills.common.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Immutable roster. The pilot artifact requires a file, even on first boot. */
public record PilotAccess(boolean restricted, Set<UUID> players) {
    public static final PilotAccess CLOSED = new PilotAccess(true, Set.of());

    public PilotAccess {
        players = Set.copyOf(players);
        if (players.size() > 4) throw new IllegalArgumentException("Pilot limit is four UUIDs");
    }

    public static PilotAccess load(Path file, boolean mandatory) throws IOException {
        if (!mandatory && Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
            return new PilotAccess(false, Set.of());
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 4096)
            throw new IOException("Missing or invalid pilot roster");
        var ids = new HashSet<UUID>();
        for (var line : Files.readAllLines(file)) {
            var text = line.strip();
            if (text.isEmpty() || text.startsWith("#")) continue;
            var id = UUID.fromString(text);
            if (!id.toString().equalsIgnoreCase(text) || id.equals(new UUID(0, 0)) || !ids.add(id))
                throw new IllegalArgumentException("Invalid or duplicate pilot UUID");
        }
        return new PilotAccess(true, ids);
    }

    public boolean admits(UUID id) {
        return id != null && (!restricted || players.contains(id));
    }
}
