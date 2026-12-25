package com.bigbangcraft.bigbangskills.fabric.pokemon;

import net.minecraft.server.level.ServerPlayer;
import java.util.List;

interface PokemonUi extends AutoCloseable {
    List<String> compare(ServerPlayer player, int first, int second);
}
