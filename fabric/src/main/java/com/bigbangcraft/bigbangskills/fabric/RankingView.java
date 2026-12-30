package com.bigbangcraft.bigbangskills.fabric;

import com.bigbangcraft.bigbangskills.api.ProgressionScope;
import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.leaderboard.Rankings;
import com.bigbangcraft.bigbangskills.common.skill.SkillRelationships;
import com.bigbangcraft.bigbangskills.common.skill.SkillMessages;
import com.bigbangcraft.bigbangskills.platform.ClassicGate;
import com.bigbangcraft.bigbangskills.platform.SkillChat;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.server.level.ServerPlayer;

/** Optional Leaderboards view of the same immutable edition as /skills top. */
public final class RankingView {
    private RankingView() {}

    // Both mods load this operator-owned file at boot. The Leaderboards engine may
    // not exist yet when Fabric calls our SERVER_STARTED listener.
    static Set<UUID> exclusions(java.nio.file.Path file) throws java.io.IOException {
        if (java.nio.file.Files.notExists(file)) return Set.of();
        try (var reader = java.nio.file.Files.newBufferedReader(file)) {
            var entries = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("excluded");
            var ids = new HashSet<UUID>();
            for (var entry : entries) ids.add(UUID.fromString(entry.getAsString()));
            return Set.copyOf(ids);
        }
    }

    public static Map<String, String> choices(UUID viewer) {
        if (FabricBootstrap.rankingService() == null || !ClassicGate.access().admits(viewer)) return Map.of();
        var labels = new LinkedHashMap<String, String>();
        labels.put("overall", "Poder geral");
        FabricBootstrap.rankingRegistry().snapshot().values().stream()
                .filter(def -> def.enabled())
                .sorted(Comparator.comparing(def -> def.id().path()))
                .forEach(def -> labels.put(def.id().path(), SkillMessages.text(def.nameKey(), SkillMessages.PT_BR)));
        var pokemon = FabricBootstrap.rankingPokemon();
        if (pokemon != null) pokemon.rankingChoices(labels);
        return Collections.unmodifiableMap(labels);
    }

    /** Same access, exclusions, score format and pagination as the optional visual ranking. */
    static boolean pokemonChat(ServerPlayer viewer, String key, int page, Set<UUID> excluded) {
        var extension = FabricBootstrap.rankingPokemon();
        if (extension == null) return false;
        var labels = new HashMap<String, String>();
        extension.rankingChoices(labels);
        if (!labels.containsKey(key)) return false;
        if (excluded == null || page > 10) {
            viewer.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    excluded == null ? "Ranking indisponível." : "Consulte as páginas de 1 a 10."));
            return true;
        }
        var server = viewer.server;
        var access = ClassicGate.access();
        query(viewer, key, excluded, Math.max(1, page)).whenComplete((rows, error) -> server.execute(() -> {
            if (server.getPlayerList().getPlayer(viewer.getUUID()) != viewer || ClassicGate.access() != access
                    || !access.admits(viewer.getUUID()) || extension != FabricBootstrap.rankingPokemon()) return;
            if (error != null) {
                viewer.sendSystemMessage(net.minecraft.network.chat.Component.literal("Ranking indisponível."));
                return;
            }
            viewer.sendSystemMessage(net.minecraft.network.chat.Component.literal(labels.get(key)
                    + (page == 0 ? " · Minha posição" : " · Página " + page)).withStyle(net.minecraft.ChatFormatting.GOLD));
            if (page == 0 || !rows.containsKey(1)) {
                viewer.sendSystemMessage(net.minecraft.network.chat.Component.literal(page == 0 && rows.containsKey(0)
                        ? String.join(" · ", rows.get(0)) : "Sem registros nesta consulta."));
                previousPage(viewer, page, key);
                return;
            }
            for (int i = 1; i <= 5; i++) if (rows.containsKey(i))
                viewer.sendSystemMessage(net.minecraft.network.chat.Component.literal(String.join(" · ", rows.get(i))));
            previousPage(viewer, page, key);
            if (page < 10 && rows.containsKey(6)) navigate(viewer, key, page + 1, "Próxima");
        }));
        return true;
    }

    private static void previousPage(ServerPlayer viewer, int page, String key) {
        if (page > 1) navigate(viewer, key, page - 1, "Anterior");
    }

    private static void navigate(ServerPlayer player, String key, int page, String label) {
        player.sendSystemMessage(net.minecraft.network.chat.Component.literal(label).withStyle(style ->
                style.withColor(net.minecraft.ChatFormatting.AQUA).withClickEvent(new net.minecraft.network.chat.ClickEvent(
                        net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/skills top " + key + " " + page))));
    }

    private record Placed(int place, Rankings.Score score) {}

    // Filtering cannot change the provider's tie order. Only visit enough pages to fill
    // the podium and find the viewer, skipping excluded accounts even on later pages.
    private static Map<Integer, Placed> select(Rankings.Board board, Set<UUID> excluded, UUID viewer, int offset) {
        int position = board.position(viewer);
        int visible = 0;
        var rows = new HashMap<Integer, Placed>();
        for (int page = 1; page <= board.pages(); page++) {
            for (var score : board.page(page)) {
                if (excluded.contains(score.player())) continue;
                var placed = new Placed(++visible, score);
                if (visible > offset && visible <= offset + 6) rows.put(visible - offset, placed);
                if (viewer.equals(score.player())) rows.put(0, placed);
                if (visible >= offset + 6 && (position == 0 || rows.containsKey(0))) return rows;
            }
        }
        return rows;
    }

    /** Key zero denotes the viewer. Other keys are podium places. No identifiers leave the server. */
    public static CompletionStage<Map<Integer, List<String>>> query(ServerPlayer player, String key, Set<UUID> excluded) {
        return query(player, key, excluded, 1);
    }

    /** Entries 1..5 are visible. Entry 6 signals the next page. Exclusions filter scores, not readers. */
    public static CompletionStage<Map<Integer, List<String>>> query(ServerPlayer player, String key,
            Set<UUID> excluded, int page) {
        if (page < 1 || page > 10) throw new IllegalArgumentException("page");
        var viewer = player.getUUID();
        var access = ClassicGate.access();
        var service = FabricBootstrap.rankingService();
        if (service == null || !choices(viewer).containsKey(key))
            return CompletableFuture.failedFuture(new IllegalStateException("Ranking indisponível"));
        var server = player.server;
        var skill = key.equals("overall") ? null : SkillId.parse("bigbangskills:" + key);
        boolean derived = skill != null && SkillRelationships.isChild(skill);
        boolean pokemon = skill != null && !FabricBootstrap.rankingRegistry().snapshot().containsKey(skill);
        CompletionStage<Rankings.Board> board = pokemon
                ? FabricBootstrap.rankingPokemon().ranking(key, access)
                : service.rankings(ProgressionScope.server("default"), access)
                        .thenApplyAsync(data -> skill == null ? data.overall()
                                : derived ? data.derived(skill) : data.skills().get(skill));
        return board.thenApplyAsync(data -> select(data, excluded, viewer, (page - 1) * 5))
                .thenApplyAsync(rows -> {
                    if (service != FabricBootstrap.rankingService() || access != ClassicGate.access()
                            || server.getPlayerList().getPlayer(viewer) != player || !access.admits(viewer))
                        throw new IllegalStateException("Sessão encerrada");
                    var result = new HashMap<Integer, List<String>>();
                    rows.forEach((slot, placed) -> {
                        var score = placed.score();
                        String name = SkillChat.playerName(server, score.player(), SkillMessages.PT_BR);
                        String value = derived ? "Nv. " + score.level() : (skill == null ? "Poder " : "Nv. ") + score.level() + " · "
                                + SkillMessages.number(score.xp(), SkillMessages.PT_BR) + " XP";
                        result.put(slot, List.of(name, "#" + placed.place(), value));
                    });
                    return Map.copyOf(result);
                }, server);
    }
}
