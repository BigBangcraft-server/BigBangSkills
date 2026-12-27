package com.bigbangcraft.bigbangskills.platform;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.leaderboard.Rankings;
import com.bigbangcraft.bigbangskills.common.skill.SkillMessages;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import static com.bigbangcraft.bigbangskills.common.skill.SkillMessages.text;
import static com.bigbangcraft.bigbangskills.platform.SkillChat.*;
import static net.minecraft.ChatFormatting.*;

final class RankingChat {
    private RankingChat() {}

    static String playerName(MinecraftServer server, UUID id, Locale locale) {
        var online = server.getPlayerList().getPlayer(id);
        if (online != null) return online.getGameProfile().getName();
        return server.getProfileCache().get(id).map(profile -> profile.getName())
                .orElse(text("ranking.offline", locale));
    }

    static MutableComponent link(String label, ChatFormatting color, String command) {
        return line(label, color).withStyle(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }

    private static String title(SkillId skill, Locale locale) {
        return text(skill == null ? "ranking.general" : "bigbangskills.skill." + skill.path(), locale);
    }

    private static String command(SkillId skill) {
        return "/skills top" + (skill == null ? "" : " " + skill.path());
    }

    private static String age(Rankings data, Locale locale) {
        return text("ranking.age", locale, Math.max(0, Duration.between(data.asOf(), Instant.now()).getSeconds()));
    }

    static void top(CommandSourceStack source, Rankings data, SkillId skill, int page) {
        var locale = locale(source);
        var board = skill == null ? data.overall() : data.skills().get(skill);
        if (page > board.pages()) {
            message(source, YELLOW, "ranking.page", board.pages());
            return;
        }
        message(source, GOLD, "ranking.header", title(skill, locale), page, board.pages());
        if (board.size() == 0) {
            message(source, GRAY, "ranking.empty");
            return;
        }
        var viewer = source.getEntity() instanceof ServerPlayer player ? player.getUUID() : null;
        for (var row : board.page(page)) {
            int place = board.position(row.player());
            var color = row.player().equals(viewer) ? GREEN : place <= 3 ? GOLD : AQUA;
            var name = playerName(source.getServer(), row.player(), locale);
            var level = text(skill == null ? "ranking.power" : "ranking.level", locale, row.level());
            source.sendSystemMessage(line("#" + place + " " + name, color)
                    .append(line(" · " + level, WHITE))
                    .append(line(" · " + SkillMessages.number(row.xp(), locale) + " XP", GREEN)));
        }
        if (viewer != null) {
            int rank = board.position(viewer);
            if (rank == 0) message(source, GRAY, "ranking.unranked");
            else source.sendSystemMessage(link(text("ranking.position", locale, rank, board.size()), YELLOW,
                    command(skill) + " " + Math.ceilDiv(rank, Rankings.PAGE_SIZE)));
        }
        var nav = line(age(data, locale), GRAY);
        if (page > 1) nav.append(link("  ‹ " + text("ranking.previous", locale), AQUA, command(skill) + " " + (page - 1)));
        if (page < board.pages()) nav.append(link("  " + text("ranking.next", locale) + " ›", AQUA, command(skill) + " " + (page + 1)));
        source.sendSystemMessage(nav);
    }

    static void rank(CommandSourceStack source, Rankings data, UUID player, SkillId skill) {
        var locale = locale(source);
        source.sendSystemMessage(line(text("ranking.rank", locale, playerName(source.getServer(), player, locale)), GOLD)
                .append(line(" · " + age(data, locale), GRAY)));
        if (skill != null) {
            source.sendSystemMessage(position(player, skill, data.skills().get(skill), locale));
            return;
        }
        source.sendSystemMessage(position(player, null, data.overall(), locale));
        var ranked = data.skills().entrySet().stream().filter(e -> e.getValue().position(player) > 0)
                .sorted(Comparator.<Map.Entry<SkillId, Rankings.Board>>comparingInt(e -> e.getValue().position(player))
                        .thenComparing(e -> title(e.getKey(), locale))).toList();
        for (int i = 0; i < ranked.size(); i += 2) {
            var a = ranked.get(i);
            var row = position(player, a.getKey(), a.getValue(), locale);
            if (i + 1 < ranked.size()) {
                var b = ranked.get(i + 1);
                row.append(line("  |  ", DARK_GRAY)).append(position(player, b.getKey(), b.getValue(), locale));
            }
            source.sendSystemMessage(row);
        }
    }

    private static MutableComponent position(UUID id, SkillId skill, Rankings.Board board, Locale locale) {
        int place = board.position(id);
        var title = title(skill, locale);
        var label = place == 0 ? text("ranking.none", locale, title) : text("ranking.place", locale, title, place, board.size());
        return link(label, place == 0 ? GRAY : skill == null ? GREEN : AQUA,
                command(skill) + " " + Math.max(1, Math.ceilDiv(place, Rankings.PAGE_SIZE)));
    }
}
