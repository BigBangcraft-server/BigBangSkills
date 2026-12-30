package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * BigBangCobbleEvents 0.1.0 runs its own journal outside BigBangEventos sessions.
 * This narrowly versioned, read-only veto uses the provider's own distance check.
 * Keep handles only. Reload, join, leave and cancellation can all replace live state.
 */
final class CobbleEventsBoundary {
    private final Field events, server, faulted, journal, players, profile;
    private final Method active, points, near;

    static CobbleEventsBoundary open(String version, ClassLoader loader, Class<?> entity)
            throws ReflectiveOperationException {
        if (!"0.1.0".equals(version.split("\\+", 2)[0])) {
            throw new NoSuchMethodException("BigBangCobbleEvents " + version);
        }
        String root = "br.com.bigbangcraft.cobbleevents.";
        return new CobbleEventsBoundary(Class.forName(root + "CobbleEventsMod", false, loader),
                entity, Class.forName(root + "EventConfig$Point", false, loader));
    }

    CobbleEventsBoundary(Class<?> entry, Class<?> entity, Class<?> point) throws ReflectiveOperationException {
        events = read(entry.getDeclaredField("events"));
        var world = events.getType();
        server = read(world.getDeclaredField("server"));
        faulted = read(world.getDeclaredField("faulted"));
        journal = read(world.getDeclaredField("journal"));
        active = read(journal.getType().getDeclaredMethod("active"));
        var run = active.getReturnType();
        players = read(run.getDeclaredField("players"));
        profile = read(run.getDeclaredField("profile"));
        points = read(profile.getType().getDeclaredMethod("points"));
        near = read(world.getDeclaredMethod("near", entity, profile.getType(), point));
    }

    private static <T extends AccessibleObject> T read(T member) throws IllegalAccessException {
        if (!member.trySetAccessible()) throw new IllegalAccessException(member.toString());
        return member;
    }

    boolean blocks(Object currentServer, Object entity, UUID player) throws ReflectiveOperationException {
        var world = events.get(null);
        if (world == null || currentServer == null || server.get(world) != currentServer || faulted.getBoolean(world)) {
            throw new IllegalStateException("Diário de eventos de mundo indisponível");
        }
        var run = active.invoke(journal.get(world));
        if (run == null) return false;
        if (player != null && ((Map<?, ?>) players.get(run)).containsKey(player)) return true;
        var config = profile.get(run);
        var centers = (List<?>) points.invoke(config);
        if (centers.isEmpty()) return true;
        for (var center : centers) {
            if ((boolean) near.invoke(null, entity, config, center)) return true;
        }
        return false;
    }
}
