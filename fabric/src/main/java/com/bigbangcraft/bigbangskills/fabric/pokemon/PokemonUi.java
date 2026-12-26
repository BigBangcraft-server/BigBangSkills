package com.bigbangcraft.bigbangskills.fabric.pokemon;

import net.minecraft.server.level.ServerPlayer;
import java.util.List;

interface PokemonUi extends AutoCloseable {
    int route(ServerPlayer player, String species);
    int pulse(ServerPlayer player);
    int camp(ServerPlayer player, int slot);
    boolean fieldAvailable(ServerPlayer player);
    void tick();
    List<String> context(ServerPlayer player);
    List<String> compare(ServerPlayer player, int first, int second);
}
