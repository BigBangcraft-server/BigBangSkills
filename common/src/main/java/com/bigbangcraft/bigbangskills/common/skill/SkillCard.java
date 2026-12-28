package com.bigbangcraft.bigbangskills.common.skill;

import com.bigbangcraft.bigbangskills.common.ability.*;
import com.bigbangcraft.bigbangskills.common.config.*;
import com.bigbangcraft.bigbangskills.common.progression.SkillProgress;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

public final class SkillCard {
    private SkillCard() {}

    public static String name(String key) {
        return SkillMessages.text(key, Locale.forLanguageTag("pt-BR"));
    }

    public static String number(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString().replace('.', ',');
    }

    public static List<String> progress(BigDecimal xp, BigDecimal floor, BigDecimal next) {
        if (next == null) return List.of("Nível máximo", number(xp) + " XP total");
        var left = next.subtract(xp).max(BigDecimal.ZERO);
        var span = next.subtract(floor);
        int percent = span.signum() <= 0 ? 0 : Math.clamp(
                xp.subtract(floor).multiply(BigDecimal.valueOf(100)).divide(span, 0, RoundingMode.DOWN).longValue(), 0, 100);
        return List.of("|".repeat(percent / 10) + "·".repeat(10 - percent / 10) + " " + percent + "%",
                number(xp) + " XP total", "Faltam " + number(left) + " XP");
    }

    public static List<String> overview(SkillDefinition skill, SkillProgress state) {
        return overview(skill, state, a -> true);
    }

    public static List<String> overview(SkillDefinition skill, SkillProgress state,
                                        java.util.function.Predicate<AbilityDefinition> available) {
        var lines = new ArrayList<String>();
        if (!skill.enabled()) lines.add("Desativada");
        int level = state.level();
        if (SkillRelationships.isChild(skill.id())) {
            lines.add("Média dos níveis de");
            for (var parent : SkillRelationships.parents(skill.id())) lines.add(name("bigbangskills.skill." + parent.path()));
        } else {
            lines.addAll(progress(state.totalXp(), skill.curve().totalXpForLevel(level),
                    level >= skill.maxLevel() ? null : skill.curve().totalXpForLevel(level + 1)));
        }
        var list = DefaultAbilityCatalog.all().getOrDefault(skill.id(), List.of());
        var enabled = list.stream().filter(available).toList();
        lines.add("Liberadas no servidor · " + enabled.stream().filter(a -> a.unlockLevel() <= level).count() + "/" + enabled.size());
        enabled.stream().flatMap(a -> a.rankUnlockLevels().stream().filter(n -> n > level && n <= skill.maxLevel())
                .map(n -> Map.entry(n, a))).min(Map.Entry.comparingByKey()).ifPresent(e -> {
                    lines.add("Próximo marco · Nv. " + e.getKey());
                    lines.add(name("bigbangskills.ability." + e.getValue().id()));
                });
        return lines;
    }

    // Base rolls for an eligible action at full strength. Secondary loot rolls are separate.
    public static OptionalDouble chance(AbilityDefinition a, int level, SkillFormulaConfig f) {
        String id = a.id();
        int rank = a.rankForLevel(level);
        if (rank == 0) return OptionalDouble.empty();
        return switch (id) {
            case "acrobatics.dodge", "acrobatics.roll" -> OptionalDouble.of(SkillChance.linearPercent(level,
                    (int) f.value(id + "_max_level"), f.value(id + "_chance_max")));
            case "axes.greater_impact", "axes.armor_impact" -> OptionalDouble.of(f.value("combat." + id + "_percent"));
            case "taming.fast_food_service" -> OptionalDouble.of(f.value("taming.fast_food_chance"));
            case "repair.arcane_forging" -> OptionalDouble.of(f.value("repair.arcane_forging_keep_rank_" + Math.min(8, rank)));
            case "woodcutting.knock_on_wood" -> OptionalDouble.of(rank >= 2 && f.value("woodcutting.knock_on_wood_xp_orb_enabled") > 0 ? 10 : 0);
            case "taming.pummel" -> OptionalDouble.of(f.value("taming.pummel_chance"));
            case "fishing.shake" -> {
                var fishing = new FishingEngine(3, 10, f);
                yield OptionalDouble.of(fishing.shakeChance(fishing.shakeRank(level)));
            }
            case "spears.momentum", "maces.cripple", "swords.rupture" -> OptionalDouble.of(Math.min(
                    f.value("combat." + id + "_max_percent"),
                    f.value("combat." + id + "_chance_rank_" + Math.min(id.equals("spears.momentum") ? 10 : 4, rank))));
            default -> {
                String key = id.replace("critical_strikes", "critical");
                if (f.values().containsKey("combat." + key + "_max_level")) key = "combat." + key;
                yield f.values().containsKey(key + "_max_level") && f.values().containsKey(key + "_max_percent")
                        ? OptionalDouble.of(SkillChance.linearPercent(level, (int) f.value(key + "_max_level"), f.value(key + "_max_percent")))
                        : OptionalDouble.empty();
            }
        };
    }

    public static String effect(AbilityDefinition a) {
        String key = a.id().split("\\.")[1];
        if (key.endsWith("_limit_break")) return "Dano extra conforme a armadura e o modo de combate.";
        return switch (key) {
            case "dodge" -> "Reduz o dano recebido.";
            case "roll" -> "Amortece quedas. Agachar dobra a chance até 100%.";
            case "catalysis" -> "Acelera o preparo de poções.";
            case "concoctions" -> "Libera receitas de poções.";
            case "arrow_retrieval" -> "Recupera flechas disparadas.";
            case "daze" -> "Atordoa e causa dano extra.";
            case "skill_shot", "powered_shot" -> "Aumenta o dano do disparo.";
            case "armor_impact" -> "Desgasta a armadura do alvo.";
            case "axe_mastery", "spear_mastery", "crush", "stab", "impale", "steel_arm_style" -> "Aumenta o dano do golpe.";
            case "critical_strikes" -> "Multiplica o dano crítico.";
            case "greater_impact" -> "Golpe com dano e recuo extras.";
            case "skull_splitter", "serrated_strikes" -> "Atinge alvos próximos ao golpe.";
            case "trick_shot" -> "Permite ricochetes da flecha.";
            case "archaeology" -> "Encontra tesouros ao escavar.";
            case "giga_drill_breaker" -> "Acelera a pá e sorteia tesouros três vezes.";
            case "fishermans_diet" -> "Peixes saciam mais a fome.";
            case "ice_fishing" -> "Permite pescar através do gelo em biomas frios.";
            case "magic_hunter" -> "Pode encantar tesouros da pesca.";
            case "master_angler" -> "Reduz a espera pela fisgada.";
            case "treasure_hunter" -> "Aumenta o XP normal da pesca conforme o grau.";
            case "shake" -> "Usa o anzol para obter itens de criaturas.";
            case "double_drops", "harvest_lumber", "green_terra" -> "Um item extra em blocos elegíveis.";
            case "super_breaker" -> "Acelera a picareta. O bônus depende do sorteio.";
            case "verdant_bounty", "mother_lode", "clean_cuts" -> "Dois itens extras em blocos elegíveis.";
            case "farmers_diet" -> "Vegetais saciam mais a fome.";
            case "green_thumb" -> "Ajuda a replantar cultivos.";
            case "hylian_luck" -> "Busca tesouros na vegetação.";
            case "shroom_thumb" -> "Usa cogumelos para criar micélio.";
            case "cripple" -> "Aplica lentidão ao alvo.";
            case "bigger_bombs" -> "Amplia o alcance da explosão.";
            case "blast_mining" -> "Usa TNT para minerar blocos.";
            case "demolitions_expertise" -> "Reduz o dano de explosões.";
            case "arcane_forging" -> "Ajuda a manter encantamentos no reparo.";
            case "repair_mastery" -> "Restaura mais durabilidade.";
            case "super_repair" -> "Dobra a durabilidade reparada.";
            case "scrap_collector" -> "Recupera materiais do item.";
            case "arcane_salvage" -> "Recupera encantamentos do item.";
            case "fuel_efficiency" -> "Prolonga a queima de combustível.";
            case "second_smelt" -> "Produz uma unidade extra se houver espaço.";
            case "understanding_the_art" -> "Aumenta a XP da fornalha.";
            case "momentum" -> "Concede velocidade após o golpe.";
            case "counter_attack" -> "Devolve parte do dano ao atacante.";
            case "rupture" -> "Causa sangramento periódico.";
            case "beast_lore" -> "Mostra dados da criatura.";
            case "call_of_the_wild" -> "Invoca animais com materiais específicos.";
            case "environmentally_aware" -> "Protege o animal contra quedas.";
            case "fast_food_service" -> "Cura o animal ao atacar.";
            case "gore" -> "Multiplica o dano do animal.";
            case "holy_hound" -> "Protege o animal de dano mágico.";
            case "pummel" -> "O animal pode repelir o alvo.";
            case "sharpened_claws" -> "Aumenta o dano do animal.";
            case "shock_proof" -> "Reduz o dano explosivo no animal.";
            case "thick_fur" -> "Reduz o dano de fogo no animal.";
            case "arrow_deflect" -> "Desvia flechas sem arma.";
            case "berserk" -> "Multiplica o dano dos punhos.";
            case "block_cracker" -> "Racha blocos com a mão vazia.";
            case "disarm" -> "Tenta desarmar o oponente.";
            case "iron_grip" -> "Resiste ao desarme.";
            case "knock_on_wood" -> "Grau 2 gera orbes de XP com Lenhador.";
            case "leaf_blower" -> "Remove folhas ao derrubar árvores.";
            case "tree_feller" -> "Derruba troncos ligados com o machado.";
            default -> "Efeito em avaliação.";
        };
    }
}
