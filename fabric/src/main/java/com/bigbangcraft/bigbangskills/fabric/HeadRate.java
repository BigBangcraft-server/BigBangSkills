package com.bigbangcraft.bigbangskills.fabric;

import java.lang.reflect.Method;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.server.level.ServerPlayer;

/** Invoked on the server thread after ClassicGate or the Pokémon activity checks. */
public final class HeadRate {
    private static final Method RATE = find("percent");
    private static final Method PRACTICE = find("practicePercent");
    private HeadRate() {}

    private static Method find(String name) {
        if (!Boolean.getBoolean("bigbangessentials.gems.headXp.enabled")) return null;
        try {
            return Class.forName("com.pedrodalben.bigbangessentials.economy.gems.shop.HeadSkillXp")
                    .getMethod(name, UUID.class, String.class);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError absent) {
            return null;
        }
    }

    public static int percent(ServerPlayer player, String skill) {
        return read(RATE, player, skill);
    }

    static int practicePercent(ServerPlayer player, String skill) {
        return read(PRACTICE, player, skill);
    }

    private static int read(Method method, ServerPlayer player, String skill) {
        if (method == null || player == null) return 0;
        try {
            var server = player.getServer();
            if (server == null || !server.isSameThread() || !player.isAlive() || player.isCreative()
                    || player.isSpectator() || player instanceof FakePlayer
                    || server.getPlayerList().isOp(player.getGameProfile())) return 0;
            int rate = (int) method.invoke(null, player.getUUID(), skill);
            return rate >= 0 && rate <= 10 ? rate : 0;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return 0;
        }
    }
}
