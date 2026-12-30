package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.CobblemonItems;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.entity.SpawnEvent;
import com.cobblemon.mod.common.api.events.pokemon.FossilRevivedEvent;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.spawning.detail.PokemonSpawnAction;
import com.cobblemon.mod.common.api.spawning.detail.PokemonSpawnDetail;
import com.cobblemon.mod.common.api.spawning.fishing.FishingSpawnCause;
import com.cobblemon.mod.common.api.spawning.position.FishingSpawnablePosition;
import com.cobblemon.mod.common.api.spawning.spawner.PlayerSpawner;
import com.cobblemon.mod.common.entity.fishing.PokeRodFishingBobberEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public final class FieldLab implements ModInitializer {
    private PlayerSpawner spawner;
    private boolean started;
    private int stage;
    private com.cobblemon.mod.common.pokemon.Pokemon evolving;

    @Override public void onInitialize() {
        if (Files.isRegularFile(Path.of("disposable-camp-test"))) {
            ServerTickEvents.END_SERVER_TICK.register(server -> {
                if (started) return;
                var owner = server.getPlayerList().getPlayerByName("SkillLabA");
                if (owner == null) return;
                var member = Cobblemon.INSTANCE.getStorage().getParty(owner).get(0);
                if (member == null) return;
                started = true;
                member.setCurrentHealth(member.getMaxHealth() - 4);
                System.out.println("FIELD_CAMP injured");
            });
            return;
        }
        if (!Files.isRegularFile(Path.of("disposable-field-test"))) return;
        CobblemonEvents.POKEMON_ENTITY_SPAWN.subscribe((Consumer<SpawnEvent<PokemonEntity>>) event -> {
            if (event.getSpawner() instanceof PlayerSpawner source) spawner = source;
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (started && evolving != null && ++stage == 80) {
                var evolution = evolving.getEvolutions().iterator().next();
                evolution.forceEvolve(evolving);
                System.out.println("FIELD_EVOLVE requested=" + evolution.getResult().getSpecies());
            }
            if (started && evolving != null && Files.isRegularFile(Path.of("exercise-pokerod"))) {
                evolving = null;
                fish(server.getPlayerList().getPlayerByName("SkillLabA"));
            }
            if (started || spawner == null || !Files.isRegularFile(Path.of("exercise-field"))) return;
            var owner = server.getPlayerList().getPlayerByName("SkillLabA");
            if (owner == null) return;
            started = true;
            exercise(owner);
        });
    }

    private void exercise(ServerPlayer owner) {
        int forms = 0, implemented = 0;
        for (var species : PokemonSpecies.getSpecies()) {
            if (PokemonSpecies.getByIdentifier(species.getResourceIdentifier()) != species)
                throw new AssertionError(species.getName());
            if (species.getImplemented()) implemented++;
            for (var form : species.getForms()) {
                if (form.getSpecies() != species || form.getName() == null)
                    throw new AssertionError(species.getResourceIdentifier());
                forms++;
            }
        }
        System.out.println("FIELD_REGISTRY species=" + PokemonSpecies.getSpecies().size() + " forms=" + forms
                + " implemented=" + implemented);
        var party = Cobblemon.INSTANCE.getStorage().getParty(owner);
        var partner = PokemonSpecies.getByIdentifier(ResourceLocation.parse("cobblemon:magikarp")).create(20);
        party.add(partner);
        partner.setFriendship(1, false);
        partner.incrementFriendship(80, true);
        var fossil = PokemonSpecies.getByIdentifier(ResourceLocation.parse("cobblemon:omanyte")).create(5);
        CobblemonEvents.FOSSIL_REVIVED.post(new FossilRevivedEvent(fossil, owner));
        party.add(fossil);
        CobblemonEvents.FOSSIL_REVIVED.post(new FossilRevivedEvent(fossil, owner));
        var unclaimed = PokemonSpecies.getByIdentifier(ResourceLocation.parse("cobblemon:kabuto")).create(5);
        CobblemonEvents.FOSSIL_REVIVED.post(new FossilRevivedEvent(unclaimed, owner));
        evolving = partner;
    }

    private void fish(ServerPlayer owner) {
        var rod = new ItemStack(CobblemonItems.POKE_ROD);
        var world = owner.serverLevel();
        var bobber = new PokeRodFishingBobberEntity(owner, ResourceLocation.parse("cobblemon:poke_rod"),
                rod, world, 0, 0, ItemStack.EMPTY);
        bobber.setPos(owner.position().add(0, 1, 4));
        // Trigger the native retrieval method without broadcasting an artificial cast to the client.
        var cause = new FishingSpawnCause(spawner, bobber, rod, 0);
        var position = new FishingSpawnablePosition(cause, world, bobber.blockPosition(), List.of());
        var detail = new PokemonSpawnDetail();
        detail.getPokemon().setSpecies("magikarp");
        var action = new PokemonSpawnAction(position, "common", detail, detail.getPokemon(), ItemStack.EMPTY,
                detail.getDrops(), new kotlin.ranges.IntRange(5, 5));
        bobber.setPlannedSpawnAction(action);
        System.out.println("FIELD_FISH spawned=" + bobber.spawnPokemonFromFishing(owner, rod, action));
        bobber.discard();
    }
}
