#!/usr/bin/env python3
"""Offline Fabric 1.21.1 snapshot checks. A matching signature is never a positive gameplay permit."""
import hashlib
import json
import subprocess
import sys
from pathlib import Path
from zipfile import ZipFile

contracts = {
    "bigbangsafari": ("0.1.2", "dbd1e46fc53bd1d324c1d7c6f0348f52bf5372cfb4c879e8ebfe2a89e2ddd6a5",
                      "com.bigbangcraft.safari.BigBangSafari", ["restrict(net.minecraft.class_1657)"]),
    "bigbanggyms": ("0.5.4", "0da7e5685cd8b18d5e0d6dfe230dd667917bd3a123f154e805fe88ecce072b50",
                    "com.bigbangcraft.gyms.Hooks", ["locked(net.minecraft.class_3222)", "blockedTravel(net.minecraft.class_3222)"]),
    "bigbangdungeon": ("1.7.4+pesca.1", "dcd5797e260cc4a23a52a02aca6b2478f60974e1b0c007d04eba4def0ef69e32",
                       "com.bigbangcraft.dungeon.DungeonApi", ["isInExpedition(java.util.UUID)"]),
    "bigminecraftaddons": ("0.8.17+porto.3", "4f0218cbb6f4ff204af0b75100e2c534dc05651c70def0ce44ffc9e1ac55088a",
                           "com.pedrodalben.bigminecraftaddons.mission.Missions",
                           ["permanentInventoryAvailable(net.minecraft.class_3222)"]),
    "bigbangessentials": ("1.0.2.6+build.1625", "e4a9da55a6b53a076018af16c4c6ef7e4f287cbb49a6d98590c1461f3da42025",
                          "com.pedrodalben.bigbangessentials.fabric.regions.Regions",
                          ["noHunger(net.minecraft.class_1657)", "noPush(net.minecraft.class_1297, net.minecraft.class_1297)"]),
}
for arg in sys.argv[1:]:
    jar = Path(arg)
    with ZipFile(jar) as z:
        mod = json.loads(z.read("fabric.mod.json"))
    name = mod["id"]
    version, sha, owner, signatures = contracts.pop(name)
    if mod["version"] != version or hashlib.sha256(jar.read_bytes()).hexdigest() != sha:
        sys.exit("Unexpected provider bytes or version: " + name)
    api = subprocess.check_output(["javap", "-public", "-classpath", jar, owner], text=True)
    for sig in signatures:
        if "public static boolean " + sig + ";" not in api:
            sys.exit("Missing method: " + sig)
    print("PASS", name, version, "ABI only, UNKNOWN still denied")
if contracts:
    sys.exit("Missing jars: " + str(list(contracts)))
