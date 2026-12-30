package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.util.IdentityHashMap;
import java.util.Map;

/** Capture and battle callbacks may arrive in either order. Only pair the exact live battle. */
final class CaptureJoin<B, A> {
    private record Pending<A>(A attempt, boolean ended, int tick) {}
    private final Map<B, Pending<A>> pending = new IdentityHashMap<>();

    A captured(B battle, A attempt, int tick) {
        var before = pending.putIfAbsent(battle, new Pending<>(attempt, false, tick));
        if (before == null || !before.ended()) return null;
        pending.remove(battle);
        return tick - before.tick() <= 300 ? attempt : null;
    }

    A ended(B battle, boolean success, int tick) {
        var before = pending.remove(battle);
        if (!success) return null;
        if (before == null) pending.put(battle, new Pending<>(null, true, tick));
        return before != null && tick - before.tick() <= 300 ? before.attempt() : null;
    }

    void expire(int tick) {
        pending.values().removeIf(entry -> tick - entry.tick() > 300);
    }

    void clear() { pending.clear(); }
}
