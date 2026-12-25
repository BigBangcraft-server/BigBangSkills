package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleEndedEvent;
import com.cobblemon.mod.common.api.events.entity.SpawnEvent;
import com.cobblemon.mod.common.api.events.pokedex.scanning.PokemonScannedEvent;
import com.cobblemon.mod.common.api.events.pokemon.HatchEggEvent;
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent;
import com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress;
import com.cobblemon.mod.common.api.reactive.Observable;
import com.cobblemon.mod.common.api.reactive.ObservableSubscription;
import com.cobblemon.mod.common.api.spawning.spawner.PlayerSpawner;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.GameType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.EnumMap;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

public final class Cobblemon184 implements PokemonUi {
    private static final Logger LOG = LoggerFactory.getLogger(Cobblemon184.class);
    // Explicit ordinary species accepted for the first field observation trial.
    private static final Set<String> COMMON = Set.of("cobblemon:weedle", "cobblemon:caterpie",
            "cobblemon:pidgey", "cobblemon:rattata", "cobblemon:zigzagoon", "cobblemon:wooper",
            "cobblemon:magikarp", "cobblemon:sentret", "cobblemon:hoothoot", "cobblemon:starly",
            "cobblemon:patrat", "cobblemon:pidove", "cobblemon:bidoof", "cobblemon:wurmple");
    private record Encounter(UUID pokemon, String species, String biome) {}
    private final MinecraftServer server;
    private final PokemonConfig config;
    private final PokemonLedger ledger;
    private final List<ObservableSubscription<?>> subscriptions = new ArrayList<>();
    private final WeakHashMap<PokemonEntity, Encounter> natural = new WeakHashMap<>();
    private final EnumMap<PokemonSkill, Long> seen = new EnumMap<>(PokemonSkill.class);
    private boolean disabled;

    public Cobblemon184(MinecraftServer server, PokemonConfig config, PokemonLedger ledger) {
        this.server = server;
        this.config = config;
        this.ledger = ledger;
        try {
            listen(CobblemonEvents.POKEMON_ENTITY_SPAWN, this::spawn);
            listen(CobblemonEvents.POKEMON_SCANNED, this::scan);
            listen(CobblemonEvents.POKEMON_CAPTURED, this::capture);
            listen(CobblemonEvents.BATTLE_ENDED, this::battle);
            listen(CobblemonEvents.HATCH_EGG_POST, this::hatch);
        } catch (RuntimeException | LinkageError failure) {
            close();
            throw failure;
        }
    }

    private <T> void listen(Observable<T> stream, Consumer<T> consumer) {
        subscriptions.add(stream.subscribe((Consumer<T>) event -> {
            if (disabled || !server.isSameThread()) return;
            try { consumer.accept(event); }
            catch (RuntimeException | LinkageError failure) {
                disabled = true;
                LOG.warn("Pokémon event processing suspended for this session", failure);
            }
        }));
    }

    private void spawn(SpawnEvent<PokemonEntity> event) {
        var entity = event.getEntity();
        if (!config.activeContext() || !(event.getSpawner() instanceof PlayerSpawner)
                || entity.level().dimension() != Level.OVERWORLD || !ordinary(entity.getPokemon())) return;
        var biome = entity.level().getBiome(entity.blockPosition()).unwrapKey();
        biome.ifPresent(key -> natural.put(entity,
                new Encounter(entity.getPokemon().getUuid(), species(entity.getPokemon()), key.location().toString())));
    }

    private void scan(PokemonScannedEvent event) {
        var player = event.getPlayer();
        if (!online(player) || !observed(PokemonSkill.RESEARCHER)) return;
        if (config.mode() != PokemonConfig.Mode.ACTIVE || !config.activeContext()
                || !(event.getScannedEntity() instanceof PokemonEntity entity)
                || player.level().dimension() != Level.OVERWORLD || entity.level() != player.level() || !entity.isAlive() || !ordinary(entity.getPokemon())
                || !player.hasLineOfSight(entity) || player.distanceToSqr(entity) > 32 * 32
                || event.getScannedPokemonEntityData().getDisguise() != null
                || event.getScannedPokemonEntityData().getPokemon() != entity.getPokemon()
                || Cobblemon.INSTANCE.getBattleRegistry().getBattleByParticipatingPlayer(player) != null) return;
        var encounter = natural.get(entity);
        if (encounter == null || !encounter.pokemon().equals(entity.getPokemon().getUuid())
                || !encounter.species().equals(species(entity.getPokemon()))) return;
        var dex = Cobblemon.INSTANCE.getPlayerDataManager().getPokedexData(player);
        if (dex.getHighestKnowledgeForSpecies(entity.getPokemon().getSpecies().getResourceIdentifier())
                == PokedexEntryProgress.UNREGISTERED) return;
        var action = new PokemonLedger.Action("scan/" + player.getUUID() + "/" + encounter.pokemon(),
                PokemonSkill.RESEARCHER, player.getUUID(), encounter.pokemon(),
                encounter.species(), encounter.biome(), Instant.now());
        ledger.submit(action).whenComplete((result, failure) -> {
            if (failure != null) {
                LOG.warn("Pokémon field receipt could not be confirmed", failure);
            } else if (result == PokemonLedger.Result.APPLIED) {
                server.execute(() -> {
                    if (online(player)) player.sendSystemMessage(Component.literal("Ficha de campo registrada."));
                });
            }
        });
    }

    private void capture(PokemonCapturedEvent event) {
        if (online(event.getPlayer())) observed(PokemonSkill.HUNTER);
        // Proof of the debited ball and authoritative settled storage is still required.
    }

    private void battle(BattleEndedEvent event) {
        if (event.getWasVictory() && event.isPvW() && !event.getWasCapture()
                && !event.getWasForfeit() && !event.getWasFled() && !event.getWasStopped()) {
            observed(PokemonSkill.TRAINER);
        }
        // Victory alone does not prove a manual action, permitted arena or original opponent.
    }

    private void hatch(HatchEggEvent.Post event) {
        if (event.getPlayer() != null && online(event.getPlayer())) observed(PokemonSkill.BREEDER);
        // Never infer a serial from the offspring UUID.
    }

    private boolean observed(PokemonSkill skill) {
        if (!config.skillEnabled(skill)) return false;
        long count = seen.merge(skill, 1L, Long::sum);
        if (count == 1) LOG.info("Pokémon observed first {} signal; signal alone grants no XP", skill.id);
        return true;
    }

    private boolean online(ServerPlayer player) {
        return player.getServer() == server && server.getPlayerList().getPlayer(player.getUUID()) == player
                && player.getClass() == ServerPlayer.class && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL;
    }

    private static String species(Pokemon pokemon) {
        return pokemon.getSpecies().getResourceIdentifier().toString();
    }

    private static boolean ordinary(Pokemon pokemon) {
        return pokemon.isWild() && pokemon.getOwnerUUID() == null && !pokemon.getShiny()
                && !pokemon.isLegendary() && !pokemon.isMythical() && !pokemon.isUltraBeast()
                && COMMON.contains(species(pokemon));
    }

    @Override public List<String> compare(ServerPlayer player, int first, int second) {
        if (disabled || !config.activeContext() || !online(player)
                || Cobblemon.INSTANCE.getBattleRegistry().getBattleByParticipatingPlayer(player) != null) {
            return List.of("Comparação disponível fora de atividades protegidas.");
        }
        if (first == second) return List.of("Selecione dois espaços diferentes da equipe.");
        var party = Cobblemon.INSTANCE.getStorage().getParty(player);
        var a = party.get(first);
        var b = party.get(second);
        if (a == null || b == null || !player.getUUID().equals(a.getOwnerUUID())
                || !player.getUUID().equals(b.getOwnerUUID())) {
            return List.of("Selecione dois Pokémon próprios na equipe permanente.");
        }
        var stats = com.cobblemon.mod.common.api.pokemon.stats.Stats.class;
        var keys = List.of("HP", "ATTACK", "DEFENCE", "SPECIAL_ATTACK", "SPECIAL_DEFENCE", "SPEED");
        var names = List.of("HP", "Ataque", "Defesa", "Ataque especial", "Defesa especial", "Velocidade");
        List<String> rows = new ArrayList<>();
        rows.add("Comparação de IVs · espaços " + (first + 1) + " e " + (second + 1));
        for (int i = 0; i < keys.size(); i++) {
            var key = Enum.valueOf(stats, keys.get(i));
            rows.add(names.get(i) + " · " + a.getIvs().get(key) + " / " + b.getIvs().get(key));
        }
        return rows;
    }

    @Override public void close() {
        disabled = true;
        subscriptions.forEach(ObservableSubscription::unsubscribe);
        subscriptions.clear();
        natural.clear();
        if (!seen.isEmpty()) LOG.info("Pokémon signals observed: {}", seen);
    }
}
