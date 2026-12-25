package com.bigbangcraft.bigbangskills.platform;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Read the running Essentials 1625 region index. Any unrecognized state suspends gameplay. */
final class EssentialsSpawn {
    private final Field active, dirty, ftb;
    private final Method running, indexRules, indexWorlds, ruleId, ruleTeam, ruleDimension;
    private final Object manager;

    EssentialsSpawn(ClassLoader loader) throws ReflectiveOperationException {
        var regions = Class.forName("com.pedrodalben.bigbangessentials.fabric.regions.Regions", false, loader);
        var index = Class.forName("com.pedrodalben.bigbangessentials.fabric.regions.Index", false, loader);
        var rule = Class.forName("com.pedrodalben.bigbangessentials.fabric.regions.Selection", false, loader);
        var modules = Class.forName("com.pedrodalben.bigbangessentials.core.ModuleManager", false, loader);
        active = regions.getDeclaredField("active");
        if (!java.lang.reflect.Modifier.isStatic(active.getModifiers()) || active.getType() != index || !active.trySetAccessible())
            throw new NoSuchFieldException("Unsupported Essentials regions index");
        dirty = regions.getDeclaredField("dirty");
        ftb = regions.getDeclaredField("ftb");
        if (!dirty.trySetAccessible() || !ftb.trySetAccessible()
                || dirty.getType() != boolean.class || ftb.getType() != boolean.class)
            throw new NoSuchFieldException("Unsupported Essentials region readiness");
        indexRules = index.getDeclaredMethod("rules");
        indexWorlds = index.getDeclaredMethod("byWorld");
        ruleId = rule.getDeclaredMethod("id");
        ruleTeam = rule.getDeclaredMethod("team");
        ruleDimension = rule.getDeclaredMethod("dimension");
        for (var method : List.of(indexRules, indexWorlds, ruleId, ruleTeam, ruleDimension))
            if (!method.trySetAccessible()) throw new IllegalAccessException("Essentials region access");
        running = modules.getMethod("isRunning", String.class);
        manager = Objects.requireNonNull(modules.getMethod("getInstance").invoke(null));
    }

    boolean protects(Object dimension, int x, int z) throws ReflectiveOperationException {
        if (dirty.getBoolean(null) || !ftb.getBoolean(null))
            throw new IllegalStateException("Essentials claim update pending");
        if (!Boolean.TRUE.equals(running.invoke(manager, "regions"))) throw new IllegalStateException("Regions unavailable");
        var index = Objects.requireNonNull(active.get(null));
        var rules = (List<?>) indexRules.invoke(index);
        // Overlap can hide a lower-priority protected rule. This snapshot has exactly one spawn rule.
        if (rules.size() != 1) throw new IllegalStateException("Unsupported Essentials region configuration");
        var spawn = rules.getFirst();
        if (!"spawn".equals(ruleId.invoke(spawn)) || ruleTeam.invoke(spawn) == null)
            throw new IllegalStateException("Unsupported Essentials spawn rule");
        var spawnDim = Objects.requireNonNull(ruleDimension.invoke(spawn));
        var worlds = (Map<?, ?>) indexWorlds.invoke(index);
        var chunks = (Map<?, ?>) Objects.requireNonNull(worlds.get(spawnDim), "Spawn index unavailable");
        if (chunks.isEmpty()) throw new IllegalStateException("Spawn chunks unavailable");
        if (!spawnDim.equals(dimension)) return false;
        long key = (x >> 4 & 0xffffffffL) | ((z >> 4 & 0xffffffffL) << 32);
        return chunks.containsKey(key);
    }
}
