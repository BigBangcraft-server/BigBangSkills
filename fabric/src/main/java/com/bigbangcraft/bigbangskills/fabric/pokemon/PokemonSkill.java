package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.bigbangcraft.bigbangskills.common.progression.LinearXpCurve;
import java.math.BigDecimal;

enum PokemonSkill {
    HUNTER("hunter", "Caçador Pokémon"),
    BREEDER("breeder", "Criador"),
    TRAINER("trainer", "Treinador"),
    RESEARCHER("researcher", "Pesquisador");

    private static final LinearXpCurve CURVE = new LinearXpCurve(BigDecimal.valueOf(30), BigDecimal.valueOf(4));
    static final int MAX_XP = threshold(50);
    final String id;
    final String label;

    PokemonSkill(String id, String label) {
        this.id = id;
        this.label = label;
    }

    static int threshold(int level) {
        return CURVE.totalXpForLevel(level).intValueExact();
    }

    static int level(int xp) {
        return CURVE.levelAt(BigDecimal.valueOf(xp), 50);
    }
}
