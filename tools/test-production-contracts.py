#!/usr/bin/env python3
"""Check members used by the adapter on exact intermediary JARs; no claim of live semantics."""
import json
import subprocess
import zipfile
from pathlib import Path
import sys
if len(sys.argv) != 6: sys.exit("safari gym dungeon addons essentials JARs required")
safari,gym,dungeon,addons,essentials=map(Path,sys.argv[1:])
checks=[
 (safari,"com.bigbangcraft.safari.BigBangSafari",[" active;"," server;"," config;","protectedArea(net.minecraft.class_1937, net.minecraft.class_243)","inRun(net.minecraft.class_3222)","inMenu(net.minecraft.class_3222)"]),
 (gym,"com.bigbangcraft.gyms.Hooks",[" hub;","locked(net.minecraft.class_3222)","blockedTravel(net.minecraft.class_3222)"]),
 (gym,"com.bigbangcraft.gyms.Hub",[" server;"," rules;"," land;"," local;"," ranked;"]),
 (gym,"com.bigbangcraft.gyms.Territory",["protectedAt(net.minecraft.class_1937, net.minecraft.class_2338, boolean)"]),
 (gym,"com.bigbangcraft.gyms.Local",["queued(java.util.UUID)"]),
 (gym,"com.bigbangcraft.gyms.Ranked",[" queue;"]),
 (dungeon,"com.bigbangcraft.dungeon.Dungeon",[" live;"," server;"," rules;"," admissions;"," observers;","protectedBlock(net.minecraft.class_1937, net.minecraft.class_2338)"]),
 (dungeon,"com.bigbangcraft.dungeon.Admissions",[" line;"]),
 (addons,"com.pedrodalben.bigminecraftaddons.mission.Missions",["permanentInventoryAvailable(net.minecraft.class_3222)"]),
 (essentials,"com.pedrodalben.bigbangessentials.fabric.regions.Regions",[" active;"," dirty;"," ftb;"]),
 (essentials,"com.pedrodalben.bigbangessentials.fabric.regions.Index",["rules()","byWorld()"]),
 (essentials,"com.pedrodalben.bigbangessentials.fabric.regions.Selection",["id()","team()","dimension()"]),
 (essentials,"com.pedrodalben.bigbangessentials.core.ModuleManager",["getInstance()","isRunning(java.lang.String)"]),
]
with zipfile.ZipFile(gym) as archive:
 version = json.loads(archive.read("fabric.mod.json"))["version"]
if version in ("0.5.5", "0.5.6"):
 checks.append((gym, "com.bigbangcraft.gyms.Hooks", [
  "public static boolean conquestVeto(net.minecraft.class_3222)",
  "public static boolean conquestBlockVeto(net.minecraft.class_1937, net.minecraft.class_2338)"]))
if version == "0.5.6":
 checks.append((gym, "com.bigbangcraft.gyms.Port", ["public static boolean restricted(net.minecraft.class_3222)"]))
for jar,owner,expected in checks:
 text=subprocess.check_output(["javap","-p","-classpath",str(jar),owner],text=True)
 for token in expected:
  if token not in text:sys.exit("Missing "+owner+" "+token)
 print("PASS actual JAR members",owner)
