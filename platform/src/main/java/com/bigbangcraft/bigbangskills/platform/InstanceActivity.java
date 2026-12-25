package com.bigbangcraft.bigbangskills.platform;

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
public final class InstanceActivity {
    private static final String API = "br.com.bigbangcraft.instances.api.";
    private final Method service;
    private final Method sessionOf;
    private final Method sessions;
    private final Method observers;
    private final Method settings;
    private final Method dimension;
    private final Method bounds;

    public InstanceActivity(ClassLoader loader) throws ReflectiveOperationException {
        var entry = Class.forName(API + "BigBangInstances", false, loader);
        if (entry.getField("API_MAJOR").getInt(null) != 1) {
            throw new NoSuchMethodException("Unsupported Big Bang Instances API major");
        }
        var serviceType = Class.forName(API + "InstanceService", false, loader);
        var viewType = Class.forName(API + "SessionView", false, loader);
        var settingsType = Class.forName(API + "SessionSettings", false, loader);

        service = entry.getMethod("service", MinecraftServer.class);
        if (service.getReturnType() != serviceType || !java.lang.reflect.Modifier.isStatic(service.getModifiers()))
            throw new NoSuchMethodException("Invalid instance service");
        sessionOf = serviceType.getMethod("sessionOf", Entity.class);
        sessions = serviceType.getMethod("sessions");
        observers = viewType.getMethod("observers");
        settings = viewType.getMethod("settings");
        dimension = settingsType.getMethod("dimension");
        bounds = settingsType.getMethod("bounds");
    }

    public boolean protects(ServerPlayer player) throws ReflectiveOperationException {
        return protects(player.serverLevel(), player.blockPosition(), player);
    }

    boolean protects(net.minecraft.server.level.ServerLevel world, net.minecraft.core.BlockPos pos, Entity actor)
            throws ReflectiveOperationException {
        Object current = service.invoke(null, world.getServer());
        if (actor != null && ((Optional<?>) sessionOf.invoke(current, actor)).isPresent()) return true;
        for (var session : (List<?>) sessions.invoke(current)) {
            if (actor != null && ((Set<?>) observers.invoke(session)).contains(actor.getUUID())) return true;
            Object area = settings.invoke(session);
            var level = (ResourceKey<?>) dimension.invoke(area);
            if (world.dimension().equals(level) && ((AABB) bounds.invoke(area)).intersects(
                    actor == null ? new AABB(pos) : actor.getBoundingBox())) return true;
        }
        return false;
    }
}
