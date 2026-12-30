package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.bigbangcraft.bigbangskills.platform.InstanceActivity;
import com.bigbangcraft.bigbangskills.platform.ClassicGate;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.bigbangcraft.bigbangskills.fabric.pokemon.ActivityProbe.State.UNKNOWN;

/** Optional read-only calls. A partial API can veto, but cannot grant a field permit. */
final class ActivityContexts {
    private static final Set<String> BASE = Set.of("java", "minecraft", "fabricloader", "fabric-api",
            "fabric-language-kotlin", "cobblemon", "bigbangskills");
    static final Set<String> ACTIVITY_MODS = Set.of("bigbang_instances", "bigbangsafari", "bigbangdungeon",
            "bigbanggyms", "bigbang_tournaments", "cobblemonraiddens", "rctapi", "rctmod", "bigminecraftaddons");
    private static final String SAFARI = "com.bigbangcraft.safari.BigBangSafari";
    private static final String GYMS = "com.bigbangcraft.gyms.Hooks";
    private static final String RCT = "com.gitlab.srcmc.rctapi.api.battle.BattleState";
    private static final String RAID = "com.necro.raid.dens.common.raids.helpers.RaidJoinHelper";
    private static final String TOURNAMENT = "com.bigbang_tournaments.service.";
    private final Map<String, String> installed;
    private final Map<String, Probe> probes = new LinkedHashMap<>();
    private final ClassLoader loader = ActivityContexts.class.getClassLoader();
    private final Class<?> battleClass;
    private final boolean pack;
    private final Set<String> warned = new java.util.HashSet<>();
    private InstanceActivity instances;
    private CobbleEventsBoundary cobbleEvents;

    private interface Probe {
        ActivityProbe.Result check(ServerPlayer player, Object battle);
    }

    ActivityContexts(Class<?> battleClass, boolean pack) {
        this.pack = pack;
        this.battleClass = battleClass;
        var roots = new java.util.TreeMap<String, String>();
        for (var mod : FabricLoader.getInstance().getAllMods()) {
            var root = (ACTIVITY_MODS.contains(mod.getMetadata().getId()) ? mod : top(mod)).getMetadata();
            if (!BASE.contains(root.getId())) roots.put(root.getId(), root.getVersion().getFriendlyString());
        }
        installed = java.util.Collections.unmodifiableMap(roots);
        install();
    }

    private static ModContainer top(ModContainer mod) {
        while (mod.getContainingMod().isPresent()) mod = mod.getContainingMod().orElseThrow();
        return mod;
    }

    List<ActivityProbe.Result> inspect(ServerPlayer player, Object battle) {
        return inspect(player, battle, null);
    }

    List<ActivityProbe.Result> inspect(ServerPlayer player, Object battle, Object wild) {
        var server = player.getServer();
        if (server == null || !server.isSameThread() || server.getPlayerList().getPlayer(player.getUUID()) != player) {
            return List.of(new ActivityProbe.Result("servidor", UNKNOWN, "consulta fora da sessão válida"));
        }
        List<ActivityProbe.Result> results = new ArrayList<>();
        if (player.isSpectator()) results.add(new ActivityProbe.Result("minecraft",
                ActivityProbe.State.PROTECTED, "modo espectador"));
        if (pack) {
            // A field permit always requires current player, area and session checks.
            boolean allowed = wild == null ? ClassicGate.allows(player) : ClassicGate.allowsWildParticipant(player, wild);
            results.add(new ActivityProbe.Result("BigMon", allowed ? ActivityProbe.State.CLEAR : UNKNOWN, "gate clássico"));
            results.add(ActivityProbe.verdict("bigbangeventos", "sessões e áreas", true,
                    () -> eventActive(player)));
            if (installed.containsKey("bigbangcobbleevents")) {
                results.add(ActivityProbe.verdict("bigbangcobbleevents", "inscritos e pontos da ocorrência", true,
                        () -> worldEventActive(player)));
            }
            String tower = "battle.tower.battle.BattleTowerManager";
            results.add(ActivityProbe.verdict("tower", "sessão e chefe", true,
                    () -> call(tower, "hasActiveSession", new Class<?>[]{UUID.class}, player.getUUID()),
                    () -> call(tower, "isPlayerInActiveBossEncounter", new Class<?>[]{UUID.class}, player.getUUID())));
            results.add(ActivityProbe.verdict("battle", "somente PvW natural sem RCT", true,
                    () -> battle != null && battle != wild,
                    () -> wild != null && rctBattle(wild)));
            for (var result : results) {
                if (result.state() == UNKNOWN && !result.provider().equals("BigMon") && warned.add(result.provider()))
                    org.slf4j.LoggerFactory.getLogger(ActivityContexts.class)
                            .warn("BigMon field veto unavailable: {} ({})", result.provider(), result.coverage());
            }
            return List.copyOf(results);
        }
        installed.forEach((id, version) -> {
            if (ClassicGate.researchProvider(id, version)) {
                // The classic gate rechecks every covered provider and the player's current position.
                // A negative or failed gate is never promoted to a permit.
                var state = ClassicGate.allows(player) ? ActivityProbe.State.CLEAR : UNKNOWN;
                results.add(new ActivityProbe.Result(id, state, "política clássica verificada"));
            } else {
                var probe = probes.get(id);
                results.add(probe == null ? new ActivityProbe.Result(id, UNKNOWN, "complemento sem cobertura")
                        : probe.check(player, battle));
            }
        });
        return List.copyOf(results);
    }

    private void install() {
        String instanceCoverage = "membros, observadores e perímetro de sessão; outros modos ainda dependem do provedor";
        add("bigbang_instances", "1.0.0", instanceCoverage, (p, b) ->
                ActivityProbe.verdict("bigbang_instances", instanceCoverage, false, () -> {
                    if (instances == null) instances = new InstanceActivity(loader);
                    return instances.protects(p);
                }));
        add("bigbangsafari", "0.1.0", "participação/perímetro via restrict; prontidão e alvo externos sem prova", (p, b) ->
                ActivityProbe.verdict("bigbangsafari", "perímetro/participação; falta prontidão e escopo do alvo", false,
                        () -> call(SAFARI, "restrict", new Class<?>[]{Player.class}, p)));
        add("bigbangdungeon", "1.6.3", "participação/recuperação; falta perímetro e visitantes", (p, b) ->
                ActivityProbe.verdict("bigbangdungeon", "participação/recuperação; falta perímetro e visitantes", false,
                        () -> call("com.bigbangcraft.dungeon.DungeonApi", "isInExpedition", new Class<?>[]{UUID.class}, p.getUUID())));
        add("bigbanggyms", "0.4.0", "desafio/viagem; falta prontidão, fila e perímetro", (p, b) ->
                ActivityProbe.verdict("bigbanggyms", "desafio/viagem; falta prontidão, fila e perímetro", false,
                        () -> call(GYMS, "locked", new Class<?>[]{ServerPlayer.class}, p),
                        () -> call(GYMS, "blockedTravel", new Class<?>[]{ServerPlayer.class}, p)));
        add("bigbang_tournaments", "1.1.0", "arena, equipe e área de observação", (p, b) ->
                ActivityProbe.verdict("bigbang_tournaments", "partida, equipe ou área da arena/observação, saída não certificada", false,
                        () -> call(TOURNAMENT + "TournamentBattleService", "isPlayerInBattleSession",
                                new Class<?>[]{UUID.class}, p.getUUID()),
                        () -> call(TOURNAMENT + "TournamentStateService", "isPartyLockedForTournament",
                                new Class<?>[]{MinecraftServer.class, UUID.class}, p.getServer(), p.getUUID()),
                        () -> tournamentArea(p)));
        add("cobblemonraiddens", "0.14.7+1.21.1", "fila, participação e dimensão", (p, b) ->
                ActivityProbe.verdict("cobblemonraiddens", "fila, participação ou dimensão de raid, saída não certificada", false,
                        () -> call(RAID, "isInQueue", new Class<?>[]{Player.class}, p),
                        () -> call(RAID, "isParticipating", new Class<?>[]{Player.class, boolean.class}, p, false),
                        () -> p.level().dimension().equals(Class.forName("com.necro.raid.dens.common.dimensions.ModDimensions",
                                false, loader).getField("RAID_DIMENSION").get(null))));
        add("rctapi", "0.16.2-beta", "batalha RCT; sem prova de admissão fora da batalha", (p, b) ->
                ActivityProbe.verdict("rctapi", "batalha RCT; sem prova de admissão fora da batalha", false,
                        () -> b != null && rctBattle(b)));
        add("rctmod", "0.19.2-beta", "limite de nível não comprova contexto de batalha", (p, b) ->
                ActivityProbe.verdict("rctmod", "batalha RCT; clamp e admissão ainda sem prova", false,
                        () -> "0.16.2-beta".equals(installed.get("rctapi")) && b != null && rctBattle(b)));
        add("bigminecraftaddons", "0.4.3", "inventário temporário; falta cobertura de atividade", (p, b) ->
                ActivityProbe.verdict("bigminecraftaddons", "inventário temporário; falta cobertura de atividade", false,
                        () -> !call("com.pedrodalben.bigminecraftaddons.mission.Missions", "permanentInventoryAvailable",
                                new Class<?>[]{ServerPlayer.class}, p)));
    }

    private void add(String id, String version, String coverage, Probe probe) {
        // Additional exact builds expose the same negative signals. No proof of readiness or exit:
        // their probes return PROTECTED or UNKNOWN, never CLEAR.
        String compatibleVeto = switch (id) {
            case "bigbangsafari" -> "0.1.2";
            case "bigbanggyms" -> "0.5.5".equals(installed.get(id)) ? "0.5.5" : "0.5.4";
            case "bigbangdungeon" -> "1.7.4+pesca.1";
            case "bigminecraftaddons" -> "0.8.17+porto.3";
            case "cobblemonraiddens" -> "0.14.6+1.21.1";
            default -> "";
        };
        if (version.equals(installed.get(id)) || (!compatibleVeto.isEmpty() && compatibleVeto.equals(installed.get(id))))
            probes.put(id, probe);
        else if (installed.containsKey(id)) probes.put(id, (p, b) ->
                new ActivityProbe.Result(id, UNKNOWN, "versão fora da matriz; " + coverage));
    }

    // Resolve only public APIs. Unknown signatures are a veto, not a signal that an activity is idle.
    private final Map<String, Method> methods = new java.util.HashMap<>();

    private Method method(String owner, String name, Class<?> result, Class<?>[] params) throws ReflectiveOperationException {
        String key = owner + "#" + name;
        var found = methods.get(key);
        if (found == null) {
            found = ActivityProbe.publicStatic(loader, owner, name, result, params);
            methods.put(key, found);
        }
        return found;
    }

    private boolean call(String owner, String name, Class<?>[] params, Object... args) throws ReflectiveOperationException {
        return (boolean) method(owner, name, boolean.class, params).invoke(null, args);
    }

    private boolean tournamentArea(ServerPlayer player) throws ReflectiveOperationException {
        String model = "com.bigbang_tournaments.model.";
        String service = TOURNAMENT + "TournamentStateService";
        var params = new Class<?>[]{MinecraftServer.class};
        var state = method(service, "getState", Class.forName(model + "TournamentState", false, loader), params)
                .invoke(null, player.getServer());
        var config = method(service, "getConfig", Class.forName(model + "TournamentConfig", false, loader), params)
                .invoke(null, player.getServer());
        int radius = (int) config.getClass().getMethod("getArenaRadius").invoke(config);
        var arena = state.getClass().getMethod("getArena").invoke(state);
        var dimension = player.level().dimension().location().toString();
        for (var getter : List.of("getPos1", "getPos2", "getSpectator")) {
            var pos = arena.getClass().getMethod(getter).invoke(arena);
            if (ActivityProbe.nearby(pos, dimension, player.getX(), player.getY(), player.getZ(),
                    radius, getter.equals("getSpectator"))) return true;
        }
        return false;
    }

    boolean outsideEvents(Entity entity) {
        if (entity.getTags().contains("bigbangcobbleevents_owned")) return false;
        if (!pack) return true;
        try { return !eventActive(entity) && !worldEventActive(entity); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError error) { return false; }
    }

    private boolean worldEventActive(Entity entity) throws ReflectiveOperationException {
        String version = installed.get("bigbangcobbleevents");
        if (version == null) return false;
        if (cobbleEvents == null) cobbleEvents = CobbleEventsBoundary.open(version, loader, Entity.class);
        return cobbleEvents.blocks(entity.getServer(), entity, entity instanceof ServerPlayer ? entity.getUUID() : null);
    }

    private boolean eventActive(Entity entity) throws ReflectiveOperationException {
        var api = Class.forName("com.pedrodalben.bigbangeventos.BigBangEventos", false, loader)
                .getMethod("api").invoke(null);
        return EventBoundary.blocks(api, entity instanceof ServerPlayer ? entity.getUUID() : null,
                entity.level().dimension().location().toString(), entity.getX(), entity.getY(), entity.getZ());
    }

    private boolean rctBattle(Object battle) throws ReflectiveOperationException {
        Class<?> state = Class.forName(RCT, false, loader);
        return method(RCT, "findFirst", state, new Class<?>[]{battleClass}).invoke(null, battle) != null;
    }
}
