package com.bigbangcraft.bigbangskills.fabric.pokemon;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/** Active events without a stable perimeter still veto the whole field. */
final class EventBoundary {
    private EventBoundary() {}

    static boolean blocks(Object api, UUID player, String dimension, double x, double y, double z)
            throws ReflectiveOperationException {
        Class<?> type = api.getClass();
        if (player != null && ((Optional<?>) type.getMethod("getSessionByPlayer", UUID.class)
                .invoke(api, player)).isPresent()) return true;
        var active = type.getMethod("getActiveSession", String.class);
        for (Object definition : (Collection<?>) type.getMethod("getEvents").invoke(api)) {
            Class<?> def = definition.getClass();
            var session = (Optional<?>) active.invoke(api, def.getMethod("id").invoke(definition));
            if (session.isEmpty()) continue;
            Object live = session.get();
            Class<?> cls = live.getClass();
            if (player != null && ((boolean) cls.getMethod("hasParticipant", UUID.class).invoke(live, player)
                    || (boolean) cls.getMethod("hasSpectator", UUID.class).invoke(live, player))) return true;
            if (!def.getMethod("configurationVersion").invoke(definition)
                    .equals(cls.getMethod("configurationVersion").invoke(live))) return true;
            var bounds = (Optional<?>) def.getMethod("area").invoke(definition);
            if (bounds.isEmpty()) return true;
            Object area = bounds.get();
            Object host = def.getMethod("serverId").invoke(definition);
            if (!host.equals(area.getClass().getMethod("serverId").invoke(area))) return true;
            if ((boolean) area.getClass().getMethod("contains", String.class, String.class, double.class,
                    double.class, double.class).invoke(area, host, dimension, x, y, z)) return true;
        }
        return false;
    }
}
