package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.bigbangcraft.bigbangskills.platform.ClassicGate;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import net.minecraft.resources.ResourceLocation;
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
import java.time.Duration;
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
    private record Encounter(UUID pokemon, String species, String biome, PokemonLedger.Details details) {
        Encounter withFact(String fact, String partner) {
            return new Encounter(pokemon, species, biome, new PokemonLedger.Details(details.variant(), fact, partner));
        }
    }
    private static Encounter encounter(Pokemon p, String biome) {
        return new Encounter(p.getUuid(), species(p), biome,
                new PokemonLedger.Details(p.getForm().getName() + (p.getShiny() ? " ★" : ""), "", ""));
    }
    private final List<Runnable> endOfTick = new ArrayList<>();
    private final Map<ServerPlayer, UUID> chosen = new WeakHashMap<>();
    private record Friendship(ServerPlayer owner, int before, int proposed) {}
    private final Map<Pokemon, Friendship> friendship = new HashMap<>();
    private record CaptureAttempt(ServerPlayer player, Pokemon pokemon, Encounter encounter, long tick, PokemonBattle battle) {}
    private final CaptureJoin<PokemonBattle, CaptureAttempt> captureJoin = new CaptureJoin<>();
    private record WildBattle(ServerPlayer session, PlayerBattleActor player, PokemonBattleActor opponent, PokemonEntity target, Encounter encounter,
                              int opponentLevel, Map<UUID, Integer> levels, UUID selected) {}
    private record Pulse(ServerPlayer player, int level, int expiresAt, UUID target, int remaining) {}
    private record CampOffer(ServerPlayer player, String root, Set<UUID> partners, int expiresAt) {}
    private record Rest(ServerPlayer player, Pokemon pokemon, String root,
                        net.minecraft.world.phys.Vec3 position, float playerHp, int pokemonHp, int readyAt) {}
    private static final com.cobblemon.mod.common.api.item.HealingSource CAMP_HEAL =
            new com.cobblemon.mod.common.api.item.HealingSource() {};
    private final Map<UUID, Pulse> pulses = new HashMap<>();
    private final Set<EmptyPokeBallEntity> pulseBalls = java.util.Collections.newSetFromMap(new WeakHashMap<>());
    private final Map<UUID, CampOffer> campOffers = new HashMap<>();
    private final Map<UUID, Rest> rests = new HashMap<>();
    private final Set<Rest> finishingRests = new java.util.HashSet<>();
    private final MinecraftServer server;
    private final PokemonConfig config;
    private final PokemonLedger ledger;
    private final ActivityContexts activities;
    private final List<ObservableSubscription<?>> subscriptions = new ArrayList<>();
    private final WeakHashMap<PokemonEntity, String> restorable = new WeakHashMap<>();
    private final Set<PokemonEntity> scheduled = java.util.Collections.newSetFromMap(new WeakHashMap<>());
    private final WeakHashMap<PokemonEntity, Encounter> natural = new WeakHashMap<>();
    private final WeakHashMap<EmptyPokeBallEntity, CaptureAttempt> captures = new WeakHashMap<>();
    private final ActivityProbe.Spectators<PokemonBattle> spectators = new ActivityProbe.Spectators<>();
    private final WeakHashMap<PokemonBattle, WildBattle> battles = new WeakHashMap<>();
    private final EnumMap<PokemonSkill, Long> seen = new EnumMap<>(PokemonSkill.class);
    private enum Rejection {
        FORMAT, INELIGIBLE, ACTOR, TARGET_CONTEXT, OUTSIDE_CATALOG, NO_SPAWN_RECORD, CHANGED_CONTEXT,
        NO_PROOF, INCOMPLETE, NOT_FAINTED_OR_CHANGED, NO_PARTICIPANT, LEVEL, NO_MOVE, HIT_CONTEXT, HIT_OUTSIDE_CATALOG, HIT_NO_SPAWN_RECORD,
        CAPTURE_WITHOUT_HIT, CAPTURE_CONTEXT_OR_IDENTITY, CAPTURE_NOT_STORED
    }
    private final EnumMap<Rejection, Long> rejected = new EnumMap<>(Rejection.class);
    private final WeakHashMap<ServerPlayer, Integer> nextLimitNotice = new WeakHashMap<>();
    private boolean disabled;
    private final Set<String> failedSignals = new java.util.TreeSet<>();

    private <T> void optional(String id, Observable<T> stream, Consumer<T> action) {
        listen(stream, value -> guard(id, () -> action.accept(value)));
    }

    private void guard(String id, Runnable action) {
        if (failedSignals.contains(id)) return;
        try { action.run(); }
        catch (RuntimeException | LinkageError failure) {
            failedSignals.add(id);
            LOG.warn("Sinal Pokémon suspenso nesta sessão · {}", id, failure);
        }
    }

    private final Map<ServerPlayer, EnumMap<PokemonSkill, String>> outcomes = new WeakHashMap<>();
    private final Map<String, List<com.cobblemon.mod.common.api.spawning.detail.PokemonSpawnDetail>> routes = new HashMap<>();
    private boolean indexed;

    private void outcome(ServerPlayer player, PokemonSkill skill, String text) {
        outcomes.computeIfAbsent(player, ignored -> new EnumMap<>(PokemonSkill.class)).put(skill, text);
    }

    @Override public String lastResult(ServerPlayer player, PokemonSkill skill) {
        var rows = outcomes.get(player);
        return rows == null ? "" : rows.getOrDefault(skill, "");
    }

    @Override public void reloadData() {
        routes.clear();
        indexed = false;
    }


    private void reject(Rejection reason) {
        long count = rejected.merge(reason, 1L, Long::sum);
        if (count == 1 || count % 100 == 0) LOG.info("Pokémon field check {} count={}", reason, count);
    }

    public Cobblemon184(MinecraftServer server, PokemonConfig config, PokemonLedger ledger) {
        this.server = server;
        this.config = config;
        this.ledger = ledger;
        this.activities = new ActivityContexts(PokemonBattle.class, config.pack());
        try {
            listen(CobblemonEvents.POKEMON_ENTITY_SPAWN, this::spawn);
            optional("POKEMON_SCANNED", CobblemonEvents.POKEMON_SCANNED, this::scan);
            if (config.restoreWild()) {
                optional("POKEMON_ENTITY_SAVE", CobblemonEvents.POKEMON_ENTITY_SAVE, this::saveWild);
                subscriptions.add(CobblemonEvents.POKEMON_ENTITY_LOAD.subscribe(
                        (Consumer<com.cobblemon.mod.common.api.events.entity.PokemonEntityLoadEvent>) this::readOrigin));
            }
            if (config.hunter()) {
                listen(CobblemonEvents.THROWN_POKEBALL_HIT, this::hit);
                if (config.pulse()) optional("POKEMON_CATCH_RATE", CobblemonEvents.POKEMON_CATCH_RATE, this::applyPulse);
                listen(CobblemonEvents.POKEMON_CAPTURED, this::capture);
            }
            listen(CobblemonEvents.BATTLE_STARTED_POST, this::battleStart);
            listen(CobblemonEvents.BATTLE_ENDED, this::battle);
            if (config.hatchCredit()) optional("HATCH_EGG_PRE", CobblemonEvents.HATCH_EGG_PRE, this::beforeHatch);
            optional("HATCH_EGG_POST", CobblemonEvents.HATCH_EGG_POST, this::hatch);
            if (config.skillEnabled(PokemonSkill.EVOLUTIONIST)) optional("EVOLUTION_COMPLETE", CobblemonEvents.EVOLUTION_COMPLETE, this::evolve);
            if (config.skillEnabled(PokemonSkill.BOND)) optional("FRIENDSHIP_UPDATED", CobblemonEvents.FRIENDSHIP_UPDATED, this::friend);
            if (config.fossils()) optional("FOSSIL_REVIVED", CobblemonEvents.FOSSIL_REVIVED, this::revive);
            if (config.fishing() || config.skillEnabled(PokemonSkill.POKEANGLER))
                optional("BOBBER_SPAWN_POKEMON_POST", CobblemonEvents.BOBBER_SPAWN_POKEMON_POST, this::fish);
            if (config.snacks()) optional("POKE_SNACK_SPAWN_POKEMON_POST", CobblemonEvents.POKE_SNACK_SPAWN_POKEMON_POST, event -> {
                var block = event.getPokeSnackBlockEntity();
                var wild = event.getPokemonEntity();
                if (block.getLevel() == wild.level() && provesSpawn(event.getSpawnAction(), wild)
                        && ClassicGate.area(block.getLevel(), block.getBlockPos()))
                    endOfTick.add(() -> {
                        if (block.getLevel() != wild.level() || !ClassicGate.area(wild.level(), block.getBlockPos())) return;
                        var proof = registerWild(wild);
                        if (proof != null && config.restoreWild()) restorable.put(wild, "snack");
                    });
            });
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
        if (event.getSpawnablePosition() instanceof com.cobblemon.mod.common.api.spawning.position.FishingSpawnablePosition
                || event.getCause() instanceof com.cobblemon.mod.common.api.spawning.fishing.FishingSpawnCause) return;
        if (event.isCanceled() || !config.activeContext() || !ClassicGate.allows(entity) || !activities.outsideEvents(entity) || !(event.getSpawner() instanceof PlayerSpawner)
                || entity.level().dimension() != Level.OVERWORLD || !validWild(entity.getPokemon())) return;
        var biome = entity.level().getBiome(entity.blockPosition()).unwrapKey();
        biome.ifPresent(key -> {
            natural.put(entity, encounter(entity.getPokemon(), key.location().toString()));
            if (config.restoreWild()) restorable.put(entity, "natural");
        });
    }

    private static final String ORIGIN = "bigbangskills:field";
    private static final String SOURCE = "bigbangskills:source";
    private final OriginInbox<PokemonEntity> loading = new OriginInbox<>();

    private void saveWild(com.cobblemon.mod.common.api.events.entity.PokemonEntitySaveEvent event) {
        var entity = event.getPokemonEntity();
        String source = restorable.get(entity);
        if (source == null) return;
        var proof = currentEncounter(entity);
        if (proof == null || !ClassicGate.allows(entity)) return;
        event.getNbt().putUUID(ORIGIN, proof.pokemon());
        event.getNbt().putString(SOURCE, source);
        if (!scheduled.add(entity)) return;
        ledger.remember(new PokemonLedger.Origin(entity.getUUID(), proof.pokemon(), proof.species(), proof.biome()))
                .exceptionally(error -> {
                    server.execute(() -> scheduled.remove(entity));
                    LOG.warn("Origem de encontro não persistida", error);
                    return null;
                });
    }

    // Cobblemon can decode chunk NBT on a worker before the entity belongs to a level.
    // Copy only the marker here. All checks against the world and registry stay on the server.
    private void readOrigin(com.cobblemon.mod.common.api.events.entity.PokemonEntityLoadEvent event) {
        var nbt = event.getNbt();
        if (event.isCanceled() || !nbt.hasUUID(ORIGIN)) return;
        var source = nbt.getString(SOURCE);
        if (config.restores(source)) loading.record(event.getPokemonEntity(), nbt.getUUID(ORIGIN), source);
    }

    @Override public void entityLoaded(net.minecraft.world.entity.Entity added) {
        if (disabled || !config.restoreWild() || !(added instanceof PokemonEntity entity)) return;
        var marker = loading.take(entity);
        if (marker != null) endOfTick.add(() -> guard("POKEMON_ENTITY_LOAD", () -> loadWild(entity, marker)));
    }

    private void loadWild(PokemonEntity entity, OriginInbox.Marker marker) {
        var id = marker.pokemon();
        if (!config.activeContext() || !entity.isAlive() || entity.getServer() != server
                || entity.level().dimension() != Level.OVERWORLD || !validWild(entity.getPokemon())
                || !id.equals(entity.getPokemon().getUuid()) || !ClassicGate.allows(entity)
                || !activities.outsideEvents(entity)) return;
        String species = species(entity.getPokemon());
        UUID entityId = entity.getUUID();
        ledger.restore(entityId, id, species).whenComplete((biome, error) -> server.execute(() -> {
            if (error != null) { LOG.warn("Restauração de encontro recusada", error); return; }
            if (disabled || biome == null || !entity.isAlive() || !entityId.equals(entity.getUUID())
                    || !id.equals(entity.getPokemon().getUuid()) || !species.equals(species(entity.getPokemon()))
                    || !(entity.level() instanceof net.minecraft.server.level.ServerLevel level)
                    || level.getEntity(entityId) != entity || !validWild(entity.getPokemon())
                    || !ClassicGate.allows(entity) || !activities.outsideEvents(entity)) return;
            natural.putIfAbsent(entity, encounter(entity.getPokemon(), biome));
            restorable.put(entity, marker.source());
        }));
    }

    private Encounter registerWild(PokemonEntity entity) {
        if (!config.activeContext() || !entity.isAlive() || entity.level().dimension() != Level.OVERWORLD
                || !(entity.level() instanceof net.minecraft.server.level.ServerLevel world)
                || world.getEntity(entity.getUUID()) != entity || !ClassicGate.allows(entity)
                || !activities.outsideEvents(entity) || !validWild(entity.getPokemon())) return null;
        var biome = world.getBiome(entity.blockPosition()).unwrapKey();
        if (biome.isEmpty()) return null;
        return natural.computeIfAbsent(entity, ignored -> encounter(entity.getPokemon(), biome.get().location().toString()));
    }

    private boolean provesSpawn(com.cobblemon.mod.common.api.spawning.detail.SpawnAction<?> action, PokemonEntity target) {
        if (action == null || action.getSpawnablePosition().getWorld() != target.level()
                || !ClassicGate.area(target.level(), action.getSpawnablePosition().getPosition())) return false;
        var future = action.getFuture();
        if (!future.isDone() || future.isCompletedExceptionally()) return false;
        return future.getNow(null) instanceof com.cobblemon.mod.common.api.spawning.detail.EntitySpawnResult result
                && result.getEntities().stream().anyMatch(entity -> entity == target);
    }

    private void fish(com.cobblemon.mod.common.api.events.fishing.BobberSpawnPokemonEvent.Post event) {
        var bobber = event.getBobber();
        var entity = event.getPokemon();
        if (!(bobber.getOwner() instanceof ServerPlayer player) || !online(player)
                || player.level() != bobber.level() || entity.level() != player.level()
                || !ClassicGate.allows(bobber) || !ClassicGate.allows(player, entity)
                || !activities.outsideEvents(bobber) || !provesSpawn(event.getSpawnAction(), entity)
                || !(event.getSpawnAction().getSpawnablePosition().getCause()
                    instanceof com.cobblemon.mod.common.api.spawning.fishing.FishingSpawnCause)
                || !fieldAvailable(player)) return;
        boolean award = observed(PokemonSkill.POKEANGLER) && inField(player, PokemonSkill.POKEANGLER);
        String bait = event.getBait() == null || event.getBait().isEmpty() ? "sem isca"
                : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(event.getBait().getItem()).toString();
        endOfTick.add(() -> {
            if (!fieldAvailable(player) || !ClassicGate.allows(player, entity)
                    || !activities.outsideEvents(bobber) || bobber.getOwner() != player) return;
            var found = registerWild(entity);
            if (found == null) return;
            if (!config.fishing()) natural.remove(entity);
            else if (config.restoreWild()) restorable.put(entity, "fishing");
            if (award) submit(PokemonSkill.POKEANGLER, "fish/" + found.pokemon(), player, found.withFact(bait, ""));
        });
    }

    private static boolean owns(ServerPlayer owner, Pokemon pokemon, boolean allowPc) {
        var storage = Cobblemon.INSTANCE.getStorage();
        return owner.getUUID().equals(pokemon.getOwnerUUID()) &&
                (storage.getParty(owner).get(pokemon.getUuid()) == pokemon ||
                 allowPc && storage.getPC(owner).get(pokemon.getUuid()) == pokemon);
    }

    private void evolve(com.cobblemon.mod.common.api.events.pokemon.evolution.EvolutionCompleteEvent event) {
        var result = event.getPokemon();
        var player = result.getOwnerPlayer();
        var source = event.getSourcePokemon();
        if (player == null || source == null || !observed(PokemonSkill.EVOLUTIONIST)
                || !inField(player, PokemonSkill.EVOLUTIONIST) || !owns(player, result, true)
                || source.getOwnerUUID() != null && !source.getOwnerUUID().equals(player.getUUID())
                || source.getSpecies() == result.getSpecies()) return;
        String from = species(source), to = species(result);
        var evolution = event.getEvolution();
        String destination = evolution.getResult().getSpecies();
        if (destination == null || !to.equals(destination.contains(":") ? destination : "cobblemon:" + destination)) return;
        String path = from + ">" + to;
        endOfTick.add(() -> {
            if (!inField(player, PokemonSkill.EVOLUTIONIST) || !owns(player, result, true) || !to.equals(species(result))) return;
            submit(PokemonSkill.EVOLUTIONIST, "evolve/" + result.getUuid() + "/" + path, player,
                    encounter(result, "skills:evolution").withFact(path, ""));
        });
    }

    private void friend(com.cobblemon.mod.common.api.events.pokemon.FriendshipUpdatedEvent event) {
        var pokemon = event.getPokemon();
        var player = pokemon.getOwnerPlayer();
        if (!event.getEarned() || player == null || !observed(PokemonSkill.BOND)
                || !inField(player, PokemonSkill.BOND) || !owns(player, pokemon, false)) return;
        var first = friendship.get(pokemon);
        if (first != null && first.owner() != player) return;
        friendship.put(pokemon, new Friendship(player, first == null ? pokemon.getFriendship() : first.before(),
                event.getNewFriendship()));
    }

    private void confirmFriend(Pokemon pokemon, Friendship change) {
        var player = change.owner();
        int mark = PokemonSkill.milestone(change.before(), pokemon.getFriendship(),
                Cobblemon.INSTANCE.getConfig().getMaxPokemonFriendship());
        if (mark == 0 || change.proposed() != pokemon.getFriendship() || !inField(player, PokemonSkill.BOND)
                || !owns(player, pokemon, false)) return;
        submit(PokemonSkill.BOND, "friend/" + pokemon.getUuid() + "/" + mark, player,
                encounter(pokemon, "skills:friendship").withFact(Integer.toString(mark), ""));
    }

    private void revive(com.cobblemon.mod.common.api.events.pokemon.FossilRevivedEvent event) {
        var player = event.getPlayer();
        var pokemon = event.getPokemon();
        if (player == null || !inField(player, PokemonSkill.RESEARCHER)) return;
        endOfTick.add(() -> {
            if (!inField(player, PokemonSkill.RESEARCHER) || !owns(player, pokemon, true)) return;
            ledger.fossil(player.getUUID(), pokemon.getUuid(), species(pokemon)).whenComplete((added, error) ->
                    server.execute(() -> {
                        if (error != null) LOG.warn("Registro de fóssil não confirmado", error);
                        else if (added && online(player)) tell(player, "Paleontologia · novo selo de " + species(pokemon));
                    }));
        });
    }

    @Override public int choose(ServerPlayer player, int slot) {
        if (!inField(player, PokemonSkill.BOND)) return tell(player, "Dupla indisponível neste contexto.");
        var pokemon = Cobblemon.INSTANCE.getStorage().getParty(player).get(slot);
        if (pokemon == null || !owns(player, pokemon, false)) return tell(player, "Selecione um parceiro próprio.");
        chosen.put(player, pokemon.getUuid());
        return tell(player, "Dupla desta sessão · " + species(pokemon) + " · vençam duas espécies distintas hoje.");
    }

    @Override public int guide(ServerPlayer player, int slot) {
        if (!inField(player, PokemonSkill.EVOLUTIONIST)) return tell(player, "Guia indisponível neste contexto.");
        var pokemon = Cobblemon.INSTANCE.getStorage().getParty(player).get(slot);
        if (pokemon == null || !owns(player, pokemon, false)) return tell(player, "Selecione um parceiro próprio.");
        ledger.book(player.getUUID(), PokemonSkill.EVOLUTIONIST, List.of()).whenComplete((view, error) -> server.execute(() -> {
            if (!inField(player, PokemonSkill.EVOLUTIONIST) || !owns(player, pokemon, false)) return;
            if (error != null) { tell(player, "Guia temporariamente indisponível."); return; }
            int level = view.level();
            if (level < 5) { tell(player, "Guia de evolução disponível no nível 5."); return; }
            int shown = 0;
            for (var evolution : pokemon.getEvolutions()) {
                if (shown >= (level < 30 ? 1 : 8)) break;
                if (evolution.getResult().getSpecies() == null) continue;
                shown++;
                var hints = new ArrayList<String>();
                for (var requirement : evolution.getRequirements()) {
                    String label;
                    if (requirement instanceof com.cobblemon.mod.common.pokemon.requirements.LevelRequirement r)
                        label = "nível " + r.getMinLevel();
                    else if (requirement instanceof com.cobblemon.mod.common.pokemon.requirements.FriendshipRequirement r)
                        label = "amizade " + r.getAmount();
                    else if (requirement instanceof com.cobblemon.mod.common.pokemon.requirements.MoveSetRequirement r)
                        label = "golpe " + r.getMove().getName();
                    else { hints.add("condição especial desconhecida"); continue; }
                    if (level < 15 || !requirement.check(pokemon)) hints.add(label);
                    if (level < 15) break;
                }
                String result = canonical(evolution.getResult().getSpecies());
                String discovery = level < 30 ? "" : view.paths().contains(species(pokemon) + ">" + result)
                        ? " · descoberta" : " · pendente";
                tell(player, "→ " + result + discovery + " · " +
                        (hints.isEmpty() ? "confira o método de evolução" : String.join(", ", hints)));
            }
            if (shown == 0) tell(player, "Nenhuma evolução conhecida nesta montagem.");
        }));
        return 1;
    }

    private void scan(PokemonScannedEvent event) {
        var player = event.getPlayer();
        if (!online(player) || !observed(PokemonSkill.RESEARCHER)) return;
        if (!eligible(player, PokemonSkill.RESEARCHER)
                || !(event.getScannedEntity() instanceof PokemonEntity entity)
                || !ClassicGate.allows(player, entity) || !activities.outsideEvents(entity) || player.level().dimension() != Level.OVERWORLD || entity.level() != player.level() || !entity.isAlive() || !validWild(entity.getPokemon())
                || !player.hasLineOfSight(entity) || player.distanceToSqr(entity) > 32 * 32
                || event.getScannedPokemonEntityData().getDisguise() != null
                || event.getScannedPokemonEntityData().getPokemon() != entity.getPokemon()
                || currentBattle(player) != null) {
            outcome(player, PokemonSkill.RESEARCHER, "Confira campo, visibilidade, distância e se o alvo é selvagem.");
            return;
        }
        var encounter = natural.get(entity);
        if (encounter == null || !encounter.pokemon().equals(entity.getPokemon().getUuid())
                || !encounter.species().equals(species(entity.getPokemon()))) {
            outcome(player, PokemonSkill.RESEARCHER, "Origem do encontro não confirmada.");
            return;
        }
        var dex = Cobblemon.INSTANCE.getPlayerDataManager().getPokedexData(player);
        if (dex.getHighestKnowledgeForSpecies(entity.getPokemon().getSpecies().getResourceIdentifier())
                == PokedexEntryProgress.UNREGISTERED) {
            outcome(player, PokemonSkill.RESEARCHER, "Registro ainda não confirmado pela Pokédex.");
            return;
        }
        scanned.put(player, new SeenTarget(encounter.species(), entity.getPokemon().getLevel()));
        submit(PokemonSkill.RESEARCHER, "scan/" + player.getUUID() + "/" + encounter.pokemon(),
                player, encounter);
    }

    private void hit(ThrownPokeballHitEvent event) {
        var ball = event.getPokeBall();
        var target = event.getPokemon();
        if (!(ball.getOwner() instanceof ServerPlayer player)) return;
        var battle = currentBattle(player);
        if (!eligible(player, PokemonSkill.HUNTER, battle)
                || event.isCanceled() || player.level() != ball.level() || player.level() != target.level()
                || battle != null && (!config.battleCapture() || !battles.containsKey(battle)
                    || battles.get(battle).session() != player || battles.get(battle).target() != target
                    || battle.getCaptureActions().stream().noneMatch(action -> action.getPokeBallEntity() == ball
                        && action.getTargetPokemon().getActor() == battles.get(battle).opponent()))
                || !ball.getPokeBall().getName().getNamespace().equals("cobblemon") || !ClassicGate.allows(target)) {
            outcome(player, PokemonSkill.HUNTER, "Impacto recusado · contexto, batalha ou bola incompatível.");
            reject(Rejection.HIT_CONTEXT);
            return;
        }
        var encounter = currentEncounter(target);
        if (encounter == null) {
            outcome(player, PokemonSkill.HUNTER, "Sem origem selvagem confirmada.");
            reject(validWild(target.getPokemon()) ? Rejection.HIT_NO_SPAWN_RECORD : Rejection.HIT_OUTSIDE_CATALOG);
            return;
        }
        if (pulses.containsKey(player.getUUID()) && (!pulseTarget(target.getPokemon())
                || !ball.getPokeBall().getName().toString().equals("cobblemon:poke_ball")))
            tell(player, "Alvo válido para XP · Pulso indisponível para este alvo.");
        captures.putIfAbsent(ball, new CaptureAttempt(player, target.getPokemon(), encounter,
                player.level().getGameTime(), battle));
    }

    @Override public int pulse(ServerPlayer player) {
        if (!config.pulse() || !inField(player, PokemonSkill.HUNTER)) {
            return tell(player, "Pulso indisponível neste contexto.");
        }
        ledger.view(player.getUUID()).whenComplete((view, failure) -> server.execute(() -> {
            if (!inField(player, PokemonSkill.HUNTER)) return;
            if (failure != null) {
                tell(player, "Não foi possível consultar o nível.");
                return;
            }
            int level = PokemonSkill.level(view.xp().getOrDefault(PokemonSkill.HUNTER, 0));
            if (level < 10) {
                tell(player, "Pulso requer Caçador nível 10.");
                return;
            }
            ledger.reserveEffect(PokemonLedger.Effect.PULSE, player.getUUID(), UUID.randomUUID().toString(),
                    Instant.now(), Duration.ofMinutes(8)).whenComplete((use, error) -> server.execute(() -> {
                        if (!inField(player, PokemonSkill.HUNTER) || !reserved(player, use, error)) return;
                        int attempts = level >= 30 ? 3 : 2;
                        int seconds = 90 + 3 * (level - 1);
                        pulses.put(player.getUUID(), new Pulse(player, level, server.getTickCount() + 20 * seconds, null, attempts));
                        tell(player, "Pulso ativo por " + seconds + " s · " + attempts + " Poké Bolas básicas em um alvo comum.");
                    }));
        }));
        return 1;
    }

    private void applyPulse(com.cobblemon.mod.common.api.events.pokeball.PokemonCatchRateEvent event) {
        if (!(event.getThrower() instanceof ServerPlayer player) || !inField(player, PokemonSkill.HUNTER)
                || Cobblemon.INSTANCE.getCaptureCalculator().getClass()
                    != com.cobblemon.mod.common.pokeball.catching.calculators.CobblemonCaptureCalculator.class) return;
        var pulse = pulses.get(player.getUUID());
        if (pulse == null || pulse.player() != player || pulse.remaining() <= 0
                || server.getTickCount() > pulse.expiresAt()) return;
        var ball = event.getPokeBallEntity();
        var target = event.getPokemonEntity();
        var attempt = captures.get(ball);
        if (attempt == null || attempt.player() != player || attempt.pokemon() != target.getPokemon()
                || player.level() != ball.level() || player.level() != target.level() || ball.getOwner() != player
                || !ball.getPokeBall().getName().toString().equals("cobblemon:poke_ball")
                || !ClassicGate.allows(target) || currentEncounter(target) != attempt.encounter()
                || !pulseTarget(target.getPokemon())
                || pulse.target() != null && !pulse.target().equals(attempt.encounter().pokemon())) return;
        float rate = event.getCatchRate();
        if (!Float.isFinite(rate) || rate <= 0 || rate != target.getPokemon().getForm().getCatchRate()
                || ball.getPokeBall().getCatchRateModifier().isGuaranteed() || !pulseBalls.add(ball)) return;
        float boosted = (float) (rate + Math.min(rate * (0.15 + 0.005 * (pulse.level() - 10)), 12));
        if (!Float.isFinite(boosted) || boosted <= rate) return;
        event.setCatchRate(boosted);
        pulses.put(player.getUUID(), new Pulse(player, pulse.level(), pulse.expiresAt(),
                attempt.encounter().pokemon(), pulse.remaining() - 1));
        tell(player, String.format(java.util.Locale.forLanguageTag("pt-BR"),
                "Pulso · taxa da bola %.2f → %.2f.", rate, boosted));
    }

    private void capture(PokemonCapturedEvent event) {
        var player = event.getPlayer();
        if (online(player)) observed(PokemonSkill.HUNTER);
        var ball = event.getPokeBallEntity();
        var attempt = captures.remove(ball);
        var pokemon = event.getPokemon();
        if (attempt == null) { reject(Rejection.CAPTURE_WITHOUT_HIT); return; }
        if (attempt.player() != player || attempt.pokemon() != pokemon
                || !eligible(player, PokemonSkill.HUNTER, attempt.battle()) || ball.getOwner() != player
                || !ClassicGate.allows(ball) || !activities.outsideEvents(ball) || player.level() != ball.level() || !player.getUUID().equals(pokemon.getOwnerUUID())
                || player.level().getGameTime() < attempt.tick()
                || player.level().getGameTime() - attempt.tick() > 300
                || !attempt.encounter().pokemon().equals(pokemon.getUuid())
                || !attempt.encounter().species().equals(species(pokemon))) {
            outcome(player, PokemonSkill.HUNTER, "Contexto ou identidade mudou durante a captura.");
            reject(Rejection.CAPTURE_CONTEXT_OR_IDENTITY);
            return;
        }
        var storage = Cobblemon.INSTANCE.getStorage();
        if (storage.getParty(player).get(pokemon.getUuid()) != pokemon
                && storage.getPC(player).get(pokemon.getUuid()) != pokemon) {
            outcome(player, PokemonSkill.HUNTER, "Entrega não confirmada na equipe ou PC.");
            reject(Rejection.CAPTURE_NOT_STORED);
            return;
        }
        var pulse = pulses.get(player.getUUID());
        if (pulse != null && pokemon.getUuid().equals(pulse.target())) pulses.remove(player.getUUID());
        natural.remove(ball.getCapturingPokemon());
        if (attempt.battle() == null) finishCapture(attempt);
        else finishCapture(captureJoin.captured(attempt.battle(), attempt, server.getTickCount()));
    }

    private void finishCapture(CaptureAttempt attempt) {
        if (attempt == null || !owns(attempt.player(), attempt.pokemon(), true)) return;
        submit(PokemonSkill.HUNTER, "capture/" + attempt.pokemon().getUuid(), attempt.player(), attempt.encounter(),
                attempt.battle(), ignored -> {});
    }

    private void battleStart(BattleStartedEvent.Post event) {
        var battle = event.getBattle();
        spectators.started(battle);
        for (var participant : battle.getPlayers()) {
            var rest = rests.remove(participant.getUUID());
            if (rest != null) {
                finishingRests.remove(rest);
                tell(participant, "Acampamento interrompido pela batalha.");
            }
            campOffers.remove(participant.getUUID());
            pulses.remove(participant.getUUID());
        }
        if ((!config.trainerCredit() && !config.battleCapture()) || !battle.isPvW()) return;
        if (battle.getPlayers().size() != 1) { reject(Rejection.FORMAT); return; }
        var player = battle.getPlayers().getFirst();
        if (!eligible(player, PokemonSkill.TRAINER, battle)
                && !(config.battleCapture() && eligible(player, PokemonSkill.HUNTER, battle))) {
            outcome(player, PokemonSkill.TRAINER, "Batalha sem permissão de campo.");
            reject(Rejection.INELIGIBLE);
            return;
        }
        if (!(battle.getActor(player) instanceof PlayerBattleActor actor)) { reject(Rejection.ACTOR); return; }
        PokemonBattleActor opponent = null;
        int actors = 0;
        for (var member : battle.getActors()) {
            actors++;
            if (member instanceof PokemonBattleActor wild) opponent = wild;
        }
        if (actors != 2 || opponent == null || opponent.getEntity() == null
                || !ClassicGate.allows(opponent.getEntity()) || opponent.getEntity().level() != player.level()) {
            reject(Rejection.TARGET_CONTEXT);
            return;
        }
        var encounter = currentEncounter(opponent.getEntity());
        if (encounter == null) {
            outcome(player, PokemonSkill.TRAINER, "Origem do adversário não confirmada.");
            reject(validWild(opponent.getEntity().getPokemon()) ? Rejection.NO_SPAWN_RECORD : Rejection.OUTSIDE_CATALOG);
            return;
        }
        var party = Cobblemon.INSTANCE.getStorage().getParty(player);
        Map<UUID, Integer> levels = new HashMap<>();
        for (var entry : actor.getPokemonList()) {
            var original = entry.getOriginalPokemon();
            if (party.get(entry.getUuid()) == original && player.getUUID().equals(original.getOwnerUUID())) {
                levels.put(entry.getUuid(), original.getLevel());
            }
        }
        battles.putIfAbsent(battle, new WildBattle(player, actor, opponent, opponent.getEntity(), encounter,
                opponent.getPokemon().getOriginalPokemon().getLevel(), Map.copyOf(levels), chosen.get(player)));
    }

    private void battle(BattleEndedEvent event) {
        var battle = event.getBattle();
        spectators.ended(battle);
        var proof = battles.remove(battle);
        if (config.battleCapture() && proof != null) {
            boolean captured = event.isPvW() && event.getWasCapture() && !event.getWasForfeit()
                    && !event.getWasStopped() && !event.getWasFled() && eligible(proof.session(), PokemonSkill.HUNTER, battle)
                    && ClassicGate.allows(proof.target()) && activities.outsideEvents(proof.target()) && proof.target().level() == proof.session().level();
            finishCapture(captureJoin.ended(battle, captured, server.getTickCount()));
        }
        if (!event.getWasVictory() || !event.isPvW() || event.getWasCapture()
                || event.getWasForfeit() || event.getWasFled() || event.getWasStopped()) {
            if (proof != null) outcome(proof.session(), PokemonSkill.TRAINER, event.getWasCapture()
                    ? "Captura em batalha não é vitória por nocaute." : "Batalha encerrada sem vitória por nocaute.");
            return;
        }
        observed(PokemonSkill.TRAINER);
        if (!config.trainerCredit()) return;
        if (proof == null) {
            reject(Rejection.NO_PROOF);
            return;
        }
        if (battle.getTurn() < 1 || !battle.getWinners().contains(proof.player())
                || !battle.getLosers().contains(proof.opponent())) {
            reject(Rejection.INCOMPLETE);
            return;
        }
        var player = proof.player().getEntity();
        if (player == null || player != proof.session() || !eligible(player, PokemonSkill.TRAINER, battle)
                || !ClassicGate.allows(proof.target()) || player.level() != proof.target().level() || !activities.outsideEvents(proof.target())) {
            reject(Rejection.CHANGED_CONTEXT);
            return;
        }
        var opponent = proof.opponent().getPokemon();
        if (opponent.getHealth() > 0 || !proof.encounter().pokemon().equals(opponent.getUuid())) {
            reject(Rejection.NOT_FAINTED_OR_CHANGED);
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
            outcome(player, PokemonSkill.TRAINER, highest == 0 ? "Nenhum parceiro próprio confirmado."
                    : !move ? "Use um golpe válido." : "Nível mínimo do adversário · " + (highest * 3 + 4) / 5);
            reject(highest == 0 ? Rejection.NO_PARTICIPANT : !move ? Rejection.NO_MOVE : Rejection.LEVEL);
            return;
        }
        String root = "battle/" + battle.getBattleId() + "/" + player.getUUID();
        Set<UUID> partners = new java.util.HashSet<>();
        for (var entry : proof.player().getPokemonList()) {
            if (proof.levels().containsKey(entry.getUuid()) && entry.getFacedOpponents().contains(opponent)
                    && party.get(entry.getUuid()) == entry.getOriginalPokemon()
                    && owns(player, entry.getOriginalPokemon(), false)) {
                partners.add(entry.getUuid());
            }
        }
        int expires = server.getTickCount() + 1200;
        UUID selected = proof.selected();
        var partner = selected == null || !partners.contains(selected) ? null : party.get(selected);
        boolean duo = partner != null && owns(player, partner, false) && eligible(player, PokemonSkill.BOND, battle);
        String names = partners.stream().map(party::get).filter(java.util.Objects::nonNull)
                .map(Cobblemon184::species).sorted().collect(java.util.stream.Collectors.joining(", "));
        var wild = proof.encounter();
        var fight = new Encounter(wild.pokemon(), wild.species(), wild.biome(), new PokemonLedger.Details(
                wild.details().variant(), names, duo ? selected.toString() : "", duo ? species(partner) : ""));
        submit(PokemonSkill.TRAINER, root, player, fight, battle, receipt -> {
            if (config.camp() && !partners.isEmpty() && inField(player, PokemonSkill.TRAINER)) {
                campOffers.put(player.getUUID(), new CampOffer(player, root, Set.copyOf(partners), expires));
                for (int slot = 0; slot < 6; slot++) {
                    var member = party.get(slot);
                    if (member != null && partners.contains(member.getUuid()) && injuredOwned(player, member))
                        tell(player, "Espaço " + (slot + 1) + " · " + species(member)
                                + " · cura prevista de até " + healing(member, receipt.level()) + " HP");
                }
                tell(player, "Acampamento disponível por 60 s: /skills pokemon trainer acampar <espaço>");
            }
        });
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
        return entity.isAlive() && activities.outsideEvents(entity) && validWild(pokemon) && encounter != null
                && encounter.pokemon().equals(pokemon.getUuid()) && encounter.species().equals(species(pokemon))
                ? encounter : null;
    }

    private boolean eligible(ServerPlayer player, PokemonSkill skill) {
        return eligible(player, skill, null);
    }

    private boolean eligible(ServerPlayer player, PokemonSkill skill, PokemonBattle wild) {
        return !disabled && config.activeContext() && config.mode() == PokemonConfig.Mode.ACTIVE
                && config.modeFor(skill) == PokemonConfig.Mode.ACTIVE && player.isAlive()
                && online(player) && player.level().dimension() == Level.OVERWORLD && activityAllows(player, wild);
    }

    private PokemonBattle currentBattle(ServerPlayer player) {
        return Cobblemon.INSTANCE.getBattleRegistry().getBattleByParticipatingPlayer(player);
    }

    private boolean activityAllows(ServerPlayer player, PokemonBattle wild) {
        return config.activeContext() && !watching(player)
                && (config.pack() || ClassicGate.allows(player))
                && ActivityProbe.allows(activities.inspect(player, currentBattle(player), wild));
    }

    private boolean watching(ServerPlayer player) {
        return spectators.watching(player.getUUID(), PokemonBattle::getEnded, PokemonBattle::getSpectators);
    }

    @Override public boolean fieldAvailable(ServerPlayer player) {
        return !disabled && online(player) && player.isAlive() && player.level().dimension() == Level.OVERWORLD
                && currentBattle(player) == null && activityAllows(player, null);
    }

    @Override public List<String> context(ServerPlayer player) {
        var battle = currentBattle(player);
        var results = activities.inspect(player, battle);
        boolean observing = watching(player);
        boolean field = !disabled && ClassicGate.allows(player) && !observing && config.activeContext() && online(player) && player.isAlive()
                && player.level().dimension() == Level.OVERWORLD && battle == null && ActivityProbe.allows(results);
        List<String> lines = new ArrayList<>();
        if (!failedSignals.isEmpty()) lines.add("Sinais suspensos · " + String.join(", ", failedSignals));
        lines.add(field ? "Contexto Pokémon: CAMPO" : "Contexto Pokémon: BLOQUEADO");
        if (battle != null) lines.add("Cobblemon: batalha em andamento");
        if (observing) lines.add("Cobblemon: PROTEGIDO (espectador de batalha)");
        if (player.level().dimension() != Level.OVERWORLD) lines.add("Dimensão fora da área da habilidade");
        if (disabled || !online(player) || !player.isAlive()) lines.add("Sessão indisponível para efeitos de campo");
        lines.add("Modo " + config.mode() + " · activeContext=" + config.activeContext()
                + " · capturas=" + config.hunter() + " · vitórias=" + config.trainerCredit() + " · ovos=" + config.hatchCredit());
        for (var skill : PokemonSkill.values()) {
            lines.add(skill.label + " · " + config.modeFor(skill).label + " · sinais " + seen.getOrDefault(skill, 0L)
                    + " · " + lastResult(player, skill));
        }
        for (var result : results) {
            String state = switch (result.state()) {
                case CLEAR -> "livre";
                case PROTECTED -> "protegido";
                case UNKNOWN -> "desconhecido";
            };
            lines.add(result.provider() + ": " + state + " (" + result.coverage() + ")");
        }
        return lines;
    }

    private void submit(PokemonSkill skill, String root, ServerPlayer player, Encounter encounter) {
        submit(skill, root, player, encounter, null, ignored -> {});
    }

    private void submit(PokemonSkill skill, String root, ServerPlayer player, Encounter encounter,
                        PokemonBattle wild, Consumer<PokemonLedger.Receipt> committed) {
        if (!eligible(player, skill, wild)) return;
        var action = new PokemonLedger.Action(root, skill, player.getUUID(), encounter.pokemon(),
                encounter.species(), encounter.biome(), Instant.now(), encounter.details());
        int percent = skill.expansion() ? 0 : skill == PokemonSkill.BREEDER
                ? com.bigbangcraft.bigbangskills.fabric.HeadRate.percent(player, skill.id)
                : com.bigbangcraft.bigbangskills.fabric.CrownBonus.xp(player, skill.id);
        ledger.submitReceipt(action, percent).whenComplete((receipt, failure) -> {
            if (failure != null) {
                LOG.warn("Pokémon field receipt could not be confirmed", failure);
                server.execute(() -> {
                    if (online(player)) outcome(player, skill, "Gravação não confirmada. Consulte o saldo.");
                });
            }
            else if (receipt.result() == PokemonLedger.Result.CONFLICT) LOG.warn("Conflicting Pokémon field receipt for {}", skill.id);
            else if (receipt.result() != PokemonLedger.Result.REPLAY) server.execute(() -> {
                if (!online(player) || disabled) return;
                if (receipt.result() == PokemonLedger.Result.CAPPED) {
                    String reason = switch (receipt.limit()) {
                        case LEVEL -> "nível máximo";
                        case DAY -> "limite diário de XP";
                        case FREQUENCY -> "até 2 ações com XP em 60 s";
                        case SPECIES -> skill == PokemonSkill.TRAINER ? "limite da espécie em 30 min" : "limite diário da espécie";
                        case REPEAT -> "registro repetido ou limite de fichas";
                    };
                    outcome(player, skill, reason);
                    int now = server.getTickCount();
                    if (now < nextLimitNotice.getOrDefault(player, 0)) return;
                    nextLimitNotice.put(player, now + 600);
                    player.displayClientMessage(Component.literal(skill.label + " · sem XP · " + reason)
                            .withStyle(net.minecraft.ChatFormatting.YELLOW), true);
                    return;
                }
                outcome(player, skill, encounter.species() + " · +" + receipt.xp() + " XP");
                var mark = receipt.credit();
                String suffix = mark == null ? "" : mark.key() != null
                        ? " · chave virtual " + mark.key() + " (sem resgate)" : " · marcas " + mark.marks() + "/7";
                player.displayClientMessage(Component.literal(skill.label + " +" + receipt.xp() + " XP" + suffix)
                        .withStyle(net.minecraft.ChatFormatting.GREEN), true);
                if (receipt.level() > receipt.beforeLevel()) player.sendSystemMessage(
                        Component.literal(skill.label + " · nível " + receipt.level()).withStyle(net.minecraft.ChatFormatting.GOLD));
                if (skill == PokemonSkill.RESEARCHER && receipt.beforeLevel() == 1 && config.fieldRoute())
                    tell(player, "Consultar habitats · /skills pokemon researcher rota " + encounter.species());
                if (receipt.duoXp() > 0) {
                    outcome(player, PokemonSkill.BOND, "Dupla · +" + receipt.duoXp() + " XP");
                    tell(player, "Companheirismo · dupla concluída · +" + receipt.duoXp() + " XP");
                }
                committed.accept(receipt);
            });
        });
    }

    @Override public int route(ServerPlayer player, String target) {
        if (!config.fieldRoute() || !inField(player, PokemonSkill.RESEARCHER)) {
            return tell(player, "Rota de campo indisponível neste contexto.");
        }
        String id = canonical(target);
        if (PokemonSpecies.getByIdentifier(ResourceLocation.parse(id)) == null)
            return tell(player, "Espécie desconhecida nesta montagem.");
        var speciesId = net.minecraft.resources.ResourceLocation.parse(id);
        ledger.view(player.getUUID(), id).whenComplete((view, failure) -> server.execute(() -> {
            if (!inField(player, PokemonSkill.RESEARCHER)) return;
            if (failure != null) {
                tell(player, "Não foi possível consultar as fichas.");
                return;
            }
            if (view.xp().getOrDefault(PokemonSkill.RESEARCHER, 0) <= 0) {
                tell(player, "Registre sua primeira ficha antes de consultar uma rota.");
                return;
            }
            int level = PokemonSkill.level(view.xp().get(PokemonSkill.RESEARCHER));
            var hints = catalogue(player, speciesId, level, view.habitats(), false);
            if (hints.isEmpty()) {
                tell(player, view.habitats().isEmpty() ? "Espécie reconhecida · nenhuma rota confirmada nesta montagem."
                        : "Sem rota confirmada · último habitat registrado: " + view.habitats().getFirst());
                return;
            }
            ledger.reserveEffect(PokemonLedger.Effect.ROUTE, player.getUUID(), UUID.randomUUID().toString(),
                    Instant.now(), Duration.ofSeconds(300 - 4L * (level - 1)))
                    .whenComplete((use, error) -> server.execute(() -> {
                        if (!inField(player, PokemonSkill.RESEARCHER)) return;
                        if (!reserved(player, use, error)) return;
                        tell(player, "Rota de campo · " + id + " · catálogo ativo de habitats");
                        var species = PokemonSpecies.getByIdentifier(speciesId);
                        if (species != null) player.sendSystemMessage(species.getTranslatedName());
                        hints.forEach(hint -> tell(player, hint));
                        tell(player, "A regra pode exigir outras condições. O habitat não garante um encontro.");
                    }));
        }));
        return 1;
    }

    private void indexRoutes() {
        var pool = com.cobblemon.mod.common.api.spawning.CobblemonSpawnPools.INSTANCE.getWORLD_SPAWN_POOL();
        if (!indexed) {
            routes.clear();
            for (var detail : pool.getDetails()) {
                if (!(detail instanceof com.cobblemon.mod.common.api.spawning.detail.PokemonSpawnDetail rule)
                        || !rule.isValid() || !rule.isModDependencySatisfied()
                        || !Float.isFinite(rule.getWeight()) || rule.getWeight() <= 0
                        || Boolean.TRUE.equals(rule.getPokemon().getShiny())) continue;
                String name = rule.getPokemon().getSpecies();
                if (name == null) continue;
                String id = name.contains(":") ? name : "cobblemon:" + name;
                routes.computeIfAbsent(id, ignored -> new ArrayList<>()).add(rule);
            }
            indexed = true;
        }
    }

    private List<String> catalogue(ServerPlayer player, net.minecraft.resources.ResourceLocation target,
                                   int level, List<String> observedBiomes, boolean fishingOnly) {
        indexRoutes();
        var registry = player.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        Map<String, String> places = new java.util.TreeMap<>();
        for (var rule : routes.getOrDefault(target.toString(), List.of())) {
            String medium = switch (rule.getSpawnablePositionType().getName()) {
                case "grounded" -> "terra";
                case "surface" -> "superfície";
                case "submerged" -> "submerso";
                case "seafloor" -> "fundo";
                case "fishing" -> "pesca";
                default -> null;
            };
            if (medium == null || fishingOnly && !medium.equals("pesca")) continue;
            for (var condition : rule.getConditions()) {
                if (condition.getBiomes() == null || condition.getBiomes().isEmpty()
                        || condition.getDimensions() != null && !condition.getDimensions().isEmpty()
                        && !condition.getDimensions().contains(Level.OVERWORLD.location())
                        || condition.getMarkers() != null && !condition.getMarkers().isEmpty()) continue;
                String schedule = level >= 10 && condition.getTimeRange() != null
                        ? " · horário da regra: " + condition.getTimeRange().displayName().getString() : "";
                registry.holders().filter(holder ->
                        condition.getBiomes().stream().anyMatch(test -> test.fits(holder))
                                && (rule.getCompositeCondition() == null || rule.getCompositeCondition().isBiomeValid(holder))
                                && rule.getAnticonditions().stream().noneMatch(anti -> anti.getBiomes() != null
                                        && anti.getBiomes().stream().anyMatch(test -> test.fits(holder))))
                        .forEach(holder -> {
                            String biome = holder.key().location().toString();
                            String hint = medium + schedule;
                            places.merge(biome, hint, (old, extra) ->
                                    java.util.Arrays.asList(old.split(" / ")).contains(extra) ? old : old + " / " + extra);
                        });
            }
        }
        return places.entrySet().stream()
                .sorted(java.util.Comparator.<Map.Entry<String, String>, Boolean>comparing(
                        entry -> level >= 15 && observedBiomes.contains(entry.getKey())).thenComparing(Map.Entry::getKey))
                .limit(level >= 5 ? 2 : 1)
                .map(entry -> entry.getKey() + " · " + entry.getValue() + (level >= 15
                        ? observedBiomes.contains(entry.getKey()) ? " · há ficha sua nesse bioma" : " · sem ficha sua nesse bioma"
                        : "")).toList();
    }

    @Override public int camp(ServerPlayer player, int slot) {
        if (!config.camp() || !inField(player, PokemonSkill.TRAINER)) {
            return tell(player, "Acampamento indisponível neste contexto.");
        }
        var offer = campOffers.get(player.getUUID());
        if (offer == null || offer.player() != player || server.getTickCount() > offer.expiresAt()) {
            return tell(player, "Acampe em até 60 segundos após uma vitória de campo registrada.");
        }
        var pokemon = Cobblemon.INSTANCE.getStorage().getParty(player).get(slot);
        if (pokemon == null || !offer.partners().contains(pokemon.getUuid()) || !injuredOwned(player, pokemon)) {
            return tell(player, "Escolha um participante próprio, vivo e ferido.");
        }
        if (!player.onGround() || player.isPassenger() || player.isSleeping()) {
            return tell(player, "Pare em terra firme para descansar.");
        }
        campOffers.remove(player.getUUID());
        rests.put(player.getUUID(), new Rest(player, pokemon, offer.root(), player.position(), player.getHealth(),
                pokemon.getCurrentHealth(), server.getTickCount() + 300));
        return tell(player, "Acampamento iniciado. Fique parado por 15 segundos.");
    }

    @Override public void tick() {
        if (disabled) return;
        int tick = server.getTickCount();
        battles.entrySet().removeIf(entry -> {
            if (eligible(entry.getValue().session(), PokemonSkill.TRAINER, entry.getKey())
                    || config.battleCapture() && eligible(entry.getValue().session(), PokemonSkill.HUNTER, entry.getKey())) return false;
            reject(Rejection.CHANGED_CONTEXT);
            return true;
        });
        var pending = List.copyOf(endOfTick);
        endOfTick.clear();
        for (var action : pending) {
            try { action.run(); }
            catch (RuntimeException | LinkageError error) { LOG.warn("Ação Pokémon descartada", error); }
        }
        if (!friendship.isEmpty()) {
            var changes = Map.copyOf(friendship);
            friendship.clear();
            changes.forEach((member, change) -> guard("FRIENDSHIP_UPDATED", () -> confirmFriend(member, change)));
        }
        eggs.clear();
        if (!hatched.isEmpty()) {
            var completed = List.copyOf(hatched);
            hatched.clear();
            for (var proof : completed) guard("HATCH_EGG_POST", () -> confirmHatch(proof));
        }
        pulses.values().removeIf(pulse -> tick > pulse.expiresAt() || !inField(pulse.player(), PokemonSkill.HUNTER));
        captureJoin.expire(tick);
        captures.values().removeIf(attempt -> !eligible(attempt.player(), PokemonSkill.HUNTER, attempt.battle())
                || attempt.player().level().getGameTime() - attempt.tick() > 300);
        if (campOffers.isEmpty() && rests.isEmpty()) return;
        campOffers.values().removeIf(offer -> tick > offer.expiresAt() || !inField(offer.player(), PokemonSkill.TRAINER));
        var it = rests.values().iterator();
        while (it.hasNext()) {
            var rest = it.next();
            if (!canRest(rest)) {
                it.remove();
                finishingRests.remove(rest);
                if (online(rest.player())) tell(rest.player(), "Acampamento interrompido.");
            } else if (tick >= rest.readyAt() && finishingRests.add(rest)) {
                finishCamp(rest);
            }
        }
    }

    private boolean canRest(Rest rest) {
        var player = rest.player();
        return inField(player, PokemonSkill.TRAINER) && player.onGround() && !player.isPassenger()
                && !player.isSleeping() && player.position().distanceToSqr(rest.position()) <= .01
                && player.getHealth() == rest.playerHp() && rest.pokemon().getCurrentHealth() == rest.pokemonHp()
                && injuredOwned(player, rest.pokemon())
                && Cobblemon.INSTANCE.getStorage().getParty(player).get(rest.pokemon().getUuid()) == rest.pokemon();
    }

    private void finishCamp(Rest rest) {
        var player = rest.player();
        ledger.view(player.getUUID()).whenComplete((view, failure) -> server.execute(() -> {
            if (rests.get(player.getUUID()) != rest) return;
            if (failure != null || !canRest(rest)) {
                releaseRest(rest);
                if (online(player)) tell(player, "Acampamento interrompido.");
                return;
            }
            int level = PokemonSkill.level(view.xp().getOrDefault(PokemonSkill.TRAINER, 0));
            ledger.reserveEffect(PokemonLedger.Effect.CAMP, player.getUUID(), rest.root(), Instant.now(), Duration.ofMinutes(15))
                    .whenComplete((use, error) -> server.execute(() -> {
                        if (rests.get(player.getUUID()) != rest) return;
                        releaseRest(rest);
                        if (!online(player) || !reserved(player, use, error)) return;
                        if (!canRest(rest)) {
                            tell(player, "Acampamento interrompido após a reserva.");
                            return;
                        }
                        restoreHp(rest, level);
                    }));
        }));
    }

    private void releaseRest(Rest rest) {
        rests.remove(rest.player().getUUID(), rest);
        finishingRests.remove(rest);
    }

    private void restoreHp(Rest rest, int level) {
        var pokemon = rest.pokemon();
        int amount = healing(pokemon, level);
        if (amount <= 0) return;
        var event = new com.cobblemon.mod.common.api.events.pokemon.healing.PokemonHealedEvent(pokemon, amount, CAMP_HEAL);
        CobblemonEvents.POKEMON_HEALED.emit(event);
        if (event.isCanceled() || !canRest(rest)) {
            tell(rest.player(), "Cura do acampamento vetada.");
            return;
        }
        int actual = Math.max(0, Math.min(amount, event.getAmount()));
        if (actual > 0) pokemon.setCurrentHealth(pokemon.getCurrentHealth() + actual);
        tell(rest.player(), "Acampamento · HP " + rest.pokemonHp() + " → " + pokemon.getCurrentHealth()
                + "/" + pokemon.getMaxHealth() + ".");
    }

    private boolean inField(ServerPlayer player, PokemonSkill skill) {
        return !disabled && eligible(player, skill) && player.isAlive()
                && currentBattle(player) == null;
    }

    private static boolean injuredOwned(ServerPlayer player, Pokemon pokemon) {
        return player.getUUID().equals(pokemon.getOwnerUUID()) && pokemon.getCurrentHealth() > 0
                && pokemon.getCurrentHealth() < pokemon.getMaxHealth();
    }

    private static boolean reserved(ServerPlayer player, PokemonLedger.Use use, Throwable failure) {
        if (failure != null) {
            LOG.warn("Pokémon effect reservation failed", failure);
            tell(player, "Efeito temporariamente indisponível.");
            return false;
        }
        switch (use) {
            case RESERVED -> { return true; }
            case REPLAY -> tell(player, "Este efeito já foi usado.");
            case COOLDOWN -> tell(player, "Efeito em recarga.");
            case LIMIT -> tell(player, "Limite de usos atingido.");
            case INELIGIBLE -> tell(player, "Falta um recibo de campo elegível.");
        }
        return false;
    }

    private static int tell(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text).withStyle(net.minecraft.ChatFormatting.AQUA));
        return 1;
    }

    // Cobbreeding 2.4.1 posts PRE and POST synchronously before consuming the stack.
    // Use the original egg data for replay protection, never an offspring UUID as an egg serial.
    private record Egg(ServerPlayer player, net.minecraft.world.item.ItemStack stack, UUID fingerprint,
                       HatchEggEvent.Pre pre) {}
    private record Hatched(Egg egg, Pokemon pokemon) {}
    private final Map<ServerPlayer, Egg> eggs = new HashMap<>();
    private final List<Hatched> hatched = new ArrayList<>();

    private static boolean fromCobbreeding() {
        return StackWalker.getInstance().walk(frames -> frames.anyMatch(frame ->
                frame.getClassName().equals("ludichat.cobbreeding.PokemonEgg") && frame.getMethodName().equals("hatchEgg")));
    }

    private void beforeHatch(HatchEggEvent.Pre event) {
        var player = event.getPlayer();
        eggs.remove(player);
        if (player == null || event.isCanceled() || !fromCobbreeding() || !inField(player, PokemonSkill.BREEDER)) return;
        var registry = net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE;
        var timer = registry.get(net.minecraft.resources.ResourceLocation.parse("cobbreeding:timer"));
        var info = registry.get(net.minecraft.resources.ResourceLocation.parse("cobbreeding:egg_info"));
        if (timer == null || info == null) return;
        Egg candidate = null;
        for (var stack : player.getInventory().items) {
            if (!stack.getItem().getClass().getName().equals("ludichat.cobbreeding.PokemonEgg")
                    || !(stack.get(timer) instanceof Integer left) || left >= 0) continue;
            if (candidate != null || stack.getCount() != 1 || !(stack.get(info) instanceof String data) || data.isBlank()) {
                outcome(player, PokemonSkill.BREEDER, "Não foi possível identificar um único ovo pronto.");
                return;
            }
            candidate = new Egg(player, stack, UUID.nameUUIDFromBytes(data.getBytes(java.nio.charset.StandardCharsets.UTF_8)), event);
        }
        if (candidate != null) eggs.put(player, candidate);
        else outcome(player, PokemonSkill.BREEDER, "Ovo sem identificação confirmada.");
    }

    private void hatch(HatchEggEvent.Post event) {
        var player = event.getPlayer();
        var egg = eggs.remove(player);
        if (player == null || !online(player) || !observed(PokemonSkill.BREEDER)) return;
        if (egg != null && !egg.pre().isCanceled() && fromCobbreeding() && inField(player, PokemonSkill.BREEDER))
            hatched.add(new Hatched(egg, event.getPokemon()));
    }

    private void confirmHatch(Hatched proof) {
        var egg = proof.egg();
        var player = egg.player();
        var pokemon = proof.pokemon();
        if (!egg.stack().isEmpty() || !inField(player, PokemonSkill.BREEDER)
                || !player.getUUID().equals(pokemon.getOwnerUUID())) {
            outcome(player, PokemonSkill.BREEDER, "Consumo do ovo ou entrega não confirmados.");
            return;
        }
        var storage = Cobblemon.INSTANCE.getStorage();
        if (storage.getParty(player).get(pokemon.getUuid()) != pokemon
                && storage.getPC(player).get(pokemon.getUuid()) != pokemon) return;
        submit(PokemonSkill.BREEDER, "egg/" + egg.fingerprint(), player,
                new Encounter(egg.fingerprint(), species(pokemon), "cobbreeding:egg",
                        new PokemonLedger.Details(pokemon.getForm().getName(), ivs(pokemon), "")));
    }

    private static String ivs(Pokemon pokemon) {
        return java.util.stream.Stream.of("HP", "ATTACK", "DEFENCE", "SPECIAL_ATTACK", "SPECIAL_DEFENCE", "SPEED")
                .map(key -> String.valueOf(pokemon.getIvs().get(com.cobblemon.mod.common.api.pokemon.stats.Stats.valueOf(key))))
                .collect(java.util.stream.Collectors.joining("/"));
    }

    private boolean observed(PokemonSkill skill) {
        if (!config.skillEnabled(skill)) return false;
        long count = seen.merge(skill, 1L, Long::sum);
        if (count == 1) LOG.info("Pokémon observed first {} signal; signal alone grants no XP", skill.id);
        return true;
    }

    private boolean online(ServerPlayer player) {
        return ClassicGate.access().admits(player.getUUID()) && player.getServer() == server && server.getPlayerList().getPlayer(player.getUUID()) == player
                && player.getClass() == ServerPlayer.class && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL;
    }

    private static String species(Pokemon pokemon) {
        return pokemon.getSpecies().getResourceIdentifier().toString();
    }

    private static boolean validWild(Pokemon pokemon) {
        return pokemon.isWild() && pokemon.getOwnerUUID() == null
                && PokemonSpecies.getByIdentifier(pokemon.getSpecies().getResourceIdentifier()) == pokemon.getSpecies();
    }

    private static boolean pulseTarget(Pokemon pokemon) {
        return PokemonSkill.PULSE_TARGETS.contains(species(pokemon)) && !pokemon.getShiny()
                && !pokemon.isLegendary() && !pokemon.isMythical() && !pokemon.isUltraBeast()
                && pokemon.getForm() == pokemon.getSpecies().getStandardForm();
    }

    private boolean canCompare(ServerPlayer p) {
        return config.compareIvs() && config.skillEnabled(PokemonSkill.BREEDER) && fieldAvailable(p);
    }

    @Override public int compare(ServerPlayer player, int first, int second, int stat) {
        if (!canCompare(player)) return tell(player, "Comparação de IVs indisponível neste contexto.");
        if (first == second) return tell(player, "Escolha dois espaços diferentes da equipe.");
        var party = Cobblemon.INSTANCE.getStorage().getParty(player);
        var a = party.get(first);
        var b = second < 0 ? null : party.get(second);
        if (a == null || !owns(player, a, false) || second >= 0 && (b == null || !owns(player, b, false)))
            return tell(player, "Selecione Pokémon próprios na equipe.");
        ledger.book(player.getUUID(), PokemonSkill.BREEDER, List.of()).whenComplete((book, error) -> server.execute(() -> {
            if (!canCompare(player) || party.get(first) != a || !owns(player, a, false)
                    || b != null && (party.get(second) != b || !owns(player, b, false))) return;
            if (error != null) { tell(player, "Comparação indisponível."); return; }
            if (b == null && book.level() < 50) { tell(player, "Referência disponível no nível 50."); return; }
            tell(player, "Comparação de IVs · " + (first + 1) + " / " + (b == null ? "referência" : (second + 1)));
            tell(player, FieldBook.compare(ivs(a), b == null ? book.reference() : ivs(b), book.level(), stat));
        }));
        return 1;
    }

    @Override public int save(ServerPlayer player, String target, int slot) {
        String value;
        if (target != null) {
            if (!inField(player, PokemonSkill.RESEARCHER)) return tell(player, "Pesquisa indisponível.");
            value = canonical(target);
            if (PokemonSpecies.getByIdentifier(ResourceLocation.parse(value)) == null)
                return tell(player, "Espécie desconhecida nesta montagem.");
        } else {
            if (!canCompare(player)) return tell(player, "Comparação indisponível.");
            var pokemon = Cobblemon.INSTANCE.getStorage().getParty(player).get(slot);
            if (pokemon == null || !owns(player, pokemon, false)) return tell(player, "Selecione um parceiro próprio.");
            value = ivs(pokemon);
        }
        ledger.preference(player.getUUID(), target != null, value).whenComplete((message, error) -> server.execute(() -> {
            if (online(player)) tell(player, error == null ? message : "Não foi possível confirmar o registro.");
        }));
        return 1;
    }

    private static String canonical(String target) {
        if (target.startsWith("minecraft:")) return "cobblemon:" + target.substring(10);
        return target.contains(":") ? target : "cobblemon:" + target;
    }

    private static int healing(Pokemon pokemon, int level) {
        return Math.min(pokemon.getMaxHealth() - pokemon.getCurrentHealth(),
                (int) (pokemon.getMaxHealth() * (30L + level - 1) / 200));
    }

    private record SeenTarget(String species, int level) {}
    private final Map<ServerPlayer, SeenTarget> scanned = new WeakHashMap<>();

    @Override public int book(ServerPlayer owner, PokemonSkill skill, int page) {
        if (!config.skillEnabled(skill) || !fieldAvailable(owner)) return tell(owner, "Caderno indisponível neste contexto.");
        var team = new ArrayList<String>();
        var party = Cobblemon.INSTANCE.getStorage().getParty(owner);
        for (var member : party) if (owns(owner, member, false)) team.add(member.getUuid().toString());
        ledger.book(owner.getUUID(), skill, List.copyOf(team)).whenComplete((data, error) -> server.execute(() -> {
            if (!fieldAvailable(owner)) return;
            if (error != null) { tell(owner, "Caderno temporariamente indisponível."); return; }
            var lines = new ArrayList<String>();
            switch (skill) {
                case TRAINER, BOND -> {
                    var seen = scanned.get(owner);
                    var offer = campOffers.get(owner.getUUID());
                    int max = Cobblemon.INSTANCE.getConfig().getMaxPokemonFriendship();
                    for (int i = 0; i < 6; i++) {
                        var member = party.get(i);
                        if (member == null || !owns(owner, member, false) || !team.contains(member.getUuid().toString())) continue;
                        String label = (i + 1) + " · " + species(member);
                        if (skill == PokemonSkill.TRAINER) {
                            int minimum = (member.getLevel() * 3 + 4) / 5;
                            String text = "alvo a partir do nível " + minimum;
                            if (data.level() >= 15 && seen != null)
                                text += " · " + seen.species() + (seen.level() >= minimum ? " compatível" : " abaixo do mínimo");
                            if (offer != null && offer.partners().contains(member.getUuid()) && injuredOwned(owner, member))
                                text += " · Acampamento até +" + healing(member, data.level()) + " HP";
                            lines.add(label + " · " + text);
                        } else if (max > 0) {
                            var record = data.partners().getOrDefault(member.getUuid().toString(), FieldBook.Partner.EMPTY);
                            int next = 25 + Math.max(record.peak(), 25 * (int) (4L * member.getFriendship() / max));
                            String text = next > 100 ? "marcos completos" : "próximo marco " + next + "%";
                            if (member.getUuid().equals(chosen.get(owner))) text += " · dupla " + Math.min(2, record.victories()) + "/2";
                            if (data.level() >= 15 && record.last() < Instant.now().minusSeconds(604800).toEpochMilli())
                                text += " · sem registros há uma semana";
                            if (data.level() >= 30) text += " · " + record.achievements() + " conquistas";
                            lines.add((data.level() >= 50 ? "★ " : "") + label + " · " + text);
                        }
                    }
                }
                case BREEDER -> {
                    int ready = 0;
                    var timer = net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse("cobbreeding:timer"));
                    if (timer != null) for (var stack : owner.getInventory().items)
                        if (stack.get(timer) instanceof Integer left && left < 0 && stack.getCount() == 1) ready++;
                    lines.add("Ovos prontos no inventário · " + ready + " · confirme a eclosão para receber XP.");
                    lines.add("IVs · comparar <espaço> <espaço> [atributo de 1 a 6]");
                    if (data.level() >= 50) lines.add("referencia <espaço> · conferir <espaço> · " + data.reference());
                }
                case EVOLUTIONIST -> {
                    lines.add("Caminhos descobertos · " + data.paths().size());
                    if (data.level() >= 50) completedFamilies(data.paths(), lines);
                    lines.addAll(data.paths());
                }
                case POKEANGLER, RESEARCHER -> atlas(owner, skill, data, lines);
                case HUNTER -> lines.add("Diário e cotas · /skills pokemon hunter diario");
            }
            tell(owner, skill.label + " · Caderno · " + page);
            lines.stream().skip(8L * (page - 1)).limit(8).forEach(line -> tell(owner, line));
            if (lines.isEmpty()) tell(owner, "Ainda sem registros.");
            if (page * 8 < lines.size()) tell(owner, "Mais · /skills pokemon " + skill.id + " caderno " + (page + 1));
        }));
        return 1;
    }

    private void atlas(ServerPlayer player, PokemonSkill skill, FieldBook data, List<String> lines) {
        boolean fishing = skill == PokemonSkill.POKEANGLER;
        if (!fishing && data.level() >= 50) {
            lines.add("Lista de pesquisa · /skills pokemon researcher fixar <espécie>");
            data.pins().forEach(pin -> lines.add("★ " + pin));
        }
        if (data.level() >= 30 && (fishing || config.fieldRoute())) {
            indexRoutes();
            routes.entrySet().stream().filter(entry -> !data.atlas().containsKey(entry.getKey()))
                    .filter(entry -> !fishing || entry.getValue().stream()
                            .anyMatch(rule -> "fishing".equals(rule.getSpawnablePositionType().getName())))
                    .map(Map.Entry::getKey).sorted().limit(12)
                    .filter(id -> ResourceLocation.tryParse(id) != null && PokemonSpecies.getByIdentifier(ResourceLocation.parse(id)) != null)
                    .filter(id -> catalogue(player, ResourceLocation.parse(id), data.level(), List.of(), fishing).size() > 0)
                    .limit(fishing ? 1 : 3).forEach(id -> lines.add((fishing ? "Próxima pescaria · " : "Expedição · ") + id));
        }
        for (String fossil : data.fossils()) lines.add("★ Paleontologia · " + fossil);
        var environments = new java.util.TreeMap<String, List<String>>();
        data.atlas().forEach((id, biomes) -> biomes.forEach(biome ->
                environments.computeIfAbsent(biome, key -> new ArrayList<>()).add(id)));
        if (fishing && data.level() >= 15) environments.forEach((biome, species) -> {
            lines.add(biome + " · " + species.size() + " espécies");
            if (data.level() >= 50) for (var id : species) lines.add(biome + " · " + id);
        });
        data.atlas().forEach((id, biomes) -> lines.add(id + " · " + String.join(", ", biomes)));
    }

    private static void completedFamilies(Set<String> paths, List<String> lines) {
        var graph = new java.util.TreeMap<String, Set<String>>();
        var children = new java.util.HashSet<String>();
        for (var species : PokemonSpecies.getSpecies()) {
            String from = species.getResourceIdentifier().toString();
            var forms = new ArrayList<>(species.getForms());
            forms.add(species.getStandardForm());
            for (var form : forms) for (var evo : form.getEvolutions()) {
                String raw = evo.getResult().getSpecies();
                if (raw == null || canonical(raw).equals(from)) continue;
                children.add(canonical(raw));
                graph.computeIfAbsent(from, key -> new java.util.TreeSet<>()).add(canonical(raw));
            }
        }
        for (String root : graph.keySet()) {
            if (children.contains(root)) continue;
            var queue = new java.util.ArrayDeque<String>();
            var seen = new java.util.HashSet<String>();
            boolean complete = true;
            queue.add(root);
            while (!queue.isEmpty() && complete) {
                String parent = queue.removeFirst();
                if (!seen.add(parent)) continue;
                for (String child : graph.getOrDefault(parent, Set.of())) {
                    if (!paths.contains(parent + ">" + child)) { complete = false; break; }
                    queue.add(child);
                }
            }
            if (complete) lines.add("★ Família completa · " + root);
        }
    }

    @Override public void close() {
        disabled = true;
        subscriptions.forEach(ObservableSubscription::unsubscribe);
        subscriptions.clear();
        eggs.clear();
        hatched.clear();
        natural.clear();
        loading.close();
        restorable.clear();
        scheduled.clear();
        reloadData();
        outcomes.clear();
        chosen.clear();
        friendship.clear();
        endOfTick.clear();
        captures.clear();
        captureJoin.clear();
        battles.clear();
        nextLimitNotice.clear();
        if (!rejected.isEmpty()) LOG.info("Pokémon field checks by reason {}", rejected);
        spectators.clear();
        campOffers.clear();
        rests.clear();
        finishingRests.clear();
        pulses.clear();
        pulseBalls.clear();
        if (!seen.isEmpty()) LOG.info("Pokémon signals observed: {}", seen);
    }
}
