package com.bigbangcraft.bigbangskills.fabric.pokemon;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Optional, read-only connection to Big Bang Instances API 1. */
final class InstanceActivity {
    private static final String API = "br.com.bigbangcraft.instances.api.";
    private final Method service;
    private final Method sessionOf;
    private final Method sessions;
    private final Method observers;
    private final Method settings;
    private final Method dimension;
    private final Method bounds;

    InstanceActivity(ClassLoader loader) throws ReflectiveOperationException {
        var entry = Class.forName(API + "BigBangInstances", false, loader);
        if (entry.getField("API_MAJOR").getInt(null) != 1) {
            throw new NoSuchMethodException("Unsupported Big Bang Instances API major");
        }
        var serviceType = Class.forName(API + "InstanceService", false, loader);
        var viewType = Class.forName(API + "SessionView", false, loader);
        var settingsType = Class.forName(API + "SessionSettings", false, loader);

        service = ActivityProbe.publicStatic(loader, entry.getName(), "service", serviceType, MinecraftServer.class);
        sessionOf = serviceType.getMethod("sessionOf", Entity.class);
        sessions = serviceType.getMethod("sessions");
        observers = viewType.getMethod("observers");
        settings = viewType.getMethod("settings");
        dimension = settingsType.getMethod("dimension");
        bounds = settingsType.getMethod("bounds");
    }

    boolean protects(ServerPlayer player) throws ReflectiveOperationException {
        Object current = service.invoke(null, player.getServer());
        if (((Optional<?>) sessionOf.invoke(current, player)).isPresent()) return true;
        for (var session : (List<?>) sessions.invoke(current)) {
            if (((Set<?>) observers.invoke(session)).contains(player.getUUID())) return true;
            Object area = settings.invoke(session);
            var level = (ResourceKey<?>) dimension.invoke(area);
            if (player.level().dimension().equals(level) && ((AABB) bounds.invoke(area)).intersects(player.getBoundingBox())) {
                return true;
            }
        }
        return false;
    }
}
