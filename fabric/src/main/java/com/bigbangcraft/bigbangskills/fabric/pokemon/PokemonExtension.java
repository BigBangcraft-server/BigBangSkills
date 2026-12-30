package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.bigbangcraft.bigbangskills.common.leaderboard.Rankings;
import com.bigbangcraft.bigbangskills.common.config.PilotAccess;

import com.bigbangcraft.bigbangskills.platform.ClassicGate;
import com.bigbangcraft.bigbangskills.platform.SkillsMenu.Track;
import java.util.List;
import java.util.function.Consumer;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.io.IOException;
import java.util.UUID;

public final class PokemonExtension {
    private static net.minecraft.network.chat.MutableComponent line(String value) {
        return Component.literal(value).withStyle(net.minecraft.ChatFormatting.AQUA);
    }

    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(PokemonExtension.class);
    private static final String ADAPTER = "com.bigbangcraft.bigbangskills.fabric.pokemon.Cobblemon184";
    private final boolean compatible;
    private PokemonConfig config;
    private PokemonLedger ledger;

    public void rankingChoices(java.util.Map<String, String> labels) {
        if (config == null || ledger == null) return;
        for (var skill : PokemonSkill.values())
            if (config.skillEnabled(skill) && (!skill.expansion() || config.modeFor(skill) == PokemonConfig.Mode.ACTIVE))
                labels.put(skill.id, skill.label);
    }

    public java.util.concurrent.CompletionStage<Rankings.Board> ranking(String key, PilotAccess access) {
        var skill = PokemonSkill.valueOf(key.toUpperCase(java.util.Locale.ROOT));
        if (config == null || ledger == null || !config.skillEnabled(skill)
                || skill.expansion() && config.modeFor(skill) != PokemonConfig.Mode.ACTIVE)
            return java.util.concurrent.CompletableFuture.failedFuture(new IllegalStateException("Pokémon indisponível"));
        return ledger.ranking(skill, access);
    }
    private PokemonUi adapter;

    public PokemonExtension() {
        compatible = FabricLoader.getInstance().getModContainer("cobblemon")
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString().equals("1.8.4+1.21.1"))
                .orElse(false);
        if (compatible) {
            ServerLifecycleEvents.SERVER_STARTED.register(this::start);
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
                if (adapter != null) adapter.tick();
            });
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
                if (adapter != null && level.getServer().isSameThread()) adapter.entityLoaded(entity);
            });
            ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
                if (success && adapter != null) adapter.reloadData();
            });
            ServerLifecycleEvents.SERVER_STOPPING.register(server -> stop());
        }
    }

    private static boolean minimalMod(ModContainer mod) {
        if (ActivityContexts.ACTIVITY_MODS.contains(mod.getMetadata().getId())) return false;
        var parent = mod.getContainingMod();
        if (parent.isPresent()) return minimalMod(parent.orElseThrow());
        return switch (mod.getMetadata().getId()) {
            case "java", "minecraft", "fabricloader", "fabric-api", "fabric-language-kotlin",
                 "cobblemon", "bigbangskills" -> true;
            default -> false;
        };
    }

    private static boolean researchMod(ModContainer mod) {
        var meta = mod.getMetadata();
        if (ClassicGate.researchProvider(meta.getId(), meta.getVersion().getFriendlyString())) return true;
        var parent = mod.getContainingMod();
        // Children of covered activity providers are not implicitly certified.
        return parent.isPresent() ? minimalMod(parent.orElseThrow()) : minimalMod(mod);
    }

    private void start(MinecraftServer server) {
        try {
            boolean minimal = FabricLoader.getInstance().getAllMods().stream().allMatch(PokemonExtension::minimalMod);
            boolean researchContext = FabricLoader.getInstance().getAllMods().stream().allMatch(PokemonExtension::researchMod);
            boolean publicBeta = PokemonExtension.class.getResource("/bigbangskills-public-test.marker") != null;
            boolean matched = false;
            if (publicBeta) {
                var missing = FieldPack.unavailable(id -> FabricLoader.getInstance().getModContainer(id)
                        .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse(null),
                        ClassicGate::researchProvider);
                matched = missing.isEmpty();
                if (!matched) LOG.warn("BigMon field disabled, missing or incompatible protection: {}", missing);
            }
            var loaded = PokemonConfig.load(Path.of("config", "bigbangskills", "pokemon.properties"), minimal,
                    researchContext, ClassicGate.access().restricted(), publicBeta, matched);
            if (loaded.mode() == PokemonConfig.Mode.OFF) return;
            if (loaded.hunter()) LOG.warn("Experimental capture XP enabled for testing. Player storage and XP can diverge after a crash.");
            var type = Class.forName(ADAPTER);
            var owners = loaded.testKeys()
                    ? ClassicGate.access().players() : java.util.Set.<UUID>of();
            ledger = new PokemonLedger(server.getWorldPath(LevelResource.ROOT).resolve("bigbangskills-pokemon.sqlite"),
                    owners, loaded.activeContext() && loaded.mode() == PokemonConfig.Mode.ACTIVE,
                    publicBeta && loaded.testKeys() && !ClassicGate.access().restricted());
            adapter = (PokemonUi) type.getConstructor(MinecraftServer.class, PokemonConfig.class, PokemonLedger.class)
                    .newInstance(server, loaded, ledger);
            config = loaded;
            LOG.info("BigBangSkills Pokémon mode={} adapter=1.8.4 activeContext={}", loaded.mode(), loaded.activeContext());
        } catch (ReflectiveOperationException | IOException | LinkageError | RuntimeException failure) {
            LOG.warn("BigBangSkills Pokémon unavailable", failure);
            stop();
        }
    }

    private void stop() {
        config = null;
        if (adapter != null) {
            try { adapter.close(); }
            catch (Exception failure) { LOG.warn("Could not close Pokémon subscriptions", failure); }
            adapter = null;
        }
        if (ledger != null) {
            ledger.close();
            ledger = null;
        }
    }

    public void addCommands(LiteralArgumentBuilder<CommandSourceStack> root) {
        if (!compatible) return;
        var pokemon = Commands.literal("pokemon").executes(c -> show(c.getSource(), null));
        for (var skill : PokemonSkill.values()) {
            var command = Commands.literal(skill.id).executes(c -> show(c.getSource(), skill));
            command.then(Commands.literal("diario").executes(c -> journal(c.getSource().getPlayerOrException(), skill, 1))
                    .then(Commands.argument("pagina", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 100000))
                            .executes(c -> journal(c.getSource().getPlayerOrException(), skill,
                                    com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "pagina")))));
            command.then(Commands.literal("caderno").executes(c -> adapter == null ? unavailable(c.getSource())
                    : adapter.book(c.getSource().getPlayerOrException(), skill, 1))
                    .then(Commands.argument("pagina", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 10000))
                            .executes(c -> adapter == null ? unavailable(c.getSource()) : adapter.book(
                                    c.getSource().getPlayerOrException(), skill,
                                    com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "pagina")))));
            if (skill == PokemonSkill.BOND || skill == PokemonSkill.EVOLUTIONIST) {
                command.then(Commands.literal(skill == PokemonSkill.BOND ? "dupla" : "guia")
                        .then(Commands.argument("espaco", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 6))
                                .executes(c -> {
                                    if (adapter == null || !config.skillEnabled(skill)) return unavailable(c.getSource());
                                    var player = c.getSource().getPlayerOrException();
                                    int slot = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "espaco") - 1;
                                    return skill == PokemonSkill.BOND ? adapter.choose(player, slot) : adapter.guide(player, slot);
                                })));
            }
            if (skill == PokemonSkill.BREEDER) {
                var slot = com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 6);
                command.then(Commands.literal("comparar")
                        .then(Commands.argument("primeiro", slot).then(Commands.argument("segundo", slot)
                                .executes(c -> compare(c, 0))
                                .then(Commands.argument("atributo", slot).executes(c -> compare(c,
                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "atributo")))))));
                for (String action : List.of("referencia", "conferir")) {
                    command.then(Commands.literal(action).then(Commands.argument("espaco", slot).executes(c -> {
                        if (adapter == null) return unavailable(c.getSource());
                        var owner = c.getSource().getPlayerOrException();
                        int index = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "espaco") - 1;
                        return action.equals("referencia") ? adapter.save(owner, null, index)
                                : adapter.compare(owner, index, -1, 0);
                    })));
                }
            }
            if (skill == PokemonSkill.RESEARCHER) {
                command.then(Commands.literal("fixar")
                        .then(Commands.argument("especie", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                                .executes(c -> adapter == null ? unavailable(c.getSource()) : adapter.save(
                                        c.getSource().getPlayerOrException(),
                                        net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "especie").toString(), -1))));
                command.then(Commands.literal("rota")
                        .then(Commands.argument("especie", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                                .executes(c -> adapter == null ? unavailable(c.getSource()) : adapter.route(
                                        c.getSource().getPlayerOrException(),
                                        net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "especie").toString()))));
            }
            if (skill == PokemonSkill.TRAINER) {
                command.then(Commands.literal("acampar")
                        .then(Commands.argument("espaco", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 6))
                                .executes(c -> adapter == null ? unavailable(c.getSource()) : adapter.camp(
                                        c.getSource().getPlayerOrException(),
                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "espaco") - 1))));
            }
            if (skill == PokemonSkill.HUNTER) {
                command.then(Commands.literal("pulso").executes(c -> adapter == null
                        ? unavailable(c.getSource()) : adapter.pulse(c.getSource().getPlayerOrException())));
            }
            pokemon.then(command);
        }
        pokemon.then(Commands.literal("chaves").executes(c -> show(c.getSource(), null, true)));
        root.then(pokemon);
    }

    public void addAdminCommands(LiteralArgumentBuilder<CommandSourceStack> root) {
        if (!compatible) return;
        root.then(Commands.literal("pokemon").then(Commands.literal("contexto")
                .then(Commands.argument("jogador", EntityArgument.player()).executes(command -> {
                    var source = command.getSource();
                    if (adapter == null) return unavailable(source);
                    var player = EntityArgument.getPlayer(command, "jogador");
                    adapter.context(player).forEach(line -> source.sendSystemMessage(line(line)));
                    var store = ledger;
                    source.sendSystemMessage(line(store.diagnostics()));
                    store.pendingCaptures(player.getUUID()).whenComplete((count, error) -> source.getServer().execute(() -> {
                        if (store == ledger) source.sendSystemMessage(line(error == null
                                ? "Entregas sem recibo para diagnóstico · " + count : "Falha ao consultar entregas."));
                    }));
                    return 1;
                }))));
    }

    private int unavailable(CommandSourceStack source) {
        source.sendSystemMessage(line("Habilidades Pokémon indisponíveis."));
        return 0;
    }

    private int compare(com.mojang.brigadier.context.CommandContext<CommandSourceStack> c, int stat)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (adapter == null) return unavailable(c.getSource());
        return adapter.compare(c.getSource().getPlayerOrException(),
                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "primeiro") - 1,
                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "segundo") - 1, stat);
    }

    private int journal(ServerPlayer player, PokemonSkill skill, int page) {
        loadJournal(player, skill, page, rows -> {
            player.sendSystemMessage(line(skill.label + " · Diário · " + page));
            rows.summary().forEach(text -> player.sendSystemMessage(line(text)));
            rows.entries().forEach(text -> player.sendSystemMessage(line(text)));
            if (rows.entries().isEmpty()) player.sendSystemMessage(line("Sem registros nesta página."));
            if (rows.more()) player.sendSystemMessage(line("Próxima página · /skills pokemon " + skill.id + " diario " + (page + 1)));
        });
        return 1;
    }

    private void loadJournal(ServerPlayer player, PokemonSkill skill, int page,
                             Consumer<com.bigbangcraft.bigbangskills.platform.SkillsMenu.Journal> reply) {
        var store = ledger;
        var server = player.getServer();
        if (store == null || server == null || adapter == null || !ClassicGate.access().admits(player.getUUID())) {
            reply.accept(new com.bigbangcraft.bigbangskills.platform.SkillsMenu.Journal(
                    List.of("Diário indisponível no momento."), List.of(), false));
            return;
        }
        store.journal(player.getUUID(), skill, page, java.time.Instant.now()).whenComplete((rows, error) ->
                server.execute(() -> {
                    if (ledger != store || server.getPlayerList().getPlayer(player.getUUID()) != player
                            || !ClassicGate.access().admits(player.getUUID())) return;
                    if (error != null) {
                        reply.accept(new com.bigbangcraft.bigbangskills.platform.SkillsMenu.Journal(
                                List.of("Diário indisponível no momento."), List.of(), false));
                        return;
                    }
                    var status = new java.util.ArrayList<>(rows.summary());
                    String last = adapter.lastResult(player, skill);
                    if (!last.isEmpty()) status.add("Última ação · " + last);
                    reply.accept(new com.bigbangcraft.bigbangskills.platform.SkillsMenu.Journal(status, rows.entries(), rows.more()));
                }));
    }

    /** Read-only snapshot. Never initialize or mutate the adapter from a menu. */
    public void menu(ServerPlayer player, Consumer<List<Track>> reply) {
        var current = config;
        var storage = ledger;
        var server = player.getServer();
        UUID id = player.getUUID();
        if (current == null || storage == null || !ClassicGate.access().admits(id)) {
            reply.accept(List.of());
            return;
        }
        storage.view(id).whenComplete((rows, failure) -> server.execute(() -> {
            if (server.getPlayerList().getPlayer(id) != player) return;
            if (failure != null || config != current || !ClassicGate.access().admits(id)) {
                reply.accept(List.of());
                return;
            }
            boolean field = current.activeContext() && current.mode() == PokemonConfig.Mode.ACTIVE
                    && adapter != null && adapter.fieldAvailable(player);
            reply.accept(java.util.Arrays.stream(PokemonSkill.values()).map(skill -> {
                int xp = rows.xp().getOrDefault(skill, 0);
                int level = PokemonSkill.level(xp);
                String status = !current.skillEnabled(skill) ? "Desativada"
                        : !field || current.modeFor(skill) != PokemonConfig.Mode.ACTIVE
                        ? "Somente observação" : "Piloto";
                String resource = switch (skill) {
                    case EVOLUTIONIST -> "Linhagens e requisitos · /skills pokemon evolutionist guia <1-6>";
                    case POKEANGLER -> "Diário de pesca, iscas e biomas · /skills pokemon pokeangler";
                    case BOND -> "Defina o parceiro · /skills pokemon bond dupla <1-6>";
                    case HUNTER -> !current.pulse() || !field || !current.hunter() ? "Pulso indisponível."
                            : "Pulso · Nv. 10 · Recarga de 8 min. Duas tentativas, três no nível 30. /skills pokemon hunter pulso";
                    case TRAINER -> !current.camp() || !field || !current.trainer() ? "Acampamento indisponível."
                            : "Até 60 s após vencer em campo, escolha um participante vivo e ferido. Recarga de 15 min. /skills pokemon trainer acampar <1-6>";
                    case RESEARCHER -> !current.fieldRoute() || !field || !current.researcher() ? "Rotas indisponíveis."
                            : "Após a primeira ficha, consulte habitats. Mais pistas nos níveis 5, 10 e 15. /skills pokemon researcher rota <espécie>";
                    case BREEDER -> !current.compareIvs() || !current.breeder() || adapter == null ? "Comparação de IVs indisponível."
                            : "Escolha dois espaços da equipe para comparar IVs. /skills pokemon breeder comparar <1-6> <1-6>";
                };
                return new Track(skill.id, skill.label, status, skill.guide(), resource, current.testKeys(),
                        level, xp, PokemonSkill.threshold(level),
                        level == 50 ? null : PokemonSkill.threshold(level + 1),
                        (page, callback) -> loadJournal(player, skill, page, callback));
            }).toList());
        }));
    }

    public void appendLink(ServerPlayer player) {
        if (config != null && ClassicGate.access().admits(player.getUUID())) {
            player.sendSystemMessage(line("[Pokémon] /skills pokemon")
                    .withStyle(style -> style.withClickEvent(new net.minecraft.network.chat.ClickEvent(
                            net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/skills pokemon"))));
        }
    }

    private int show(CommandSourceStack source, PokemonSkill selected) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return show(source, selected, false);
    }

    private int show(CommandSourceStack source, PokemonSkill selected, boolean keysOnly)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = source.getPlayerOrException();
        if (!ClassicGate.access().admits(player.getUUID())) return unavailable(source);
        var current = config;
        var storage = ledger;
        if (current == null || storage == null || (keysOnly && !current.testKeys())) {
            source.sendSystemMessage(line("Habilidades Pokémon indisponíveis."));
            return 0;
        }
        UUID id = player.getUUID();
        var server = source.getServer();
        storage.view(id).whenComplete((rows, failure) -> server.execute(() -> {
            if (server.getPlayerList().getPlayer(id) != player || config != current) return;
            if (failure != null) {
                player.sendSystemMessage(line("Progresso Pokémon temporariamente indisponível."));
                return;
            }
            boolean field = current.activeContext() && current.mode() == PokemonConfig.Mode.ACTIVE
                    && adapter != null && adapter.fieldAvailable(player);
            if (current.testKeys() && selected == null) {
                String state = field ? "sem resgate" : "somente consulta";
                player.sendSystemMessage(line("Chaves de teste · " + state
                        + " · teste1 " + rows.teste1() + " · teste2 " + rows.teste2()
                        + " · marcas " + rows.marks() + "/7"));
                if (keysOnly) return;
            }
            player.sendSystemMessage(line("Pokémon · " + (field ? current.mode().label : "somente observação")));
            for (PokemonSkill skill : PokemonSkill.values()) {
                if (selected != null && skill != selected) continue;
                int xp = rows.xp().getOrDefault(skill, 0);
                int level = PokemonSkill.level(xp);
                int next = level == 50 ? 0 : PokemonSkill.threshold(level + 1) - xp;
                String state = !current.skillEnabled(skill) ? " · desativada"
                        : !field
                            || current.modeFor(skill) != PokemonConfig.Mode.ACTIVE ? " · somente observação" : "";
                player.sendSystemMessage(line(skill.label + " · nível " + level
                        + " · " + xp + " XP" + (level == 50 ? " · nível máximo" : " · faltam " + next + " XP") + state));
            }
            if (selected != null) {
                player.sendSystemMessage(line(selected.guide()));
                player.sendSystemMessage(line("Por habilidade, até 2 ações com XP em 60 s e 720 XP ao dia."));
                if (selected != PokemonSkill.BREEDER && !selected.expansion())
                    player.sendSystemMessage(line("Todas as espécies e variantes · exige encontro de origem confirmada."));
                if (current.testKeys() && (selected == PokemonSkill.TRAINER || selected == PokemonSkill.RESEARCHER))
                    player.sendSystemMessage(line("Até 1 marca por minuto. 7 marcas dão uma chave virtual de teste, sem resgate."));
            }
            if (selected != null) {
                journal(player, selected, 1);
                if (selected != PokemonSkill.HUNTER)
                    player.sendSystemMessage(line("Caderno pessoal · /skills pokemon " + selected.id + " caderno"));
            }
            if (selected == PokemonSkill.RESEARCHER && current.clues()) {
                player.sendSystemMessage(line(rows.habitats().isEmpty()
                        ? "Atlas · registre uma observação válida para consultar seus habitats."
                        : "Atlas · habitats das fichas confirmadas: " + String.join(", ", rows.habitats().stream().limit(6).toList())));
            }
        }));
        return 1;
    }
}
