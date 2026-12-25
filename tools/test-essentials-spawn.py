#!/usr/bin/env python3
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess
sources = {
"com.pedrodalben.bigbangessentials.core.ModuleManager": """public class ModuleManager {
 public static boolean ready=true;
 public static ModuleManager getInstance(){return new ModuleManager();}
 public boolean isRunning(String name){return ready;}
}""",
"com.pedrodalben.bigbangessentials.fabric.regions.Selection": """public record Selection(String id, Object team, Object dimension) {}""",
"com.pedrodalben.bigbangessentials.fabric.regions.Index": """public record Index(java.util.List<Selection> rules, java.util.Map<Object, java.util.Map<Long,Selection>> byWorld) {}""",
"com.pedrodalben.bigbangessentials.fabric.regions.Regions": """public class Regions {
 public static Index active;
 public static boolean dirty=false, ftb=true;
}""",
"com.bigbangcraft.bigbangskills.platform.SpawnTest": """import java.util.*;
import com.pedrodalben.bigbangessentials.fabric.regions.*;
import com.pedrodalben.bigbangessentials.core.ModuleManager;
public class SpawnTest {
 public static void main(String[] args) throws Exception {
  var spawn=new Selection("spawn",new Object(),"overworld");
  Regions.active=new Index(List.of(spawn),Map.of("overworld",Map.of(-1L,spawn,0L,spawn)));
  var gate=new EssentialsSpawn(SpawnTest.class.getClassLoader());
  assert gate.protects("overworld",-1,-1);
  assert gate.protects("overworld",0,0);
  assert !gate.protects("overworld",16,0);
  assert !gate.protects("nether",0,0);
  Regions.dirty=true;
  try {gate.protects("overworld",0,0);throw new AssertionError();} catch(IllegalStateException expected){}
  Regions.dirty=false; Regions.ftb=false;
  try {gate.protects("overworld",0,0);throw new AssertionError();} catch(IllegalStateException expected){}
  Regions.ftb=true;
  ModuleManager.ready=false;
  try {gate.protects("overworld",0,0);throw new AssertionError();} catch(IllegalStateException expected){}
  ModuleManager.ready=true;
  Regions.active=new Index(List.of(spawn),Map.of("overworld",Map.of()));
  try {gate.protects("overworld",0,0);throw new AssertionError();} catch(IllegalStateException expected){}
  Regions.active=new Index(List.of(spawn,new Selection("other",new Object(),"overworld")),Map.of("overworld",Map.of(0L,spawn)));
  try {gate.protects("overworld",0,0);throw new AssertionError();} catch(IllegalStateException expected){}
  System.out.println("PASS spawn, negative edge, outside, dimension, unavailable, empty, overlap fail-closed");
 }
}"""
}
with TemporaryDirectory(prefix="bbs-spawn-") as d:
 p=Path(d)
 paths=[]
 for name,body in sources.items():
  package,_,cls=name.rpartition(".")
  f=p/(cls+".java")
  f.write_text("package "+package+";\n"+body)
  paths.append(str(f))
 paths.append("platform/src/main/java/com/bigbangcraft/bigbangskills/platform/EssentialsSpawn.java")
 subprocess.run(["javac","-proc:none","-d",d,*paths],check=True)
 subprocess.run(["java","-ea","-cp",d,"com.bigbangcraft.bigbangskills.platform.SpawnTest"],check=True)
