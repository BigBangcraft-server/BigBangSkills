package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

final class ActivityProbe {
    enum State { CLEAR, PROTECTED, UNKNOWN }
    record Result(String provider, State state, String coverage) {}

    @FunctionalInterface
    interface Check {
        boolean protectedNow() throws ReflectiveOperationException;
    }

    private ActivityProbe() {}

    /** Public Cobblemon spectator sets change during a battle. Never cache a negative result. */
    static final class Spectators<T> {
        private final java.util.Set<T> live = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
        void started(T battle) { live.add(battle); }
        void ended(T battle) { live.remove(battle); }
        void clear() { live.clear(); }
        boolean watching(java.util.UUID player, java.util.function.Predicate<T> ended,
                         java.util.function.Function<T, java.util.Set<java.util.UUID>> spectators) {
            for (T battle : live) {
                if (!ended.test(battle) && spectators.apply(battle).contains(player)) return true;
            }
            return false;
        }
    }

    // Exact public getters in TournamentPosition 1.1.0. A positive is a veto only.
    static boolean nearby(Object position, String dimension, double x, double y, double z, int radius,
                          boolean spectator) throws ReflectiveOperationException {
        if (position == null) return false;
        var type = position.getClass();
        var world = (String) type.getMethod("getDimension").invoke(position);
        if (world == null || world.isBlank() || radius <= 0) throw new IllegalArgumentException("Invalid arena");
        if (!dimension.equals(world)) return false;
        double dx = x - (double) type.getMethod("getX").invoke(position);
        double dy = y - (double) type.getMethod("getY").invoke(position);
        double dz = z - (double) type.getMethod("getZ").invoke(position);
        double squared = dx * dx + dy * dy + dz * dz;
        if (!Double.isFinite(squared)) throw new IllegalArgumentException("Invalid arena coordinates");
        // Match TournamentBattleService.isWithinSpectatorRange, not a fixed arena radius.
        double range = spectator ? Math.max(24D, 6D * radius) : radius;
        return squared <= range * range;
    }

    static Result verdict(String provider, String coverage, boolean authoritativeWhenFalse, Check... checks) {
        if (checks.length == 0) return new Result(provider, State.UNKNOWN, coverage);
        boolean missing = !authoritativeWhenFalse;
        for (var check : checks) {
            try {
                if (check.protectedNow()) return new Result(provider, State.PROTECTED, coverage);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
                missing = true;
            }
        }
        return new Result(provider, missing ? State.UNKNOWN : State.CLEAR, coverage);
    }

    static boolean allows(List<Result> results) {
        return results.stream().allMatch(result -> result.state() == State.CLEAR);
    }

    static Method publicStatic(ClassLoader loader, String className, String name, Class<?> result, Class<?>... parameters)
            throws ReflectiveOperationException {
        var owner = Class.forName(className, false, loader);
        var method = owner.getMethod(name, parameters);
        if (!Modifier.isStatic(method.getModifiers()) || method.getReturnType() != result) {
            throw new NoSuchMethodException(className + "." + name + " signature");
        }
        return method;
    }
}
