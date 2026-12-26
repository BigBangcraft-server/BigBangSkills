package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.bigbangcraft.bigbangskills.platform.ClassicGate;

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
    // Explicit ordinary species accepted for the first field observation trial.
    private static final Set<String> COMMON = Set.of("cobblemon:weedle", "cobblemon:caterpie",
            "cobblemon:pidgey", "cobblemon:rattata", "cobblemon:zigzagoon", "cobblemon:wooper",
            "cobblemon:magikarp", "cobblemon:sentret", "cobblemon:hoothoot", "cobblemon:starly",
            "cobblemon:patrat", "cobblemon:pidove", "cobblemon:bidoof", "cobblemon:wurmple");
    private record Encounter(UUID pokemon, String species, String biome) {}
    private record CaptureAttempt(ServerPlayer player, Pokemon pokemon, Encounter encounter, long tick) {}
    private record WildBattle(ServerPlayer session, PlayerBattleActor player, PokemonBattleActor opponent, PokemonEntity target, Encounter encounter,
                              int opponentLevel, Map<UUID, Integer> levels) {}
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
    private final WeakHashMap<PokemonEntity, Encounter> natural = new WeakHashMap<>();
    private final WeakHashMap<EmptyPokeBallEntity, CaptureAttempt> captures = new WeakHashMap<>();
    private final ActivityProbe.Spectators<PokemonBattle> spectators = new ActivityProbe.Spectators<>();
    private final WeakHashMap<PokemonBattle, WildBattle> battles = new WeakHashMap<>();
    private final EnumMap<PokemonSkill, Long> seen = new EnumMap<>(PokemonSkill.class);
    private boolean disabled;

    public Cobblemon184(MinecraftServer server, PokemonConfig config, PokemonLedger ledger) {
        this.server = server;
        this.config = config;
        this.ledger = ledger;
        this.activities = new ActivityContexts(PokemonBattle.class, config.pack());
        try {
            listen(CobblemonEvents.POKEMON_ENTITY_SPAWN, this::spawn);
            listen(CobblemonEvents.POKEMON_SCANNED, this::scan);
            if (config.hunter()) {
                listen(CobblemonEvents.THROWN_POKEBALL_HIT, this::hit);
                if (config.pulse()) listen(CobblemonEvents.POKEMON_CATCH_RATE, this::applyPulse);
                listen(CobblemonEvents.POKEMON_CAPTURED, this::capture);
            }
            listen(CobblemonEvents.BATTLE_STARTED_POST, this::battleStart);
            listen(CobblemonEvents.BATTLE_ENDED, this::battle);
            if (config.hatchCredit()) listen(CobblemonEvents.HATCH_EGG_PRE, this::beforeHatch);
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
        if (event.isCanceled() || !config.activeContext() || !ClassicGate.allows(entity) || !(event.getSpawner() instanceof PlayerSpawner)
                || entity.level().dimension() != Level.OVERWORLD || !ordinary(entity.getPokemon())) return;
        var biome = entity.level().getBiome(entity.blockPosition()).unwrapKey();
        biome.ifPresent(key -> natural.put(entity,
                new Encounter(entity.getPokemon().getUuid(), species(entity.getPokemon()), key.location().toString())));
    }

    private void scan(PokemonScannedEvent event) {
        var player = event.getPlayer();
        if (!online(player) || !observed(PokemonSkill.RESEARCHER)) return;
        if (!eligible(player, PokemonSkill.RESEARCHER)
                || !(event.getScannedEntity() instanceof PokemonEntity entity)
                || !ClassicGate.allows(player, entity) || player.level().dimension() != Level.OVERWORLD || entity.level() != player.level() || !entity.isAlive() || !ordinary(entity.getPokemon())
                || !player.hasLineOfSight(entity) || player.distanceToSqr(entity) > 32 * 32
                || event.getScannedPokemonEntityData().getDisguise() != null
                || event.getScannedPokemonEntityData().getPokemon() != entity.getPokemon()
                || currentBattle(player) != null) return;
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
                || currentBattle(player) != null
                || !ball.getPokeBall().getName().getNamespace().equals("cobblemon")) return;
        var encounter = currentEncounter(target);
        if (encounter == null || !ClassicGate.allows(target)) return;
        captures.putIfAbsent(ball, new CaptureAttempt(player, target.getPokemon(), encounter,
                player.level().getGameTime()));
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
                || target.getPokemon().getForm() != target.getPokemon().getSpecies().getStandardForm()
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
        if (attempt == null || attempt.player() != player || attempt.pokemon() != pokemon
                || !eligible(player, PokemonSkill.HUNTER) || ball.getOwner() != player
                || !ClassicGate.allows(ball) || player.level() != ball.level() || !player.getUUID().equals(pokemon.getOwnerUUID())
                || player.level().getGameTime() < attempt.tick()
                || player.level().getGameTime() - attempt.tick() > 300
                || !attempt.encounter().pokemon().equals(pokemon.getUuid())
                || !attempt.encounter().species().equals(species(pokemon))
                || currentBattle(player) != null) return;
        var storage = Cobblemon.INSTANCE.getStorage();
        if (storage.getParty(player).get(pokemon.getUuid()) != pokemon
                && storage.getPC(player).get(pokemon.getUuid()) != pokemon) return;
        var pulse = pulses.get(player.getUUID());
        if (pulse != null && pokemon.getUuid().equals(pulse.target())) pulses.remove(player.getUUID());
        natural.remove(ball.getCapturingPokemon());
        submit(PokemonSkill.HUNTER, "capture/" + pokemon.getUuid(), player, attempt.encounter(),
                "Captura de campo registrada.");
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
        if (!config.trainerCredit() || !battle.isPvW() || battle.getPlayers().size() != 1) return;
        var player = battle.getPlayers().getFirst();
        if (!eligible(player, PokemonSkill.TRAINER, battle)
                || !(battle.getActor(player) instanceof PlayerBattleActor actor)) return;
        PokemonBattleActor opponent = null;
        int actors = 0;
        for (var member : battle.getActors()) {
            actors++;
            if (member instanceof PokemonBattleActor wild) opponent = wild;
        }
        if (actors != 2 || opponent == null || opponent.getEntity() == null
                || !ClassicGate.allows(opponent.getEntity()) || opponent.getEntity().level() != player.level()) return;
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
        battles.putIfAbsent(battle, new WildBattle(player, actor, opponent, opponent.getEntity(), encounter,
                opponent.getPokemon().getOriginalPokemon().getLevel(), Map.copyOf(levels)));
    }

    private void battle(BattleEndedEvent event) {
        var battle = event.getBattle();
        spectators.ended(battle);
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
        if (player == null || player != proof.session() || !eligible(player, PokemonSkill.TRAINER, battle)) return;
        if (!ClassicGate.allows(proof.target()) || player.level() != proof.target().level()) return;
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
        String root = "battle/" + battle.getBattleId() + "/" + player.getUUID();
        Set<UUID> partners = new java.util.HashSet<>();
        for (var entry : proof.player().getPokemonList()) {
            if (proof.levels().containsKey(entry.getUuid()) && entry.getFacedOpponents().contains(opponent)) {
                partners.add(entry.getUuid());
            }
        }
        int expires = server.getTickCount() + 1200;
        submit(PokemonSkill.TRAINER, root, player, proof.encounter(), "Vitória de campo registrada.", battle, () -> {
            if (config.camp() && !partners.isEmpty() && inField(player, PokemonSkill.TRAINER)) {
                campOffers.put(player.getUUID(), new CampOffer(player, root, Set.copyOf(partners), expires));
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
        return entity.isAlive() && ordinary(pokemon) && encounter != null
                && encounter.pokemon().equals(pokemon.getUuid()) && encounter.species().equals(species(pokemon))
                ? encounter : null;
    }

    private boolean eligible(ServerPlayer player, PokemonSkill skill) {
        return eligible(player, skill, null);
    }

    private boolean eligible(ServerPlayer player, PokemonSkill skill, PokemonBattle wild) {
        return !disabled && config.activeContext() && config.mode() == PokemonConfig.Mode.ACTIVE
                && config.skillEnabled(skill) && player.isAlive()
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
        lines.add(field ? "Contexto Pokemon: CAMPO" : "Contexto Pokemon: BLOQUEADO");
        if (battle != null) lines.add("Cobblemon: batalha em andamento");
        if (observing) lines.add("Cobblemon: PROTECTED (espectador de batalha)");
        if (player.level().dimension() != Level.OVERWORLD) lines.add("Dimensão fora do campo da skill");
        if (disabled || !online(player) || !player.isAlive()) lines.add("Sessão indisponível para efeitos de campo");
        for (var result : results) {
            lines.add(result.provider() + ": " + result.state() + " (" + result.coverage() + ")");
        }
        return lines;
    }

    private void submit(PokemonSkill skill, String root, ServerPlayer player, Encounter encounter, String feedback) {
        submit(skill, root, player, encounter, feedback, null, () -> {});
    }

    private void submit(PokemonSkill skill, String root, ServerPlayer player, Encounter encounter, String feedback,
                        PokemonBattle wild, Runnable committed) {
        if (!eligible(player, skill, wild)) return;
        var action = new PokemonLedger.Action(root, skill, player.getUUID(), encounter.pokemon(),
                encounter.species(), encounter.biome(), Instant.now());
        int percent = com.bigbangcraft.bigbangskills.fabric.HeadRate.percent(player, skill.id);
        ledger.submit(action, percent).whenComplete((result, failure) -> {
            if (failure != null) LOG.warn("Pokémon field receipt could not be confirmed", failure);
            else if (result == PokemonLedger.Result.CONFLICT) LOG.warn("Conflicting Pokémon field receipt for {}", skill.id);
            else if (result == PokemonLedger.Result.APPLIED) server.execute(() -> {
                if (online(player)) {
                    tell(player, feedback);
                    committed.run();
                }
            });
        });
    }

    @Override public int route(ServerPlayer player, String target) {
        if (!config.fieldRoute() || !inField(player, PokemonSkill.RESEARCHER)) {
            return tell(player, "Rota de campo indisponível neste contexto.");
        }
        String id = target.startsWith("minecraft:") ? "cobblemon:" + target.substring(10) : target;
        if (!COMMON.contains(id)) return tell(player, "Espécie fora do catálogo público de campo.");
        var speciesId = net.minecraft.resources.ResourceLocation.parse(id);
        ledger.view(player.getUUID()).whenComplete((view, failure) -> server.execute(() -> {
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
            var hints = catalogue(player, speciesId, level, view.habitats());
            if (hints.isEmpty()) {
                tell(player, "Sem regra comum de habitat verificável para essa espécie na montagem atual.");
                return;
            }
            ledger.reserveEffect(PokemonLedger.Effect.ROUTE, player.getUUID(), UUID.randomUUID().toString(),
                    Instant.now(), Duration.ofSeconds(300 - 4L * (level - 1)))
                    .whenComplete((use, error) -> server.execute(() -> {
                        if (!inField(player, PokemonSkill.RESEARCHER)) return;
                        if (!reserved(player, use, error)) return;
                        tell(player, "Rota de campo · " + id + " · catálogo ativo de spawn comum");
                        hints.forEach(hint -> tell(player, hint));
                        tell(player, "A regra pode exigir outras condições. O habitat não garante um encontro.");
                    }));
        }));
        return 1;
    }

    private List<String> catalogue(ServerPlayer player, net.minecraft.resources.ResourceLocation target,
                                   int level, List<String> observedBiomes) {
        var pool = com.cobblemon.mod.common.api.spawning.CobblemonSpawnPools.INSTANCE.getWORLD_SPAWN_POOL();
        var registry = player.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        Map<String, String> places = new java.util.TreeMap<>();
        for (var detail : pool.getDetails()) {
            if (!(detail instanceof com.cobblemon.mod.common.api.spawning.detail.PokemonSpawnDetail rule)
                    || !"common".equals(rule.getBucket()) || !rule.isValid() || !rule.isModDependencySatisfied()
                    || !rule.getNeededInstalledMods().isEmpty() || !rule.getNeededUninstalledMods().isEmpty()
                    || !Float.isFinite(rule.getWeight()) || rule.getWeight() <= 0
                    || !"grounded".equals(rule.getSpawnablePositionType().getName())
                    || Boolean.TRUE.equals(rule.getPokemon().getShiny()) || rule.getPokemon().getForm() != null) continue;
            var name = rule.getPokemon().getSpecies();
            if (name == null || !target.toString().equals(name) && !target.getPath().equals(name)) continue;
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
                            places.putIfAbsent(biome, biome + schedule);
                        });
            }
        }
        return places.entrySet().stream()
                .sorted(java.util.Comparator.<Map.Entry<String, String>, Boolean>comparing(
                        entry -> level >= 15 && observedBiomes.contains(entry.getKey())).thenComparing(Map.Entry::getKey))
                .limit(level >= 5 ? 2 : 1)
                .map(entry -> entry.getValue() + (level >= 15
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
        battles.entrySet().removeIf(entry -> !eligible(entry.getValue().session(), PokemonSkill.TRAINER, entry.getKey()));
        eggs.clear();
        if (!hatched.isEmpty()) {
            var completed = List.copyOf(hatched);
            hatched.clear();
            for (var proof : completed) confirmHatch(proof);
        }
        pulses.values().removeIf(pulse -> tick > pulse.expiresAt() || !inField(pulse.player(), PokemonSkill.HUNTER));
        captures.values().removeIf(attempt -> !inField(attempt.player(), PokemonSkill.HUNTER)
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
        int cap = (int) (pokemon.getMaxHealth() * (30L + level - 1) / 200);
        int amount = Math.min(pokemon.getMaxHealth() - pokemon.getCurrentHealth(), cap);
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
        player.sendSystemMessage(Component.literal(text));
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
            if (candidate != null || stack.getCount() != 1 || !(stack.get(info) instanceof String data) || data.isBlank()) return;
            candidate = new Egg(player, stack, UUID.nameUUIDFromBytes(data.getBytes(java.nio.charset.StandardCharsets.UTF_8)), event);
        }
        if (candidate != null) eggs.put(player, candidate);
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
                || !player.getUUID().equals(pokemon.getOwnerUUID())) return;
        var storage = Cobblemon.INSTANCE.getStorage();
        if (storage.getParty(player).get(pokemon.getUuid()) != pokemon
                && storage.getPC(player).get(pokemon.getUuid()) != pokemon) return;
        submit(PokemonSkill.BREEDER, "egg/" + egg.fingerprint(), player,
                new Encounter(egg.fingerprint(), species(pokemon), "cobbreeding:egg"), "Eclosão de campo registrada.");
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

    private static boolean ordinary(Pokemon pokemon) {
        return pokemon.isWild() && pokemon.getOwnerUUID() == null && !pokemon.getShiny()
                && !pokemon.isLegendary() && !pokemon.isMythical() && !pokemon.isUltraBeast()
                && COMMON.contains(species(pokemon));
    }

    @Override public List<String> compare(ServerPlayer player, int first, int second) {
        if (!inField(player, PokemonSkill.BREEDER)) {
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
        eggs.clear();
        hatched.clear();
        natural.clear();
        captures.clear();
        battles.clear();
        spectators.clear();
        campOffers.clear();
        rests.clear();
        finishingRests.clear();
        pulses.clear();
        pulseBalls.clear();
        if (!seen.isEmpty()) LOG.info("Pokémon signals observed: {}", seen);
    }
}
