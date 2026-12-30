package com.bigbangcraft.bigbangskills.fabric.pokemon;

import com.bigbangcraft.bigbangskills.common.progression.LinearXpCurve;
import java.math.BigDecimal;

enum PokemonSkill {
    HUNTER("hunter", "Caçador Pokémon"),
    BREEDER("breeder", "Criador"),
    TRAINER("trainer", "Treinador"),
    RESEARCHER("researcher", "Pesquisador"),
    EVOLUTIONIST("evolutionist", "Evolucionista"),
    POKEANGLER("pokeangler", "Pescador Pokémon"),
    BOND("bond", "Companheirismo");

    // This list only limits the original catch-rate effect. XP uses the live registry.
    static final java.util.Set<String> PULSE_TARGETS = java.util.Set.of("cobblemon:weedle", "cobblemon:caterpie",
            "cobblemon:pidgey", "cobblemon:rattata", "cobblemon:zigzagoon", "cobblemon:wooper",
            "cobblemon:magikarp", "cobblemon:sentret", "cobblemon:hoothoot", "cobblemon:starly",
            "cobblemon:patrat", "cobblemon:pidove", "cobblemon:bidoof", "cobblemon:wurmple");

    boolean expansion() {
        return this == EVOLUTIONIST || this == POKEANGLER || this == BOND;
    }

    String guide() {
        return switch (this) {
            case EVOLUTIONIST -> "Evolução permanente própria · 24 XP e mais 12 na descoberta. Até 3 por caminho ao dia.";
            case POKEANGLER -> "Pesque um Pokémon com a Poké Rod. Por espécie ao dia, 3 encontros de 10 XP e 2 de 5 XP.";
            case BOND -> "Marcos de amizade · 18 XP. Escolha um parceiro e vença duas espécies com ele para ganhar 30 XP.";
            case TRAINER -> "Vença um selvagem sozinho usando um golpe. O alvo precisa ter ao menos 60% do nível do seu participante mais forte. Até 3 por espécie em 30 min.";
            case HUNTER -> "Capture qualquer espécie selvagem em campo permitido. Por espécie e por dia, as 3 primeiras capturas dão 12 XP e as 2 seguintes dão 6 XP.";
            case RESEARCHER -> "Escaneie qualquer espécie selvagem visível a até 32 blocos. A primeira ficha vale 18 XP. Procure novos habitats ou revisite na semana seguinte.";
            case BREEDER -> "Choque seus próprios ovos em campo. Até 3 eclosões por espécie ao dia, com 10 XP cada.";
        };
    }

    private static final LinearXpCurve CURVE = new LinearXpCurve(BigDecimal.valueOf(30), BigDecimal.valueOf(4));
    static final int MAX_XP = threshold(50);
    final String id;
    final String label;

    PokemonSkill(String id, String label) {
        this.id = id;
        this.label = label;
    }

    static int milestone(int before, int after, int max) {
        if (before < 0 || max <= 0 || after > max || before >= after) return 0;
        int quarter = (int) (4L * after / max);
        return quarter > 4L * before / max ? quarter * 25 : 0;
    }

    static int threshold(int level) {
        return CURVE.totalXpForLevel(level).intValueExact();
    }

    static int level(int xp) {
        return CURVE.levelAt(BigDecimal.valueOf(xp), 50);
    }
}
