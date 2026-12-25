public class ProviderLinkProbe {
 public static void main(String[] args) throws Exception {
  ClassLoader loader=ProviderLinkProbe.class.getClassLoader();
  Class<?> server=Class.forName("net.minecraft.server.MinecraftServer",false,loader);
  for (var name:new String[]{"EssentialsSpawn","ProductionActivity"}) {
   var type=Class.forName("com.bigbangcraft.bigbangskills.platform."+name,false,loader);
   var ctor=name.equals("EssentialsSpawn")?type.getDeclaredConstructor(ClassLoader.class)
      :type.getDeclaredConstructor(server,ClassLoader.class,boolean.class,boolean.class,boolean.class);
   ctor.setAccessible(true);
   Object o=name.equals("EssentialsSpawn")?ctor.newInstance(loader):ctor.newInstance(null,loader,true,true,true);
   if(o==null)throw new AssertionError();
   System.out.println("PASS real provider class linkage "+name);
  }
 }
}