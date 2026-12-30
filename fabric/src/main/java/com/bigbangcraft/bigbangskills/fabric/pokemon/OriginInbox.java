package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.util.UUID;
import java.util.WeakHashMap;

/** One handoff per loaded object, without retaining discarded or cancelled entities. */
final class OriginInbox<T> {
    record Marker(UUID pokemon, String source) {}

    private final WeakHashMap<T, Marker> pending = new WeakHashMap<>();
    private boolean closed;

    synchronized void record(T entity, UUID pokemon, String source) {
        if (!closed) pending.put(entity, new Marker(pokemon, source));
    }

    synchronized Marker take(T entity) {
        return pending.remove(entity);
    }

    synchronized void close() {
        closed = true;
        pending.clear();
    }
}
