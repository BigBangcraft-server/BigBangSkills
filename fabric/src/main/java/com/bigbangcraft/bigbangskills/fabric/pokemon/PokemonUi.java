package com.bigbangcraft.bigbangskills.fabric.pokemon;

import net.minecraft.server.level.ServerPlayer;
import java.util.List;

interface PokemonUi extends AutoCloseable {
    int route(ServerPlayer player, String species);
    int pulse(ServerPlayer player);
    int choose(ServerPlayer player, int slot);
    int guide(ServerPlayer player, int slot);
    int camp(ServerPlayer player, int slot);
    boolean fieldAvailable(ServerPlayer player);
    default void reloadData() {}
    default String lastResult(ServerPlayer player, PokemonSkill skill) { return ""; }
    void entityLoaded(net.minecraft.world.entity.Entity entity);
    void tick();
    List<String> context(ServerPlayer player);
    int compare(ServerPlayer player, int first, int second, int stat);
    int save(ServerPlayer player, String species, int slot);
    int book(ServerPlayer player, PokemonSkill skill, int page);
}
