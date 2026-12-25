import java.lang.reflect.*;
import java.util.*;
import java.util.function.*;
public class ActualIndexProbe {
 static Field field(Class<?> c,String n)throws Exception{var f=c.getDeclaredField(n);f.setAccessible(true);return f;}
 static Constructor<?> ctor(Class<?> c,int n)throws Exception{for(var x:c.getDeclaredConstructors())if(x.getParameterCount()==n){x.setAccessible(true);return x;}throw new Error();}
 public static void main(String[] args)throws Exception {
  var l=ActualIndexProbe.class.getClassLoader();
  var module=Class.forName("com.pedrodalben.bigbangessentials.core.ModuleManager");
  var manager=module.getMethod("getInstance").invoke(null);
  module.getMethod("register",String.class,BooleanSupplier.class,String[].class).invoke(manager,"regions",(BooleanSupplier)()->true,new String[0]);
  module.getMethod("started",String.class,long.class).invoke(manager,"regions",0L);
  var dimClass=Class.forName("net.minecraft.class_2960");
  var dim=dimClass.getMethod("method_60654",String.class).invoke(null,"minecraft:overworld");
  var selection=Class.forName("com.pedrodalben.bigbangessentials.fabric.regions.Selection");
  var rule=ctor(selection,9).newInstance("spawn",100,dim,UUID.randomUUID(),null,true,true,true,true);
  var index=Class.forName("com.pedrodalben.bigbangessentials.fabric.regions.Index");
  var frame=Class.forName("com.pedrodalben.bigbangessentials.fabric.regions.Frame");
  var frameObj=ctor(frame,1).newInstance(Map.of());
  var state=ctor(index,3).newInstance(List.of(rule),Map.of(dim,Map.of(0L,rule)),frameObj);
  var regions=Class.forName("com.pedrodalben.bigbangessentials.fabric.regions.Regions");
  field(regions,"active").set(null,state);field(regions,"ftb").setBoolean(null,true);field(regions,"dirty").setBoolean(null,false);
  var bridge=Class.forName("com.bigbangcraft.bigbangskills.platform.EssentialsSpawn");
  var instance=ctor(bridge,1).newInstance(l);
  var protects=bridge.getDeclaredMethod("protects",Object.class,int.class,int.class);protects.setAccessible(true);
  if(!(boolean)protects.invoke(instance,dim,0,0)||(boolean)protects.invoke(instance,dim,16,0))throw new AssertionError();
  field(regions,"dirty").setBoolean(null,true);
  try {protects.invoke(instance,dim,0,0);throw new AssertionError();} catch(InvocationTargetException ok){if(!(ok.getCause() instanceof IllegalStateException))throw ok;}
  System.out.println("PASS actual Essentials Index, Selection, module and readiness");
 }
}