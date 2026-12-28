#!/usr/bin/env python3
"""Compile the production gate with the verified tournament models and minimal server/provider doubles."""
from pathlib import Path
from tempfile import TemporaryDirectory
import hashlib
import subprocess
import sys

bounds = Path(sys.argv[2]).resolve()
if hashlib.sha256(bounds.read_bytes()).hexdigest() != "47997b25a20876bae2bd8917a99d7f6896db5d8bffc0a2dec751cfa7d97c0160":
    raise SystemExit("Expected RegionBounds.java from BigBangRegions 9961c1b")
jar = Path(sys.argv[1]).resolve()
if hashlib.sha256(jar.read_bytes()).hexdigest() != "12f4723205911108a2c98a18e0d7c905eeabbeb2a6588868b56fb4a2b64ca060":
    raise SystemExit("Expected BigBang Tournaments Fabric 1.1.0 from the isolated arena test")
root = Path(__file__).resolve().parents[1]
imports = """
import java.nio.file.*;
import java.util.*;
import com.bigbang_tournaments.model.*;
import com.bigbang_tournaments.service.*;
import com.bigbangcraft.bigbangskills.platform.ClassicGate;
import com.bigbangcraft.regions.domain.*;
import com.bigbangcraft.regions.cache.RegionCache;
import com.bigbangcraft.regions.BigBangRegions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.damagesource.DamageSource;
"""
sources = {
    "net.minecraft.world.phys.Vec3": """class Vec3 {
        public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3();}
    }""",
    "net.minecraft.core.BlockPos": "record BlockPos(int getX, int getY, int getZ) {}",
    "net.minecraft.world.level.Level": "class Level { public static final Object OVERWORLD = new Object(); public Object dimension(){return OVERWORLD;} }",
    "net.minecraft.server.level.ServerLevel": """class ServerLevel extends Level {
        public record Key(String location) {}
        public MinecraftServer server; public String world = "minecraft:overworld";
        public MinecraftServer getServer() {return server;}
        public Key dimension() {return new Key(world);}
    }""",
    "net.minecraft.server.MinecraftServer": """class MinecraftServer {
        public boolean main = true;
        public ServerPlayer online;
        public MinecraftServer getPlayerList() {return this;}
        public ServerPlayer getPlayer(UUID id) {return online;}
        public boolean isSameThread() {return main;}
    }""",
    "net.minecraft.world.entity.Entity": """class Entity {
        public ServerLevel level; public double x;
        public UUID getUUID() {return new UUID(1, 2);}
        public Level level() {return level;}
        public BlockPos blockPosition() {return new BlockPos((int)Math.floor(x),91,0);}
        public double getX(){return x;} public double getY(){return 91;} public double getZ(){return .5;}
    }""",
    "net.minecraft.world.entity.player.Player": "class Player extends Entity {}",
    "net.minecraft.server.level.ServerPlayer": """class ServerPlayer extends Player {
        public MinecraftServer getServer(){return level.server;}
        public boolean watching;
        public boolean isSpectator(){return watching;} public boolean isCreative(){return false;}
    }""",
    "net.minecraft.world.damagesource.DamageSource": "record DamageSource(Entity getEntity, Entity getDirectEntity) {}",
    "com.bigbangcraft.bigbangskills.platform.InstanceActivity": """class InstanceActivity {
        public InstanceActivity(ClassLoader loader) {}
        public boolean protects(ServerLevel l, BlockPos p, Entity e){throw new AssertionError();}
    }""",
    "com.bigbang_tournaments.service.TournamentBattleService": """class TournamentBattleService {
        public static boolean active;
        public static boolean isPlayerInBattleSession(UUID id) {return active;}
    }""",
    "com.bigbang_tournaments.service.TournamentStateService": """class TournamentStateService {
        public static TournamentState state = new TournamentState();
        public static TournamentConfig config = new TournamentConfig();
        public static boolean locked;
        public static TournamentState getState(MinecraftServer server){return state;}
        public static TournamentConfig getConfig(MinecraftServer server){return config;}
        public static boolean isPartyLockedForTournament(MinecraftServer server, UUID id){return locked;}
    }""",
    "com.bigbangcraft.regions.domain.Region": """class Region {
        public RegionBounds bounds;
        public boolean contains(String dim, int x, int y, int z) {return bounds.contains(dim,x,y,z);}
    }""",
    "com.bigbangcraft.regions.cache.RegionCache": """class RegionCache {
        public Map<String, Region> regions = new HashMap<>();
        public Region get(String id){return regions.get(id);}
    }""",
    "com.bigbangcraft.regions.BigBangRegions": """class BigBangRegions {
        public static RegionCache cache;
        public static RegionCache getRegionCache(){return cache;}
    }""",
    "com.necro.raid.dens.common.raids.helpers.RaidJoinHelper": """class RaidJoinHelper {
        public static boolean queued, participating;
        public static boolean isInQueue(Player player){return queued;}
        public static boolean isParticipating(Player player, boolean all){return participating;}
    }""",
    "com.necro.raid.dens.common.dimensions.ModDimensions": """class ModDimensions {
        public static final ServerLevel.Key RAID_DIMENSION = new ServerLevel.Key("raid:instance");
    }""",
    "com.cobblemon.mod.common.api.battles.model.PokemonBattle": "class PokemonBattle {}",
    "com.cobblemon.mod.common.battles.BattleRegistry": """class BattleRegistry {
        public static boolean active;
        public static com.cobblemon.mod.common.api.battles.model.PokemonBattle getBattleByParticipatingPlayer(ServerPlayer p) {
            return active ? new com.cobblemon.mod.common.api.battles.model.PokemonBattle() : null;
        }
    }""",
    "com.pedrodalben.bigminecraftaddons.mission.Missions": """class Missions {
        public static boolean available = true;
        public static boolean permanentInventoryAvailable(ServerPlayer player){return available;}
    }""",
    "GateProbe": r"""class GateProbe {
        static void check(boolean value, String label){
            if (!value) throw new AssertionError(label);
            System.out.println("PASS " + label);
        }
        static TournamentPosition center(double x) {return new TournamentPosition("minecraft:overworld", x,91,.5,0,0);}
        public static void main(String[] args) throws Exception {
            var cfg = Path.of("classic-protection.properties");
            var server = new MinecraftServer();
            var level = new ServerLevel(); level.server = server;
            var p = new ServerPlayer(); server.online = p; p.level = level;
            var cow = new Entity(); cow.level = level;
            var hit = new DamageSource(p, p);
            var versions = new HashMap<String,String>();
            if (args.length > 0) {
                String version = "0.8.22+caixa.1";
                versions.put("bigminecraftaddons", version);
                ClassicGate.start(server, cfg, versions::get);
                check(!ClassicGate.researchProvider("bigminecraftaddons", version)
                        && !ClassicGate.damage(cow, hit), "incompatible Addons cannot grant player XP");
                check(ClassicGate.allows(cow), "unrelated entity checks still active");
                return;
            }
            versions.put("ftbchunks","test");
            ClassicGate.start(server, cfg, versions::get);
            check(ClassicGate.damage(cow,hit),"ordinary world with FTB");
            var caixa = "0.8.22+porto.galeria.votes.7.avisos.1.caixa.1";
            versions.put("bigminecraftaddons", caixa);
            for (var vip : List.of("", "1.6.1", "1.6.2", "1.7.0+new")) {
                if (!vip.isEmpty()) versions.put("easyvip", vip);
                ClassicGate.start(server, cfg, versions::get);
                check(ClassicGate.researchProvider("bigminecraftaddons", caixa)
                      && ClassicGate.damage(cow, hit), "Caixa and permanent inventory, EasyVIP=" + vip);
                com.pedrodalben.bigminecraftaddons.mission.Missions.available = false;
                check(!ClassicGate.damage(cow, hit), "temporary inventory veto");
                com.pedrodalben.bigminecraftaddons.mission.Missions.available = true;
            }
            versions.remove("easyvip");
            versions.remove("bigminecraftaddons");
            Files.writeString(cfg, "required=bigminecraftaddons\n");
            ClassicGate.start(server, cfg, versions::get);
            check(!ClassicGate.allows(p), "required inventory provider missing");
            Files.delete(cfg);
            versions.put("bigbangskills","0.1.0-hml.12-pilot");
            ClassicGate.start(server, cfg, versions::get);
            check(!ClassicGate.damage(cow,hit) && !ClassicGate.access().admits(p.getUUID()), "pilot missing roster");
            var roster = cfg.resolveSibling("pilot-players.txt");
            Files.writeString(roster,UUID.randomUUID().toString());
            ClassicGate.start(server, cfg, versions::get);
            check(!ClassicGate.damage(cow,hit), "outside pilot roster");
            Files.writeString(roster,p.getUUID().toString());
            ClassicGate.start(server, cfg, versions::get);
            check(ClassicGate.damage(cow,hit), "pilot member");
            Files.writeString(roster,"broken");
            ClassicGate.start(server, cfg, versions::get);
            check(!ClassicGate.damage(cow,hit) && !ClassicGate.access().admits(p.getUUID()), "invalid roster");
            Files.delete(roster);
            versions.remove("bigbangskills");
            Files.writeString(cfg,"required=bigbangessentials\n");
            ClassicGate.start(server, cfg, versions::get);
            check(!ClassicGate.allows(p), "required Essentials missing");
            Files.delete(cfg);
            for (var v : Map.of("bigbangsafari","0.1.3", "bigbanggyms","0.5.5",
                    "bigbangdungeon","1.7.5","bigminecraftaddons","0.8.16").entrySet()) {
                versions.put(v.getKey(),v.getValue());
                ClassicGate.start(server, cfg, versions::get);
                check(!ClassicGate.damage(cow,hit), "unverified classic coverage " + v.getKey());
                versions.remove(v.getKey());
            }
            versions.put("bigbang_tournaments","1.1.0");
            versions.put("cobblemonraiddens","0.14.7+1.21.1");
            versions.put("rctapi","0.16.2-beta");
            versions.put("cobblemon","1.8.4+1.21.1");
            ClassicGate.start(server, cfg, versions::get);
            check(ClassicGate.researchProvider("bigbang_tournaments","1.1.0"), "initialized tournament research coverage");
            check(ClassicGate.researchProvider("cobblemonraiddens","0.14.7+1.21.1"), "initialized raid research coverage");
            check(!ClassicGate.researchProvider("cobblemonraiddens","0.14.8+1.21.1"), "unknown raid research version");
            check(!ClassicGate.researchProvider("bigbangcobbleevents","0.1.0"), "world event research unknown");
            var state = TournamentStateService.state;
            var arena = state.getArena();
            arena.setPos1(center(.5)); arena.setPos2(center(8.5)); arena.setSpectator(center(37.5));
            p.x = 100; cow.x = 102;
            check(ClassicGate.damage(cow,hit),"ordinary hit before entry");
            p.x = .5; cow.x = 2.5;
            check(!ClassicGate.damage(cow,hit) && !ClassicGate.allows(p,cow),"position 1, no match, incoming attack and settlement blocked");
            p.x = 8.5; check(!ClassicGate.allows(p),"position 2");
            p.x = -2.5; check(!ClassicGate.allows(p),"inclusive arena edge");
            p.x = -2.501; check(ClassicGate.allows(p),"outside arena edge");
            check(!ClassicGate.damage(cow,hit),"attacker outside, target inside");
            check(!ClassicGate.allows(p,level,new BlockPos(0,91,0)),"work site inside");
            p.x = 61.5; check(!ClassicGate.allows(p),"spectator boundary");
            p.x = 61.501; check(ClassicGate.allows(p),"spectator exit");
            TournamentStateService.config.setArenaRadius(5);
            check(!ClassicGate.allows(p),"live radius change");
            p.x = .5; level.world = "minecraft:the_nether";
            check(ClassicGate.allows(p),"same coordinates in other dimension");
            level.world = "minecraft:overworld"; p.x = 100; cow.x = 102;
            TournamentBattleService.active = true;
            check(!ClassicGate.damage(cow,hit),"match outside arena");
            TournamentBattleService.active = false; TournamentStateService.locked = true;
            check(!ClassicGate.allows(p),"team still locked after exit");
            TournamentStateService.locked = false;
            check(ClassicGate.damage(cow,hit),"ordinary hit after exit");
            p.watching = true; check(!ClassicGate.allows(p),"spectator"); p.watching = false;
            for (String raid : java.util.List.of("0.14.6+1.21.1", "0.14.7+1.21.1")) {
                versions.put("cobblemonraiddens", raid);
                ClassicGate.start(server, cfg, versions::get);
                check(ClassicGate.damage(cow,hit),"ordinary hit with Raid Dens " + raid);
                com.necro.raid.dens.common.raids.helpers.RaidJoinHelper.queued = true;
                check(!ClassicGate.allows(p),"raid queue");
                com.necro.raid.dens.common.raids.helpers.RaidJoinHelper.queued = false;
                com.necro.raid.dens.common.raids.helpers.RaidJoinHelper.participating = true;
                check(!ClassicGate.allows(p),"raid participant");
                com.necro.raid.dens.common.raids.helpers.RaidJoinHelper.participating = false;
                level.world = "raid:instance"; check(!ClassicGate.allows(p),"raid dimension");
                level.world = "minecraft:overworld";
                check(ClassicGate.damage(cow,hit),"raid exit");
            }
            Files.writeString(cfg,"required=cobblemonraiddens\n");
            versions.remove("cobblemonraiddens");
            ClassicGate.start(server, cfg, versions::get);
            check(!ClassicGate.allows(p),"missing required Raid Dens");
            Files.delete(cfg);
            versions.put("cobblemonraiddens","0.14.8+1.21.1");
            ClassicGate.start(server, cfg, versions::get);
            check(ClassicGate.allows(p),"compatible Raid Dens update");
            versions.put("cobblemonraiddens","0.14.5+1.21.1");
            ClassicGate.start(server, cfg, versions::get);
            check(!ClassicGate.allows(p),"obsolete Raid Dens");
            versions.put("cobblemonraiddens","0.14.7+1.21.1");
            ClassicGate.start(server, cfg, versions::get);
            com.cobblemon.mod.common.battles.BattleRegistry.active = true;
            check(!ClassicGate.allows(p),"RCT battle");
            com.cobblemon.mod.common.battles.BattleRegistry.active = false;
            TournamentStateService.state = null;
            check(!ClassicGate.allows(p),"unknown tournament state");
            TournamentStateService.state = state;
            check(ClassicGate.allows(p),"provider recovered");
            server.main = false; check(!ClassicGate.allows(p),"off-thread"); server.main = true;
            Files.writeString(cfg,"regions=championship\ndimensions=test:private\nrequired=bigbang_tournaments\n");
            versions.put("bigbangregions","1.2.0");
            ClassicGate.start(server, cfg, versions::get);
            check(!ClassicGate.allows(p),"unavailable region provider");
            BigBangRegions.cache = new RegionCache();
            check(!ClassicGate.allows(p),"region not loaded");
            var region = new Region();
            region.bounds = new RegionBounds("minecraft:overworld",104,90,0,109,95,2);
            BigBangRegions.cache.regions.put("championship", region);
            var home = new Region();
            home.bounds = new RegionBounds("minecraft:overworld",100,90,0,120,97,4);
            BigBangRegions.cache.regions.put("home", home);
            check(ClassicGate.allows(p),"ordinary player region");
            check(!ClassicGate.station(level,new BlockPos(104,91,0),p.getUUID()),"protected remote station");
            p.x = 104; check(!ClassicGate.allows(p),"selected region");
            p.x = 109.999; check(!ClassicGate.allows(p),"inclusive last protected block overlapping home");
            p.x = 110; check(ClassicGate.allows(p),"region exit");
            arena.setSpectator(null);
            check(!ClassicGate.allows(p),"required arena incomplete");
            arena.setSpectator(center(37.5));
            var old = p;
            p = new ServerPlayer(); p.x = 110; p.level = level; server.online = p;
            check(!ClassicGate.allows(old) && ClassicGate.allows(p),"fresh session only");
            level.world = "test:private"; check(!ClassicGate.allows(p),"configured dimension");
            level.world = "minecraft:overworld"; versions.remove("bigbang_tournaments");
            ClassicGate.start(server, cfg, versions::get);
            check(!ClassicGate.allows(p),"missing required provider");
            Files.writeString(cfg,"regions=home,\n"); ClassicGate.start(server, cfg, versions::get);
            check(!ClassicGate.allows(p),"invalid config");
            Files.delete(cfg); versions.put("bigbang_tournaments","2.0");
            ClassicGate.start(server, cfg, versions::get);
            check(!ClassicGate.allows(p),"unknown provider version");
            check(!ClassicGate.researchProvider("bigbang_tournaments","1.1.0"),"no coverage after failed startup");
            ClassicGate.stop(server);
            check(!ClassicGate.allows(p),"closed server");
        }
    }"""
}
with TemporaryDirectory(prefix="bbs-gate-") as tmp:
    files = [next(root.glob("*/src/main/java/**/" + n + ".java")) for n in ("ClassicScope", "ClassicGate", "PilotAccess", "ResearchCoverage", "EssentialsSpawn", "ProductionActivity")]
    files.append(bounds)
    for key, source in sources.items():
        package, _, name = key.rpartition(".")
        path = Path(tmp) / (name + ".java")
        path.write_text(("package " + package + ";\n" if package else "") + imports + "public " + source)
        files.append(path)
    subprocess.run(["javac", "-J-Xmx160m", "-J-XX:ActiveProcessorCount=1", "-proc:none", "-cp", jar,
                    "-d", tmp, *files], check=True, cwd=tmp)
    subprocess.run(["java", "-Xmx96m", "-XX:ActiveProcessorCount=1", "-cp", tmp + ":" + str(jar),
                    "GateProbe"], check=True, cwd=tmp)

    # Same version, incompatible return type. The gate must report the provider and deny player XP.
    mission = Path(tmp) / "Missions.java"
    mission.write_text(mission.read_text().replace("boolean permanentInventoryAvailable", "Object permanentInventoryAvailable"))
    subprocess.run(["javac", "-proc:none", "-cp", tmp + ":" + str(jar), "-d", tmp, mission], check=True, cwd=tmp)
    result = subprocess.run(["java", "-Xmx96m", "-cp", tmp + ":" + str(jar), "GateProbe", "incompatible"],
                            check=True, cwd=tmp, text=True, stderr=subprocess.PIPE)
    if "bigminecraftaddons.mission.Missions.permanentInventoryAvailable unavailable" not in result.stderr:
        raise AssertionError(result.stderr)
