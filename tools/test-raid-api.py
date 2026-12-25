#!/usr/bin/env python3
"""Exercise RaidJoinHelper in each supplied Fabric intermediary jar, without starting Minecraft."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import zipfile

if len(sys.argv) != 3:
    sys.exit("usage: test-raid-api.py <Raid Dens 0.14.6.jar> <Raid Dens 0.14.7.jar>")

with tempfile.TemporaryDirectory() as work:
    root = Path(work)
    for name, body in {
        "class_1657": """
            private final java.util.UUID id = java.util.UUID.randomUUID();
            public java.util.UUID method_5667() { return id; }
            public void method_7353(class_2561 message, boolean overlay) { throw new AssertionError(); }
        """,
        "class_2561": "",
        "class_1799": "",
    }.items():
        (root / (name + ".java")).write_text("package net.minecraft; public class " + name + " {" + body + "}")
    (root / "Check.java").write_text("""
import com.necro.raid.dens.common.raids.helpers.RaidJoinHelper;
import net.minecraft.class_1657;
import java.util.UUID;
class Check {
    public static void main(String[] args) {
        var p = new class_1657();
        var other = new class_1657();
        assert !RaidJoinHelper.isInQueue(p) && !RaidJoinHelper.isParticipating(p, false);
        RaidJoinHelper.addToQueue(p, null);
        assert RaidJoinHelper.isInQueue(p) && !RaidJoinHelper.isInQueue(other);
        RaidJoinHelper.removeFromQueue(p, false);
        assert !RaidJoinHelper.isInQueue(p);
        for (boolean host : new boolean[]{false, true}) {
            assert RaidJoinHelper.addParticipant(p, UUID.randomUUID(), host, false);
            assert RaidJoinHelper.isParticipating(p, false) && !RaidJoinHelper.isParticipating(other, false);
            RaidJoinHelper.removeParticipant(p);
            assert !RaidJoinHelper.isParticipating(p, false);
        }
    }
}
""")
    for version, jar in zip(("0.14.6+1.21.1", "0.14.7+1.21.1"), sys.argv[1:]):
        with zipfile.ZipFile(jar) as z:
            meta = json.loads(z.read("fabric.mod.json"))
            if meta["id"] != "cobblemonraiddens" or meta["version"] != version:
                sys.exit("Unexpected provider or version")
            dimension = z.read("com/necro/raid/dens/common/dimensions/ModDimensions.class")
        if version.startswith("0.14.6"):
            baseline = dimension
        elif baseline != dimension:
            sys.exit("Different dimension API, review manually")
        subprocess.run(["javac", "-proc:none", "-cp", jar, "-d", work, *root.glob("*.java")], check=True)
        subprocess.run(["java", "-ea", "-cp", work + ":" + jar, "Check"], check=True)
        print("PASS", version, "real helper: queue, member, host, isolation and exit")
