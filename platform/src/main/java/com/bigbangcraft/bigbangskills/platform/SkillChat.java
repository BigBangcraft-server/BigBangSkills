package com.bigbangcraft.bigbangskills.platform;

import com.bigbangcraft.bigbangskills.common.notification.NotificationService;
import com.bigbangcraft.bigbangskills.common.skill.SkillMessages;
import com.bigbangcraft.bigbangskills.common.skill.SkillRelationships;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import static net.minecraft.ChatFormatting.*;
import static com.bigbangcraft.bigbangskills.common.skill.SkillMessages.text;

/** Render literal, server-localized components, including for vanilla clients. */
public final class SkillChat {
    private SkillChat() {}

    public static String playerName(MinecraftServer server, UUID id, Locale locale) {
        var online = server.getPlayerList().getPlayer(id);
        if (online != null) return online.getGameProfile().getName();
        var cache = server.getProfileCache();
        if (cache == null) return text("ranking.offline", locale);
        return cache.get(id).map(profile -> profile.getName())
                .orElse(text("ranking.offline", locale));
    }

    public static Locale locale(ServerPlayer player) {
        return SkillMessages.locale(player.clientInformation().language());
    }

    public static Locale locale(CommandSourceStack source) {
        return source.getEntity() instanceof ServerPlayer player ? locale(player) : SkillMessages.locale(null);
    }

    public static MutableComponent line(String value, ChatFormatting color) {
        return Component.literal(value).withStyle(color);
    }

    public static void message(CommandSourceStack source, ChatFormatting color, String key, Object... args) {
        source.sendSystemMessage(line(text(key, locale(source), args), color));
    }

    public static void bar(ServerPlayer player, ChatFormatting color, String key, Object... args) {
        player.displayClientMessage(line(text(key, locale(player), args), color), true);
    }

    public static void details(ServerPlayer player, List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            var value = lines.get(i);
            int split = value.indexOf(": ");
            player.sendSystemMessage(i == 0 ? line(value, GOLD).withStyle(BOLD)
                    : split < 0 ? line(value, AQUA)
                    : line(value.substring(0, split + 2), AQUA).append(line(value.substring(split + 2), WHITE)));
        }
    }

    public static void feedback(ServerPlayer player, NotificationService.Feedback feedback) {
        var locale = locale(player);
        var skill = text("bigbangskills.skill." + feedback.skillId().path(), locale);
        var amount = SkillMessages.number(feedback.amount(), locale);
        bar(player, GREEN, SkillRelationships.isChild(feedback.skillId()) ? "xp.shared" : "xp.gained", amount, skill);
        if (feedback.toLevel() > feedback.fromLevel()) {
            player.sendSystemMessage(line(text("level.up", locale, skill, feedback.fromLevel(), feedback.toLevel()), GOLD));
            player.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1.0F, 1.0F);
        }
    }
}
