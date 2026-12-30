package com.bigbangcraft.bigbangskills.platform;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.ability.*;
import com.bigbangcraft.bigbangskills.common.config.*;
import com.bigbangcraft.bigbangskills.common.leaderboard.Rankings;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService;
import com.bigbangcraft.bigbangskills.common.progression.*;
import com.bigbangcraft.bigbangskills.common.skill.*;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.server.level.ServerPlayer;

import static com.bigbangcraft.bigbangskills.common.skill.SkillMessages.text;
import static com.bigbangcraft.bigbangskills.platform.SkillChat.*;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static net.minecraft.ChatFormatting.*;

/** Shared read-only player commands. Both loaders register commands before the server starts. */
public final class SkillCommands {
    private final Supplier<PlayerProgressService> progress;
    private final Supplier<AbilityService> abilities;
    private final SkillRegistry skills;
    private final SkillConfig config;
    private final SkillFormulaConfig formulas;
    private final SkillNames names;
    private final AbilityActivation preparation;
    @FunctionalInterface
    public interface OtherRanking {
        boolean show(ServerPlayer viewer, String skill, int page);
    }
    private OtherRanking otherRanking;

    public SkillCommands withRanking(OtherRanking other) {
        this.otherRanking = other;
        return this;
    }

    private boolean extended(CommandSourceStack source, SkillId skill, String query, int page) {
        return skill == null && !general(query) && otherRanking != null && source.getEntity() instanceof ServerPlayer p
                && otherRanking.show(p, query.toLowerCase(Locale.ROOT), page);
    }

    public SkillCommands(Supplier<PlayerProgressService> progress, Supplier<AbilityService> abilities,
                         SkillRegistry skills, SkillConfig config, SkillFormulaConfig formulas, AbilityActivation preparation) {
        this.preparation = preparation;
        this.progress = progress;
        this.abilities = abilities;
        this.skills = skills;
        this.config = config;
        this.formulas = formulas;
        this.names = new SkillNames(skills);
    }

    private static boolean admitted(CommandSourceStack source) {
        return !(source.getEntity() instanceof ServerPlayer p) || ClassicGate.access().admits(p.getUUID());
    }

    public void register(CommandDispatcher<CommandSourceStack> dispatcher, LiteralArgumentBuilder<CommandSourceStack> root) {
        root.requires(SkillCommands::admitted);
        root.then(top("top")).then(rank("rank")).then(status("stats")).then(status("status"));
        for (var name : List.of("recargas", "cooldowns"))
            root.then(Commands.literal(name).executes(ctx -> cooldowns(ctx.getSource())));
        for (var name : List.of("ajuda", "help"))
            root.then(Commands.literal(name).executes(ctx -> help(ctx.getSource())));
        root.then(skillArgument().executes(ctx -> details(ctx.getSource(), getString(ctx, "skill"))));
        var node = dispatcher.register(root);
        for (var name : List.of("bigbangskills", "bbs"))
            alias(dispatcher, Commands.literal(name).executes(node.getCommand()).redirect(node));
        alias(dispatcher, top("mctop"));
        alias(dispatcher, rank("mcrank"));
        for (var name : List.of("mcstats", "stats", "status")) alias(dispatcher, status(name));
        for (var name : List.of("mccooldown", "mccooldowns"))
            alias(dispatcher, Commands.literal(name).executes(ctx -> cooldowns(ctx.getSource())));
    }

    private static void alias(CommandDispatcher<CommandSourceStack> dispatcher, LiteralArgumentBuilder<CommandSourceStack> alias) {
        if (dispatcher.getRoot().getChild(alias.getLiteral()) == null)
            dispatcher.register(alias.requires(SkillCommands::admitted));
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> skillArgument() {
        // Brigadier's word() stops on accented letters, spaces and namespace separators.
        return Commands.argument("skill", StringArgumentType.greedyString())
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(names.suggestions(), builder));
    }

    private LiteralArgumentBuilder<CommandSourceStack> status(String name) {
        return Commands.literal(name).executes(ctx -> profile(ctx.getSource()))
                .then(top("top")).then(rank("rank"))
                .then(skillArgument().executes(ctx -> details(ctx.getSource(), getString(ctx, "skill"))));
    }

    private LiteralArgumentBuilder<CommandSourceStack> top(String name) {
        return Commands.literal(name).executes(ctx -> top(ctx.getSource(), "", name.equals("mctop")))
                .then(skillArgument().executes(ctx -> top(ctx.getSource(), getString(ctx, "skill"), name.equals("mctop"))));
    }

    private LiteralArgumentBuilder<CommandSourceStack> rank(String name) {
        return Commands.literal(name).executes(ctx -> rank(ctx.getSource(), ""))
                .then(skillArgument().executes(ctx -> rank(ctx.getSource(), getString(ctx, "skill"))));
    }

    private int top(CommandSourceStack source, String input, boolean visual) {
        String query = input.strip();
        int split = query.lastIndexOf(' ');
        String last = query.substring(split + 1);
        int page = 1;
        if (last.matches("[+-]?[0-9]+")) {
            try { page = Integer.parseInt(last); }
            catch (NumberFormatException invalid) { page = 0; }
            query = split < 0 ? "" : query.substring(0, split).strip();
        }
        if (page < 1) { message(source, YELLOW, "ranking.usage"); return 0; }
        var skill = names.resolve(query);
        if (visual && !last.matches("[+-]?[0-9]+") && source.getEntity() instanceof ServerPlayer player) {
            try {
                var open = Class.forName("com.bigbangcraft.leaderboards.Leaderboards")
                        .getMethod("openSkills", ServerPlayer.class, String.class);
                if (Boolean.TRUE.equals(open.invoke(null, player, general(query) ? "overall" : skill == null ? query.toLowerCase(java.util.Locale.ROOT) : skill.path()))) return 1;
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                // Older or absent Leaderboards. Keep the original paginated chat.
            }
        }
        if (extended(source, skill, query, page)) return 1;
        if (!general(query) && !rankable(source, query, skill)) return 0;
        int requested = page;
        return read(source, data -> RankingChat.top(source, data, skill, requested));
    }

    private static boolean general(String input) {
        return input.isEmpty() || input.equalsIgnoreCase("geral") || input.equalsIgnoreCase("overall");
    }

    private boolean rankable(CommandSourceStack source, String input, SkillId skill) {
        if (skill == null) message(source, RED, "skill.not_found", input);
        else if (SkillRelationships.isChild(skill)) {
            var locale = locale(source);
            String parents = SkillRelationships.parents(skill).stream().map(id -> text("bigbangskills.skill." + id.path(), locale))
                    .collect(Collectors.joining(" + "));
            message(source, YELLOW, "ranking.parents", text("bigbangskills.skill." + skill.path(), locale), parents);
        } else if (!skills.get(skill).orElseThrow().enabled()) message(source, YELLOW, "ranking.disabled");
        else return true;
        return false;
    }

    private int rank(CommandSourceStack source, String input) throws CommandSyntaxException {
        var query = input.strip();
        var skill = names.resolve(query);
        if (extended(source, skill, query, 0)) return 1;
        if (skill == null && !general(query) && source.hasPermission(2)) {
            var target = source.getServer().getPlayerList().getPlayerByName(query);
            if (target == null || !ClassicGate.access().admits(target.getUUID())) {
                message(source, RED, "ranking.player");
                return 0;
            }
            UUID id = target.getUUID();
            return read(source, data -> RankingChat.rank(source, data, id, null));
        }
        if (!general(query) && !rankable(source, query, skill)) return 0;
        var id = source.getPlayerOrException().getUUID();
        return read(source, data -> RankingChat.rank(source, data, id, skill));
    }

    private int read(CommandSourceStack source, Consumer<Rankings> reply) {
        var service = progress.get();
        if (service == null) { message(source, RED, "runtime.unavailable"); return 0; }
        var server = source.getServer();
        var access = ClassicGate.access();
        service.rankings(ProgressionScope.server("default"), access).whenComplete((data, failure) -> server.execute(() -> {
            if (service != progress.get() || access != ClassicGate.access() || !admitted(source)) return;
            if (source.getEntity() instanceof ServerPlayer player && server.getPlayerList().getPlayer(player.getUUID()) != player) return;
            if (failure != null) {
                System.getLogger("BigBangSkills").log(System.Logger.Level.WARNING, "ranking.unavailable", failure);
                message(source, RED, "ranking.unavailable");
            } else reply.accept(data);
        }));
        return 1;
    }

    private PlayerProgress loaded(ServerPlayer player) {
        var service = progress.get();
        var state = service == null ? null : service.progress(player.getUUID()).orElse(null);
        if (state == null) bar(player, YELLOW, service == null ? "runtime.unavailable" : "profile.loading");
        return state;
    }

    private int details(CommandSourceStack source, String input) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        var skill = names.resolve(input);
        if (skill == null) { message(source, RED, "skill.not_found", input); return 0; }
        var state = loaded(player);
        if (state == null) return 0;
        SkillChat.details(player, SkillMessageFormatter.skill(state, skills, skill.path(), locale(player), config, formulas));
        return 1;
    }

    private int profile(CommandSourceStack source) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        var profile = loaded(player);
        if (profile == null) return 0;
        var locale = locale(player);
        var trained = skills.snapshot().values().stream().filter(PowerLevelCalculator::counts)
                .sorted(Comparator.comparing((SkillDefinition d) -> profile.get(d.id()).totalXp()).reversed()
                        .thenComparing(d -> text(d.nameKey(), locale))).toList();
        var xp = trained.stream().map(d -> profile.get(d.id()).totalXp()).reduce(BigDecimal.ZERO, BigDecimal::add);
        message(source, GOLD, "ranking.profile", player.getGameProfile().getName(),
                PowerLevelCalculator.power(profile, skills), SkillMessages.number(xp, locale));
        for (int i = 0; i < trained.size(); i += 3) {
            var row = line("", AQUA);
            for (int j = i; j < Math.min(i + 3, trained.size()); j++) {
                var d = trained.get(j);
                if (j > i) row.append(line(" · ", GRAY));
                row.append(RankingChat.link(text(d.nameKey(), locale) + " " + profile.get(d.id()).level(),
                        AQUA, "/skills " + d.id().path()));
            }
            source.sendSystemMessage(row);
        }
        source.sendSystemMessage(RankingChat.link("/skills rank", GREEN, "/skills rank")
                .append(line(" · ", GRAY)).append(RankingChat.link("/skills top", GOLD, "/skills top")));
        return 1;
    }

    private int cooldowns(CommandSourceStack source) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        var profile = loaded(player);
        if (profile == null) return 0;
        var service = abilities.get();
        if (!service.available()) { message(source, RED, "ability.storage"); return 0; }
        var now = Instant.now();
        var id = player.getUUID();
        var active = DefaultAbilityCatalog.all().values().stream().flatMap(List::stream)
                .filter(a -> a.type() == AbilityType.ACTIVE && config.available(a, formulas))
                .sorted(Comparator.comparing(AbilityDefinition::id)).toList();
        message(source, GOLD, active.isEmpty() ? "ranking.no_active" : "ranking.cooldowns");
        for (var a : active) {
            String name = text("bigbangskills.ability." + a.id(), locale(player));
            long seconds = service.secondsLeft(id, a.id());
            if (profile.get(a.skillId()).level() < a.unlockLevel()) message(source, GRAY, "ranking.unlock", name, a.unlockLevel());
            else if (service.isActive(id, a.id(), now)) message(source, AQUA, "ability.active", name);
            else if (preparation.prepared(player, a)) message(source, AQUA, "ability.prepared", name);
            else if (seconds > 0) message(source, YELLOW, "ability.cooldown", name, seconds);
            else message(source, GREEN, "ranking.ready", name);
        }
        return 1;
    }

    private int help(CommandSourceStack source) {
        message(source, GOLD, "ranking.help");
        var commands = List.of("menu", "stats", "top", "rank", "details", "cooldowns");
        var links = List.of("/skills", "/skills status", "/skills top", "/skills rank", "/skills swords", "/skills recargas");
        for (int i = 0; i < commands.size(); i++)
            source.sendSystemMessage(RankingChat.link(text("ranking.help_" + commands.get(i), locale(source)), AQUA, links.get(i)));
        return 1;
    }
}
