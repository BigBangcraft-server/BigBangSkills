#!/usr/bin/env python3
"""Execute the gate against instrumented state doubles. Contract shapes are checked separately on real JARs."""
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess
sources={
"net.minecraft.core.BlockPos":"public record BlockPos(int x,int y,int z) {}",
"net.minecraft.world.level.Level":"public class Level {}",
"net.minecraft.world.phys.Vec3":"""public class Vec3 {
 public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3();}
}""",
"net.minecraft.server.MinecraftServer":"public class MinecraftServer {}",
"net.minecraft.server.level.ServerPlayer":"""public class ServerPlayer {
 public java.util.UUID getUUID(){return new java.util.UUID(1,2);}
}""",
"com.bigbangcraft.safari.BigBangSafari":"""public class BigBangSafari {
 public static BigBangSafari active;
 public Object server,config=new Object(); public boolean area,run,menu;
 private boolean protectedArea(net.minecraft.world.level.Level l,net.minecraft.world.phys.Vec3 v){return area;}
 public static boolean inRun(net.minecraft.server.level.ServerPlayer p){return active.run;}
 public static boolean inMenu(net.minecraft.server.level.ServerPlayer p){return active.menu;}
}""",
"com.bigbangcraft.gyms.Hooks":"public class Hooks {public static Hub hub;}",
"com.bigbangcraft.gyms.Hub":"""public class Hub {
 public Object server,rules=new Object(); public Territory land=new Territory();
 public Local local=new Local(); public Ranked ranked=new Ranked();
}""",
"com.bigbangcraft.gyms.Territory":"""public class Territory {
 public boolean area,critical;
 public boolean protectedAt(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,boolean c){return c?critical:area;}
}""",
"com.bigbangcraft.gyms.Local":"""public class Local {
 public boolean active;
 public boolean queued(java.util.UUID id){return active;}
}""",
"com.bigbangcraft.gyms.Ranked":"public class Ranked {public java.util.Set<java.util.UUID> queue=new java.util.HashSet<>();}",
"com.bigbangcraft.dungeon.Admissions":"public class Admissions {public java.util.Map<java.util.UUID,Object> line=new java.util.HashMap<>();}",
"com.bigbangcraft.dungeon.Dungeon":"""public class Dungeon {
 public static Dungeon live;
 public Object server,rules=new Object(); public Admissions admissions=new Admissions();
 public java.util.Map<java.util.UUID,Object> observers=new java.util.HashMap<>(); public boolean area;
 public boolean protectedBlock(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return area;}
}""",
"com.bigbangcraft.bigbangskills.platform.ProductionProbe":"""import java.util.*;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import com.bigbangcraft.safari.BigBangSafari;
import com.bigbangcraft.gyms.*;
import com.bigbangcraft.dungeon.Dungeon;
public class ProductionProbe {
 public static void main(String[] args) throws Exception {
  var server=new MinecraftServer(); var p=new ServerPlayer(); var level=new Level(); var pos=new BlockPos(0,0,0);
  var s=new BigBangSafari();s.server=server;BigBangSafari.active=s;
  var g=new Hub();g.server=server;Hooks.hub=g;
  var d=new Dungeon();d.server=server;Dungeon.live=d;
  var gate=new ProductionActivity(server,ProductionProbe.class.getClassLoader(),true,true,true);
  assert !gate.protects(level,pos,p);
  s.area=true;assert gate.protects(level,pos,null);s.area=false;
  s.run=true;assert gate.protects(level,pos,p);s.run=false;
  s.menu=true;assert gate.protects(level,pos,p);s.menu=false;
  g.land.area=true;assert gate.protects(level,pos,null);g.land.area=false;
  g.land.critical=true;assert gate.protects(level,pos,null);g.land.critical=false;
  g.local.active=true;assert gate.protects(level,pos,p);g.local.active=false;
  g.ranked.queue.add(p.getUUID());assert gate.protects(level,pos,p);g.ranked.queue.clear();
  d.area=true;assert gate.protects(level,pos,null);d.area=false;
  d.admissions.line.put(p.getUUID(),new Object());assert gate.protects(level,pos,p);d.admissions.line.clear();
  d.observers.put(p.getUUID(),new Object());assert gate.protects(level,pos,p);d.observers.clear();
  assert !gate.protects(level,pos,p);
  for (int i=0;i<3;i++) {
   if(i==0)s.config=null; if(i==1)g.rules=null; if(i==2)d.rules=null;
   try {gate.protects(level,pos,p);throw new AssertionError("missing provider");}
   catch(IllegalStateException expected) {}
   s.config=new Object();g.rules=new Object();d.rules=new Object();
  }
  g.ranked.queue=null;
  try {gate.protects(level,pos,null);throw new AssertionError("missing queue");}
  catch(NullPointerException expected){}
  g.ranked.queue=new HashSet<>();
  d.admissions.line=null;
  try {gate.protects(level,pos,null);throw new AssertionError("missing admissions");}
  catch(NullPointerException expected){}
  d.admissions.line=new HashMap<>();
  BigBangSafari.active=null;
  try {gate.protects(level,pos,p);throw new AssertionError("missing active instance");}
  catch(NullPointerException expected){}
  System.out.println("PASS common, Safari, Gyms, Dungeon, observers, queue, exit and unknown");
 }
}"""
}
with TemporaryDirectory(prefix="bbs-providers-") as work:
 root=Path(work);files=[]
 for name,body in sources.items():
  package,_,cls=name.rpartition(".");p=root/(cls+".java")
  p.write_text("package "+package+";\n"+body);files.append(str(p))
 files.append("platform/src/main/java/com/bigbangcraft/bigbangskills/platform/ProductionActivity.java")
 subprocess.run(["javac","-proc:none","-d",work,*files],check=True)
 subprocess.run(["java","-ea","-cp",work,"com.bigbangcraft.bigbangskills.platform.ProductionProbe"],check=True)
