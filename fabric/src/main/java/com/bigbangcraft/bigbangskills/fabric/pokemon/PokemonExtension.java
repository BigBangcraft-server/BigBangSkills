package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.io.IOException;
import java.util.UUID;

public final class PokemonExtension {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(PokemonExtension.class);
    private static final String ADAPTER = "com.bigbangcraft.bigbangskills.fabric.pokemon.Cobblemon184";
    private final boolean compatible;
    private PokemonConfig config;
    private PokemonLedger ledger;
    private AutoCloseable adapter;

    public PokemonExtension() {
        compatible = FabricLoader.getInstance().getModContainer("cobblemon")
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString().equals("1.8.4+1.21.1"))
                .orElse(false);
        if (compatible) {
            ServerLifecycleEvents.SERVER_STARTED.register(this::start);
            ServerLifecycleEvents.SERVER_STOPPING.register(server -> stop());
        }
    }

    private void start(MinecraftServer server) {
        try {
            var loaded = PokemonConfig.load(Path.of("config", "bigbangskills", "pokemon.properties"));
            if (loaded.mode() == PokemonConfig.Mode.OFF) return;
            var type = Class.forName(ADAPTER);
            ledger = new PokemonLedger(server.getWorldPath(LevelResource.ROOT).resolve("bigbangskills-pokemon.sqlite"));
            adapter = (AutoCloseable) type.getConstructor(MinecraftServer.class, PokemonConfig.class, PokemonLedger.class)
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
            pokemon.then(Commands.literal(skill.id).executes(c -> show(c.getSource(), skill)));
        }
        root.then(pokemon);
    }

    public void appendLink(ServerPlayer player) {
        if (config != null) {
            player.sendSystemMessage(Component.literal("[Pokémon] /skills pokemon")
                    .withStyle(style -> style.withClickEvent(new net.minecraft.network.chat.ClickEvent(
                            net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/skills pokemon"))));
        }
    }

    private int show(CommandSourceStack source, PokemonSkill selected) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = source.getPlayerOrException();
        var current = config;
        var storage = ledger;
        if (current == null || storage == null) {
            source.sendSystemMessage(Component.literal("Skills Pokémon indisponíveis."));
            return 0;
        }
        UUID id = player.getUUID();
        var server = source.getServer();
        storage.view(id).whenComplete((rows, failure) -> server.execute(() -> {
            if (server.getPlayerList().getPlayer(id) != player || config != current) return;
            if (failure != null) {
                player.sendSystemMessage(Component.literal("Progresso Pokémon temporariamente indisponível."));
                return;
            }
            player.sendSystemMessage(Component.literal("Pokémon · " + current.mode().label));
            for (PokemonSkill skill : PokemonSkill.values()) {
                if (selected != null && skill != selected) continue;
                int xp = rows.xp().getOrDefault(skill, 0);
                int level = PokemonSkill.level(xp);
                int next = level == 50 ? 0 : PokemonSkill.threshold(level + 1) - xp;
                String state = current.skillEnabled(skill) ? "" : " · fonte suspensa";
                player.sendSystemMessage(Component.literal(skill.label + " · nível " + level
                        + " · " + xp + " XP · faltam " + next + state));
            }
            if (selected == PokemonSkill.RESEARCHER && current.clues()) {
                player.sendSystemMessage(Component.literal(rows.habitats().isEmpty()
                        ? "Atlas · registre uma observação válida para consultar seus habitats."
                        : "Atlas · habitats das fichas confirmadas: " + String.join(", ", rows.habitats())));
            }
        }));
        return 1;
    }
}
