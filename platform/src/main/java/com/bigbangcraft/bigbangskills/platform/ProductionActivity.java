package com.bigbangcraft.bigbangskills.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Resolve activity contracts at startup. Missing state or changed signatures suspend gameplay. */
final class ProductionActivity {
    private final MinecraftServer server;
    private final Field safariActive, safariServer, safariConfig;
    private final Method safariArea, safariRun, safariMenu;
    private final Field gymHub, gymServer, gymRules, gymLand, gymLocal, gymRanked, gymQueue;
    private final Method gymArea, gymQueued, conquestPlayer, conquestBlock;
    private final Field dungeonLive, dungeonServer, dungeonRules, dungeonAdmissions, dungeonLine, dungeonObservers;
    private final Method dungeonArea;
    private final boolean safari, gym, dungeon;

    private static Field field(Class<?> c, String name) throws ReflectiveOperationException {
        var f = c.getDeclaredField(name);
        if (!f.trySetAccessible()) throw new IllegalAccessException(c.getName() + "." + name);
        return f;
    }
    private static Method method(Class<?> c, String name, Class<?>... args) throws ReflectiveOperationException {
        var m = c.getDeclaredMethod(name, args);
        if (!m.trySetAccessible()) throw new IllegalAccessException(c.getName() + "." + name);
        return m;
    }
    private static boolean checked(Method m, Object target, Object... args) throws ReflectiveOperationException {
        if (m.getReturnType() != boolean.class) throw new NoSuchMethodException(m.toString());
        return (boolean) m.invoke(target, args);
    }

    ProductionActivity(MinecraftServer server, ClassLoader loader, boolean safari, boolean gym, boolean dungeon)
            throws ReflectiveOperationException {
        this(server, loader, safari, gym, dungeon, false);
    }

    ProductionActivity(MinecraftServer server, ClassLoader loader, boolean safari, boolean gym, boolean dungeon,
                       boolean conquest) throws ReflectiveOperationException {
        if (conquest && !gym) throw new IllegalStateException("Gyms unavailable");
        this.server=server; this.safari=safari; this.gym=gym; this.dungeon=dungeon;
        if (safari) {
            var c=Class.forName("com.bigbangcraft.safari.BigBangSafari", false, loader);
            safariActive=field(c,"active"); safariServer=field(c,"server"); safariConfig=field(c,"config");
            safariArea=method(c,"protectedArea",Level.class,Vec3.class);
            safariRun=method(c,"inRun",ServerPlayer.class); safariMenu=method(c,"inMenu",ServerPlayer.class);
        } else {safariActive=safariServer=safariConfig=null; safariArea=safariRun=safariMenu=null;}
        if (gym) {
            var hook=Class.forName("com.bigbangcraft.gyms.Hooks", false, loader);
            var h=Class.forName("com.bigbangcraft.gyms.Hub", false, loader);
            var territory=Class.forName("com.bigbangcraft.gyms.Territory", false, loader);
            var local=Class.forName("com.bigbangcraft.gyms.Local", false, loader);
            var ranked=Class.forName("com.bigbangcraft.gyms.Ranked", false, loader);
            conquestPlayer=conquest ? hook.getMethod("conquestVeto", ServerPlayer.class) : null;
            conquestBlock=conquest ? hook.getMethod("conquestBlockVeto", Level.class, BlockPos.class) : null;
            gymHub=field(hook,"hub"); gymServer=field(h,"server"); gymRules=field(h,"rules");
            gymLand=field(h,"land"); gymLocal=field(h,"local"); gymRanked=field(h,"ranked");
            gymQueue=field(ranked,"queue"); gymArea=method(territory,"protectedAt",Level.class,BlockPos.class,boolean.class);
            gymQueued=method(local,"queued",java.util.UUID.class);
        } else {gymHub=gymServer=gymRules=gymLand=gymLocal=gymRanked=gymQueue=null; gymArea=gymQueued=conquestPlayer=conquestBlock=null;}
        if (dungeon) {
            var d=Class.forName("com.bigbangcraft.dungeon.Dungeon", false, loader);
            var adm=Class.forName("com.bigbangcraft.dungeon.Admissions", false, loader);
            dungeonLive=field(d,"live"); dungeonServer=field(d,"server"); dungeonRules=field(d,"rules");
            dungeonAdmissions=field(d,"admissions"); dungeonLine=field(adm,"line"); dungeonObservers=field(d,"observers");
            dungeonArea=method(d,"protectedBlock",Level.class,BlockPos.class);
        } else {dungeonLive=dungeonServer=dungeonRules=dungeonAdmissions=dungeonLine=dungeonObservers=null; dungeonArea=null;}
    }

    boolean protects(Level level, BlockPos pos, ServerPlayer player) throws ReflectiveOperationException {
        if (safari) {
            var s=Objects.requireNonNull(safariActive.get(null),"Safari unavailable");
            if (safariServer.get(s)!=server || safariConfig.get(s)==null) throw new IllegalStateException("Safari not ready");
            if (checked(safariArea,s,level,Vec3.atCenterOf(pos))
                    || player!=null && (checked(safariRun,null,player) || checked(safariMenu,null,player))) return true;
        }
        if (gym) {
            var h=Objects.requireNonNull(gymHub.get(null),"Gyms unavailable");
            if (gymServer.get(h)!=server || gymRules.get(h)==null) throw new IllegalStateException("Gyms not ready");
            if (conquestBlock != null && (checked(conquestBlock,null,level,pos)
                    || player != null && checked(conquestPlayer,null,player))) return true;
            var land=Objects.requireNonNull(gymLand.get(h));
            var local=Objects.requireNonNull(gymLocal.get(h));
            var ranked=Objects.requireNonNull(gymRanked.get(h));
            var queue=(Set<?>)Objects.requireNonNull(gymQueue.get(ranked));
            if (checked(gymArea,land,level,pos,false) || checked(gymArea,land,level,pos,true)
                    || player!=null && (checked(gymQueued,local,player.getUUID())
                        || queue.contains(player.getUUID()))) return true;
        }
        if (dungeon) {
            var d=Objects.requireNonNull(dungeonLive.get(null),"Dungeon unavailable");
            if (dungeonServer.get(d)!=server || dungeonRules.get(d)==null) throw new IllegalStateException("Dungeon not ready");
            var admissions=Objects.requireNonNull(dungeonAdmissions.get(d));
            var line=(Map<?,?>)Objects.requireNonNull(dungeonLine.get(admissions));
            var observers=(Map<?,?>)Objects.requireNonNull(dungeonObservers.get(d));
            if (checked(dungeonArea,d,level,pos)
                    || player!=null && (line.containsKey(player.getUUID())
                        || observers.containsKey(player.getUUID()))) return true;
        }
        return false;
    }
}
