package com.bigbangcraft.bigbangskills.platform;

import com.bigbangcraft.bigbangskills.common.config.ClassicScope;
import com.bigbangcraft.bigbangskills.common.config.PilotAccess;
import com.bigbangcraft.bigbangskills.common.config.ResearchCoverage;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** One live server, no cached area verdicts. Missing or incompatible requested providers deny gameplay. */
public final class ClassicGate {
    private static final String TOUR = "com.bigbang_tournaments.service.TournamentStateService";
    private static final String RAID = "com.necro.raid.dens.common.raids.helpers.RaidJoinHelper";
    private static final String REGIONS = "com.bigbangcraft.regions.BigBangRegions";
    private static final System.Logger LOG = System.getLogger("BigBangSkills");
    private static volatile ClassicGate active;
    private static volatile PilotAccess access = PilotAccess.CLOSED;

    public static PilotAccess access() { return access; }
    public static boolean researchProvider(String id, String version) {
        var gate = active;
        return gate != null && ResearchCoverage.covers(id, version, gate.researchProviders);
    }
    private final MinecraftServer server;
    private final ClassicScope scope;
    private final Map<String,String> researchProviders;
    private final Map<String, Method> methods = new HashMap<>();
    private final boolean tournament, raid, safari, gym, dungeon, battle, temporaryInventory;
    private final Method portRestricted, permanentInventory;
    private final boolean needsPort;
    private final InstanceActivity instances;
    private final EssentialsSpawn essentialsSpawn;
    private final ProductionActivity productionActivity;
    private boolean warned;

    public static void start(MinecraftServer server, Path file, Function<String, String> version) {
        active = null;
        access = PilotAccess.CLOSED;
        try {
            boolean mandatory = ClassicGate.class.getResource("/bigbangskills-pilot.marker") != null
                    || String.valueOf(version.apply("bigbangskills")).endsWith("-pilot");
            access = PilotAccess.load(file.resolveSibling("pilot-players.txt"), mandatory);
            if (access.restricted()) LOG.log(System.Logger.Level.INFO, "Pilot roster size: " + access.players().size());

            active = new ClassicGate(server, ClassicScope.load(file), version);
        } catch (Exception | LinkageError e) {
            LOG.log(System.Logger.Level.ERROR, "Classic gameplay suspended. Check classic-protection.properties and providers.", e);
        }
    }

    public static void stop(MinecraftServer server) {
        if (active == null || active.server == server) {
            active = null;
            access = PilotAccess.CLOSED;
        }
    }

    private ClassicGate(MinecraftServer server, ClassicScope scope, Function<String, String> version)
            throws ReflectiveOperationException {
        this.server = server;
        this.scope = scope;
        var providers = Map.of("bigbang_tournaments", "1.1.0", "cobblemonraiddens", "0.14.7+1.21.1",
                "bigbangsafari", "0.1.0", "bigbanggyms", "0.4.0", "bigbangdungeon", "1.6.3",
                "bigbang_instances", "1.0.0", "rctapi", "0.16.2-beta", "rctmod", "0.19.2-beta",
                "bigminecraftaddons", "0.4.3", "bigbangregions", "1.2.0");
        var essentials = version.apply("bigbangessentials");
        if (essentials == null && scope.required().contains("bigbangessentials"))
            throw new IllegalStateException("Required Essentials is missing");
        if (essentials != null && !ResearchCoverage.supported("bigbangessentials", essentials))
            throw new IllegalStateException("Unsupported Essentials version");
        essentialsSpawn = essentials == null ? null : new EssentialsSpawn(getClass().getClassLoader());
        var known = new HashSet<>(providers.keySet());
        known.add("bigbangessentials");
        if (!known.containsAll(scope.required())) throw new IllegalArgumentException("Unknown required provider");
        var present = new HashSet<String>();
        providers.forEach((id, expected) -> {
            var actual = version.apply(id);
            boolean regions = id.equals("bigbangregions");
            if (regions && scope.regions().isEmpty() && !scope.required().contains(id)) return;
            if (actual == null && !scope.required().contains(id) && !regions) return;
            boolean verified = ResearchCoverage.supported(id, actual);
            if ((!expected.equals(actual) && !verified) || (regions && scope.regions().isEmpty()))
                throw new IllegalStateException("Check provider, version and scope: " + id + " " + actual);
            present.add(id);
        });
        var gymVersion = version.apply("bigbanggyms");
        needsPort = ResearchCoverage.atLeast(gymVersion, "0.5.6");
        portRestricted = needsPort ? playerCheck("com.bigbangcraft.gyms.Port", "restricted", "block skills") : null;
        productionActivity = new ProductionActivity(server, getClass().getClassLoader(),
                ResearchCoverage.supported("bigbangsafari", version.apply("bigbangsafari")),
                ResearchCoverage.supported("bigbanggyms", version.apply("bigbanggyms")),
                ResearchCoverage.supported("bigbangdungeon", version.apply("bigbangdungeon")),
                ResearchCoverage.atLeast(gymVersion, "0.5.5"));
        tournament = present.contains("bigbang_tournaments");
        raid = present.contains("cobblemonraiddens");
        safari = present.contains("bigbangsafari");
        gym = present.contains("bigbanggyms");
        dungeon = present.contains("bigbangdungeon");
        temporaryInventory = present.contains("bigminecraftaddons");
        permanentInventory = temporaryInventory ? playerCheck("com.pedrodalben.bigminecraftaddons.mission.Missions",
                "permanentInventoryAvailable", "player XP") : null;
        if (temporaryInventory && permanentInventory == null) present.remove("bigminecraftaddons");
        battle = present.contains("rctapi") || present.contains("rctmod");
        if (battle && !"1.8.4+1.21.1".equals(version.apply("cobblemon")))
            throw new IllegalStateException("Unsupported RCT battle provider");
        instances = present.contains("bigbang_instances") ? new InstanceActivity(getClass().getClassLoader()) : null;
        var coverage = new HashMap<String,String>();
        for (String id : ResearchCoverage.ids()) {
            String actual = version.apply(id);
            if (actual != null && (present.contains(id) || id.equals("bigbangessentials") && essentialsSpawn != null))
                coverage.put(id, actual);
        }
        researchProviders = Map.copyOf(coverage);
        LOG.log(System.Logger.Level.INFO, "Classic protection providers " + present + ", scope " + scope);
    }

    private Method playerCheck(String owner, String name, String affected) {
        try {
            var check = method(owner, name, ServerPlayer.class);
            if (check.getReturnType() != boolean.class || !java.lang.reflect.Modifier.isStatic(check.getModifiers()))
                throw new NoSuchMethodException(check.toString());
            return check;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            LOG.log(System.Logger.Level.ERROR, owner + "." + name + " unavailable, denying " + affected, failure);
            return null;
        }
    }

    public static boolean allows(Entity actor) {
        var gate = active;
        return gate != null && actor != null && actor.level() instanceof ServerLevel level
                && gate.clear(level, actor.blockPosition(), actor);
    }

    public static boolean allows(ServerPlayer actor, Entity target) {
        return allows(actor) && target != null && target.level() == actor.level() && allows(target);
    }

    public static boolean allows(ServerPlayer actor, Level world, BlockPos pos) {
        return allows(actor) && actor.level() == world && area(world, pos);
    }

    // Extra check after allows(). Gyms can deny an overworld break even in an otherwise
    // clear area. Check the live licence before charging for speed, not only after a break.
    public static boolean hasBuildingAccess(ServerPlayer player) {
        var gate = active;
        if (gate == null || !gate.server.isSameThread() || player.getServer() != gate.server) return false;
        if (!gate.needsPort || player.level().dimension() != Level.OVERWORLD) return true;
        if (gate.portRestricted == null) return false;
        try {
            return Boolean.FALSE.equals(gate.portRestricted.invoke(null, player));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            if (!gate.warned) LOG.log(System.Logger.Level.ERROR, "Cannot verify Port licence, denying block skills.", e);
            gate.warned = true;
            return false;
        }
    }

    public static boolean area(Level world, BlockPos pos) {
        var gate = active;
        return gate != null && world instanceof ServerLevel level && pos != null && gate.clear(level, pos, null);
    }

    public static boolean station(Level world, BlockPos pos, UUID id) {
        if (!(world instanceof ServerLevel level) || id == null || !level.getServer().isSameThread()) return false;
        return allows(level.getServer().getPlayerList().getPlayer(id), world, pos);
    }

    public static boolean damage(Entity target, DamageSource source) {
        var attacker = source.getEntity();
        var direct = source.getDirectEntity();
        return allows(target) && (attacker == null || (target.level() == attacker.level() && allows(attacker)))
                && (direct == null || direct == attacker || (target.level() == direct.level() && allows(direct)));
    }

    // The adapter supplies the exact single wild battle, never a general battle exemption.
    public static boolean allowsWildParticipant(ServerPlayer player, Object wild) {
        var gate = active;
        return gate != null && wild != null && player.level() instanceof ServerLevel level
                && gate.clear(level, player.blockPosition(), player, wild);
    }

    private boolean clear(ServerLevel level, BlockPos pos, Entity entity) {
        return clear(level, pos, entity, null);
    }

    private boolean clear(ServerLevel level, BlockPos pos, Entity entity, Object wild) {
        if (server != level.getServer() || !server.isSameThread()) return false;
        var dimension = level.dimension().location().toString();
        if (scope.dimensions().contains(dimension)) return false;
        try {
            if (entity instanceof ServerPlayer player) {
                if (!access.admits(player.getUUID()) || server.getPlayerList().getPlayer(player.getUUID()) != player || player.isSpectator()
                        || player.isCreative() || player.getClass() != ServerPlayer.class || inActivity(player, wild)) return false;
            }
            if (essentialsSpawn != null && essentialsSpawn.protects(level.dimension().location(), pos.getX(), pos.getZ())) return false;
            if (productionActivity.protects(level, pos, entity instanceof ServerPlayer p ? p : null)) return false;
            if (instances != null && instances.protects(level, pos, entity)) return false;
            if (raid && Objects.requireNonNull(Class.forName("com.necro.raid.dens.common.dimensions.ModDimensions")
                    .getField("RAID_DIMENSION").get(null)).equals(level.dimension())) return false;
            if (tournament && inArena(dimension, pos, entity)) return false;
            if (!scope.regions().isEmpty()) {
                // Use live region geometry, not only the winning claim at this position. An unknown ID is not clear.
                var cache = Objects.requireNonNull(method(REGIONS, "getRegionCache").invoke(null));
                var get = method("com.bigbangcraft.regions.cache.RegionCache", "get", String.class);
                var contains = method("com.bigbangcraft.regions.domain.Region", "contains",
                        String.class, int.class, int.class, int.class);
                for (var id : scope.regions()) {
                    var selected = Objects.requireNonNull(get.invoke(cache, id), "Unknown configured region " + id);
                    if ((boolean) contains.invoke(selected, dimension, pos.getX(), pos.getY(), pos.getZ())) return false;
                }
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            if (!warned) LOG.log(System.Logger.Level.ERROR, "Unknown classic activity, denying gameplay. Check providers.", e);
            warned = true;
            return false;
        }
    }

    private boolean inActivity(ServerPlayer player, Object wild) throws ReflectiveOperationException {
        var id = player.getUUID();
        if (tournament && (test("com.bigbang_tournaments.service.TournamentBattleService", "isPlayerInBattleSession",
                new Class<?>[]{UUID.class}, id) || test(TOUR, "isPartyLockedForTournament",
                new Class<?>[]{MinecraftServer.class, UUID.class}, server, id))) return true;
        if (raid && (test(RAID, "isInQueue", new Class<?>[]{Player.class}, player)
                || test(RAID, "isParticipating", new Class<?>[]{Player.class, boolean.class}, player, false))) return true;
        if (safari && test("com.bigbangcraft.safari.BigBangSafari", "restrict", new Class<?>[]{Player.class}, player)) return true;
        if (dungeon && test("com.bigbangcraft.dungeon.DungeonApi", "isInExpedition", new Class<?>[]{UUID.class}, id)) return true;
        if (gym) {
            String hooks = "com.bigbangcraft.gyms.Hooks";
            if (test(hooks, "locked", new Class<?>[]{ServerPlayer.class}, player)
                    || test(hooks, "blockedTravel", new Class<?>[]{ServerPlayer.class}, player)) return true;
        }
        if (temporaryInventory && (permanentInventory == null || !Boolean.TRUE.equals(permanentInventory.invoke(null, player))))
            return true;
        // Read-only RCT veto. No subscriptions, capture effects or Pokémon storage are opened here.
        if (battle) {
            var lookup = method("com.cobblemon.mod.common.battles.BattleRegistry", "getBattleByParticipatingPlayer", ServerPlayer.class);
            if (!lookup.getReturnType().getName().equals("com.cobblemon.mod.common.api.battles.model.PokemonBattle"))
                throw new NoSuchMethodException(lookup.toString());
            var current = lookup.invoke(null, player);
            if (current != null && current != wild) return true;
        }
        return false;
    }

    private boolean inArena(String dimension, BlockPos pos, Entity entity) throws ReflectiveOperationException {
        var state = method(TOUR, "getState", MinecraftServer.class).invoke(null, server);
        var config = method(TOUR, "getConfig", MinecraftServer.class).invoke(null, server);
        var arena = method(state.getClass().getName(), "getArena").invoke(state);
        int radius = (int) method(config.getClass().getName(), "getArenaRadius").invoke(config);
        if (scope.required().contains("bigbang_tournaments")
                && !(boolean) method(arena.getClass().getName(), "isComplete").invoke(arena))
            throw new IllegalStateException("Required tournament arena incomplete");
        if (radius <= 0) throw new IllegalArgumentException("Invalid tournament radius");
        for (var getter : List.of("getPos1", "getPos2", "getSpectator")) {
            var center = method(arena.getClass().getName(), getter).invoke(arena);
            if (ClassicScope.nearby(center, dimension, entity == null ? pos.getX() + .5 : entity.getX(),
                    entity == null ? pos.getY() + .5 : entity.getY(), entity == null ? pos.getZ() + .5 : entity.getZ(),
                    radius, getter.equals("getSpectator"))) return true;
        }
        return false;
    }

    private Method method(String owner, String name, Class<?>... params) throws ReflectiveOperationException {
        String key = owner + "#" + name;
        var found = methods.get(key);
        if (found == null) {
            found = Class.forName(owner, false, getClass().getClassLoader()).getMethod(name, params);
            methods.put(key, found);
        }
        return found;
    }

    private boolean test(String owner, String name, Class<?>[] params, Object... args) throws ReflectiveOperationException {
        var check = method(owner, name, params);
        if (check.getReturnType() != boolean.class) throw new NoSuchMethodException(check.toString());
        return (boolean) check.invoke(null, args);
    }
}
