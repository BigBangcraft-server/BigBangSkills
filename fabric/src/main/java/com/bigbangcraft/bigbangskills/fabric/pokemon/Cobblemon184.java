package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleEndedEvent;
import com.cobblemon.mod.common.api.events.entity.SpawnEvent;
import com.cobblemon.mod.common.api.events.pokedex.scanning.PokemonScannedEvent;
import com.cobblemon.mod.common.api.events.pokemon.HatchEggEvent;
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent;
import com.cobblemon.mod.common.api.events.pokeball.ThrownPokeballHitEvent;
import com.cobblemon.mod.common.api.events.battles.BattleStartedEvent;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.actor.PokemonBattleActor;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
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
import java.util.Map;
import java.util.HashMap;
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
    private record CaptureAttempt(ServerPlayer player, Pokemon pokemon, Encounter encounter, long tick) {}
    private record WildBattle(PlayerBattleActor player, PokemonBattleActor opponent, Encounter encounter,
                              int opponentLevel, Map<UUID, Integer> levels) {}
    private final MinecraftServer server;
    private final PokemonConfig config;
    private final PokemonLedger ledger;
    private final List<ObservableSubscription<?>> subscriptions = new ArrayList<>();
    private final WeakHashMap<PokemonEntity, Encounter> natural = new WeakHashMap<>();
    private final WeakHashMap<EmptyPokeBallEntity, CaptureAttempt> captures = new WeakHashMap<>();
    private final WeakHashMap<PokemonBattle, WildBattle> battles = new WeakHashMap<>();
    private final EnumMap<PokemonSkill, Long> seen = new EnumMap<>(PokemonSkill.class);
    private boolean disabled;

    public Cobblemon184(MinecraftServer server, PokemonConfig config, PokemonLedger ledger) {
        this.server = server;
        this.config = config;
        this.ledger = ledger;
        try {
            listen(CobblemonEvents.POKEMON_ENTITY_SPAWN, this::spawn);
            listen(CobblemonEvents.POKEMON_SCANNED, this::scan);
            listen(CobblemonEvents.THROWN_POKEBALL_HIT, this::hit);
            listen(CobblemonEvents.BATTLE_STARTED_POST, this::battleStart);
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
        if (event.isCanceled() || !config.activeContext() || !(event.getSpawner() instanceof PlayerSpawner)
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
        submit(PokemonSkill.RESEARCHER, "scan/" + player.getUUID() + "/" + encounter.pokemon(),
                player, encounter, "Ficha de campo registrada.");
    }

    private void hit(ThrownPokeballHitEvent event) {
        var ball = event.getPokeBall();
        var target = event.getPokemon();
        if (!(ball.getOwner() instanceof ServerPlayer player) || !eligible(player, PokemonSkill.HUNTER)
                || event.isCanceled() || player.level() != ball.level() || player.level() != target.level()
                || Cobblemon.INSTANCE.getBattleRegistry().getBattleByParticipatingPlayer(player) != null
                || !ball.getPokeBall().getName().getNamespace().equals("cobblemon")) return;
        var encounter = currentEncounter(target);
        if (encounter == null) return;
        captures.putIfAbsent(ball, new CaptureAttempt(player, target.getPokemon(), encounter,
                player.level().getGameTime()));
    }

    private void capture(PokemonCapturedEvent event) {
        var player = event.getPlayer();
        if (online(player)) observed(PokemonSkill.HUNTER);
        var ball = event.getPokeBallEntity();
        var attempt = captures.remove(ball);
        var pokemon = event.getPokemon();
        if (attempt == null || attempt.player() != player || attempt.pokemon() != pokemon
                || !eligible(player, PokemonSkill.HUNTER) || ball.getOwner() != player
                || player.level() != ball.level() || !player.getUUID().equals(pokemon.getOwnerUUID())
                || player.level().getGameTime() - attempt.tick() > 300
                || !attempt.encounter().pokemon().equals(pokemon.getUuid())
                || !attempt.encounter().species().equals(species(pokemon))
                || Cobblemon.INSTANCE.getBattleRegistry().getBattleByParticipatingPlayer(player) != null) return;
        var storage = Cobblemon.INSTANCE.getStorage();
        if (storage.getParty(player).get(pokemon.getUuid()) != pokemon
                && storage.getPC(player).get(pokemon.getUuid()) != pokemon) return;
        natural.remove(ball.getCapturingPokemon());
        submit(PokemonSkill.HUNTER, "capture/" + pokemon.getUuid(), player, attempt.encounter(),
                "Captura de campo registrada.");
    }

    private void battleStart(BattleStartedEvent.Post event) {
        var battle = event.getBattle();
        if (!config.trainerCredit() || !battle.isPvW() || battle.getPlayers().size() != 1) return;
        var player = battle.getPlayers().getFirst();
        if (!eligible(player, PokemonSkill.TRAINER)
                || !(battle.getActor(player) instanceof PlayerBattleActor actor)) return;
        PokemonBattleActor opponent = null;
        int actors = 0;
        for (var member : battle.getActors()) {
            actors++;
            if (member instanceof PokemonBattleActor wild) opponent = wild;
        }
        if (actors != 2 || opponent == null || opponent.getEntity() == null
                || opponent.getEntity().level() != player.level()) return;
        var encounter = currentEncounter(opponent.getEntity());
        if (encounter == null) return;
        var party = Cobblemon.INSTANCE.getStorage().getParty(player);
        Map<UUID, Integer> levels = new HashMap<>();
        for (var entry : actor.getPokemonList()) {
            var original = entry.getOriginalPokemon();
            if (party.get(entry.getUuid()) == original && player.getUUID().equals(original.getOwnerUUID())) {
                levels.put(entry.getUuid(), original.getLevel());
            }
        }
        battles.putIfAbsent(battle, new WildBattle(actor, opponent, encounter,
                opponent.getPokemon().getOriginalPokemon().getLevel(), Map.copyOf(levels)));
    }

    private void battle(BattleEndedEvent event) {
        var battle = event.getBattle();
        var proof = battles.remove(battle);
        if (!event.getWasVictory() || !event.isPvW() || event.getWasCapture()
                || event.getWasForfeit() || event.getWasFled() || event.getWasStopped()) return;
        observed(PokemonSkill.TRAINER);
        if (!config.trainerCredit()) return;
        if (proof == null) {
            LOG.info("Pokémon trainer pilot rejected victory: no original natural encounter");
            return;
        }
        if (battle.getTurn() < 1 || !battle.getWinners().contains(proof.player())
                || !battle.getLosers().contains(proof.opponent())) {
            LOG.info("Pokémon trainer pilot rejected victory: incomplete outcome");
            return;
        }
        var player = proof.player().getEntity();
        if (player == null || !eligible(player, PokemonSkill.TRAINER)) return;
        var opponent = proof.opponent().getPokemon();
        if (opponent.getHealth() > 0 || !proof.encounter().pokemon().equals(opponent.getUuid())) {
            LOG.info("Pokémon trainer pilot rejected victory: opponent identity or faint");
            return;
        }
        var party = Cobblemon.INSTANCE.getStorage().getParty(player);
        int highest = proof.player().getPokemonList().stream()
                .filter(entry -> entry.getFacedOpponents().contains(opponent))
                .filter(entry -> party.get(entry.getUuid()) == entry.getOriginalPokemon()
                        && player.getUUID().equals(entry.getOriginalPokemon().getOwnerUUID()))
                .mapToInt(entry -> proof.levels().getOrDefault(entry.getUuid(), 0)).max().orElse(0);
        boolean move = performedMove(battle, proof.player().getShowdownId());
        if (highest == 0 || proof.opponentLevel() * 5 < highest * 3 || !move) {
            LOG.info("Pokémon trainer pilot rejected victory: participating level={}, opponent level={}, move={}",
                    highest, proof.opponentLevel(), move);
            return;
        }
        submit(PokemonSkill.TRAINER, "battle/" + battle.getBattleId() + "/" + player.getUUID(),
                player, proof.encounter(), "Vitória de campo registrada.");
    }

    private static boolean performedMove(PokemonBattle battle, String side) {
        String prefix = "|move|" + side;
        return battle.getShowdownMessages().stream().flatMap(String::lines).anyMatch(line ->
                line.startsWith(prefix) && line.length() > prefix.length()
                        && line.startsWith(prefix + "a: ")
                        && !line.contains("|Struggle|"));
    }

    private Encounter currentEncounter(PokemonEntity entity) {
        var encounter = natural.get(entity);
        var pokemon = entity.getPokemon();
        return entity.isAlive() && ordinary(pokemon) && encounter != null
                && encounter.pokemon().equals(pokemon.getUuid()) && encounter.species().equals(species(pokemon))
                ? encounter : null;
    }

    private boolean eligible(ServerPlayer player, PokemonSkill skill) {
        return config.mode() == PokemonConfig.Mode.ACTIVE && config.activeContext()
                && config.skillEnabled(skill) && online(player) && player.level().dimension() == Level.OVERWORLD;
    }

    private void submit(PokemonSkill skill, String root, ServerPlayer player, Encounter encounter, String feedback) {
        var action = new PokemonLedger.Action(root, skill, player.getUUID(), encounter.pokemon(),
                encounter.species(), encounter.biome(), Instant.now());
        ledger.submit(action).whenComplete((result, failure) -> {
            if (failure != null) LOG.warn("Pokémon field receipt could not be confirmed", failure);
            else if (result == PokemonLedger.Result.CONFLICT) LOG.warn("Conflicting Pokémon field receipt for {}", skill.id);
            else if (result == PokemonLedger.Result.APPLIED) server.execute(() -> {
                if (online(player)) player.sendSystemMessage(Component.literal(feedback));
            });
        });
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
        captures.clear();
        battles.clear();
        if (!seen.isEmpty()) LOG.info("Pokémon signals observed: {}", seen);
    }
}
