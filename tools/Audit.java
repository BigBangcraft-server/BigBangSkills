package com.bigbangcraft.bigbangskills.persistence;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.ability.*;
import com.bigbangcraft.bigbangskills.common.config.*;
import com.bigbangcraft.bigbangskills.common.skill.*;
import java.math.*;
import java.util.*;
import java.nio.file.*;
import static com.bigbangcraft.bigbangskills.persistence.KeyPolicy.*;

/** Run via tools/audit.sh after compiling the modules. No game, network or player data. */
public class Audit {
    static final Locale PT = Locale.forLanguageTag("pt-BR");
    static final String[] PROFILES = {"iniciante","intermediario","veterano"};
    static final boolean RETRO = com.bigbangcraft.bigbangskills.common.progression.ProgressionScale.RETRO_MODE;
    static final int[] LEVEL = RETRO ? new int[]{0,50,250} : new int[]{1,5,25};
    static final int GOAL = RETRO ? 50 : 5;
    static final List<String> matrix = new ArrayList<>(), pace = new ArrayList<>(), actions = new ArrayList<>();
    static final List<String> keys = new ArrayList<>(), formulas = new ArrayList<>();
    record Scenario(String action, double xp, int beginner, int intermediate, int veteran) {}

    static Scenario scenario(SkillId id, GameplayService game) {
        return switch (id.path()) {
            case "acrobatics" -> new Scenario("queda de 4 blocos sem botas",game.xpForAction(id,"fall").doubleValue(),2,4,6);
            case "alchemy" -> new Scenario("frasco etapa 1",game.xpForAction(id,"potion_brewing.stage_1").doubleValue(),6,15,30);
            case "excavation" -> new Scenario("terra natural",game.xpForBlock(id,"minecraft:dirt").doubleValue(),360,720,1200);
            case "mining" -> new Scenario("minerio de ferro natural",game.xpForBlock(id,"minecraft:iron_ore").doubleValue(),30,60,90);
            case "woodcutting" -> new Scenario("tronco de carvalho natural",game.xpForBlock(id,"minecraft:oak_log").doubleValue(),300,600,900);
            case "herbalism" -> new Scenario("trigo maduro",game.xpForBlock(id,"minecraft:wheat").doubleValue(),240,600,900);
            case "fishing" -> new Scenario("bacalhau manual alternando locais",game.xpForAction(id,"minecraft:cod").doubleValue(),90,150,210);
            case "repair" -> new Scenario("ferro 85 de 250 durabilidade fator 1",game.xpForAction(id,"base").multiply(game.xpForAction(id,"iron")).doubleValue()*85/250,2,5,10);
            case "taming" -> new Scenario("lobo novo em laboratorio",game.xpForAction(id,"animal_taming.wolf").doubleValue(),1,2,3);
            case "salvage" -> new Scenario("media de repair e fishing sem XP proprio",0,0,0,0);
            case "smelting" -> new Scenario("ferro bruto XP dividido entre mining e repair",game.xpForAction(id,"raw_iron").doubleValue(),20,40,80);
            case "spears" -> new Scenario("sem lanca nativa confirmada",0,0,0,0);
            default -> new Scenario("zumbi natural 20 dano efetivo sem bonus",new CombatSkillEngine().xpForDamage(game.combatXp("minecraft:zombie",false),20).doubleValue(),20,45,90);
        };
    }

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        var dir = Path.of(args[0]);
        Files.createDirectories(dir);
        var config = args.length == 2 ? SkillConfig.loadOrCreate(Path.of(args[1],"skills.properties")) : SkillConfig.defaults();
        var xp = args.length == 2 ? SkillXpTables.loadOrCreate(Path.of(args[1],"skills")) : SkillXpTables.defaults();
        var formula = args.length == 2 ? SkillFormulaConfig.loadOrCreate(Path.of(args[1],"skills/formulas.properties")) : SkillFormulaConfig.defaults();
        var registry = DefaultSkills.registry(config);
        var game = new GameplayService(registry,xp,config,formula);
        matrix.add("id,nome_pt,nome_en,tipo,ranks,recarga_s,duracao_config_s,disponivel,skill_ligada,pve,pvp,teto,multiplicador,permissao,configuracao,efeito,segundos_ao_liberar,segundos_no_marco");
        pace.add("skill,perfil,nivel_inicial,acao,base_xp,acoes_h_simuladas,xp_h,nivel_30min,nivel_60min,min_proximo_nivel,min_ate_"+GOAL+"_desde_"+LEVEL[0]);
        actions.add("skill,tabela,acao,xp_ou_fator");
        formulas.add("parametro,valor");
        formula.values().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> formulas.add(e.getKey()+","+e.getValue()));
        int ranks = 0;
        for (var id : registry.snapshot().keySet().stream().sorted(Comparator.comparing(SkillId::path)).toList()) {
            var def = registry.get(id).orElseThrow();
            var rule = config.rule(id);
            for (var a : DefaultAbilityCatalog.all().get(id)) {
                String k = "bigbangskills.ability."+a.id();
                String pt = SkillMessages.text(k,PT), en = SkillMessages.text(k,Locale.US);
                if (pt.equals(k) || en.equals(k)) throw new AssertionError(k);
                ranks += a.rankUnlockLevels().size();
                matrix.add(String.join(",",a.id(),pt,en,a.type().name(),a.rankUnlockLevels().toString().replace(", ","|"),
                        ""+config.abilityCooldown(a).toSeconds(),""+rule.abilityDurationSeconds(),""+config.available(a,formula),
                        ""+rule.enabled(),""+rule.pve(),""+rule.pvp(),""+rule.levelCap(),rule.xpMultiplier().toPlainString(),
                        "jogador / admin nivel 2","skill."+id.path(),
                        "\"" + SkillCard.effect(a).replace("\"", "\"\"") + "\"",
                        a.type()==AbilityType.ACTIVE ? ""+config.abilityDuration(a,a.unlockLevel(),formula).toSeconds() : "",
                        a.type()==AbilityType.ACTIVE ? ""+config.abilityDuration(a,RETRO ? 1000 : 100,formula).toSeconds() : ""));
            }
            tables(xp,id);
            var scenario = scenario(id,game);
            double direct = switch (id.path()) {
                case "swords", "axes", "unarmed", "maces", "spears", "tridents" -> config.directPveXpMultiplier().doubleValue();
                default -> 1;
            };
            for (int i=0;i<3;i++) {
                int count = new int[]{scenario.beginner,scenario.intermediate,scenario.veteran}[i];
                double unit = rule.enabled() && rule.pve() ? scenario.xp*direct*rule.xpMultiplier().doubleValue()*config.globalXpMultiplier().doubleValue() : 0;
                double hourly = unit*count;
                String prefix = String.join(",",id.path(),PROFILES[i],""+LEVEL[i],scenario.action,""+scenario.xp,""+count);
                if (hourly<=0 || SkillRelationships.isChild(id)) {
                    pace.add(prefix+",NA,NA,NA,NA,NA");
                    continue;
                }
                var start = def.curve().totalXpForLevel(LEVEL[i]);
                var next = def.curve().totalXpForLevel(LEVEL[i]+1).subtract(start);
                int half = def.curve().levelAt(start.add(BigDecimal.valueOf(unit*(count/2))),def.maxLevel());
                int end = def.curve().levelAt(start.add(BigDecimal.valueOf(hourly)),def.maxLevel());
                var nextMin = LEVEL[i]>=def.maxLevel() ? "NA" : "%.2f".formatted(60*Math.ceil(next.doubleValue()/unit)/count);
                var fiveMin = def.maxLevel()<GOAL ? "NA" : "%.2f".formatted(60*Math.ceil(def.curve().totalXpForLevel(GOAL).doubleValue()/unit)/count);
                pace.add(prefix+",%.2f,%d,%d,%s,%s".formatted(hourly,half,end,nextMin,fiveMin));
            }
        }
        tables(xp,SkillId.parse("bigbangskills:combat"));
        if (matrix.size()!=82 || ranks!=353 || pace.size()!=58) throw new AssertionError("catalog drift: "+ranks);
        Files.write(dir.resolve("matrix-81.csv"),matrix);
        Files.write(dir.resolve("progress-57.csv"),pace);
        var rates = new ArrayList<String>();
        rates.add("escala,nivel_alvo,xp_alvo,arma,vida_elegivel,zumbis_naturais_h,fator,xp_zumbi,xp_h,minutos,atingiu_em_60");
        var swords = SkillId.parseUserInput("swords");
        var goal = DefaultSkills.registry(config).get(swords).orElseThrow().curve().totalXpForLevel(GOAL);
        var rule = config.rule(swords);
        for (int count : new int[]{20,45,90}) for (int factor : new int[]{1,3,10}) {
            double unit = !rule.enabled() || !rule.pve() ? 0 : scenario(swords, game).xp * factor
                    * rule.xpMultiplier().doubleValue() * config.globalXpMultiplier().doubleValue();
            var minutes = unit == 0 ? "NA" : "%.2f".formatted(Math.ceil(goal.doubleValue()/unit)*60/count);
            rates.add("%s,%d,%s,ferro,20,%d,%d,%.4f,%.4f,%s,%s".formatted(RETRO?"retro":"standard",
                    GOAL,goal,count,factor,unit,unit*count,minutes,unit*count >= goal.doubleValue()));
        }
        Files.write(dir.resolve("swords-control.csv"),rates);
        Files.write(dir.resolve("actions.csv"),actions);
        Files.write(dir.resolve("formulas.csv"),formulas);
        Files.writeString(dir.resolve("keys.properties"),DEFAULTS);
        keys.add("modo,perfil,minutos,fracao_minutos_validos,media,p50,p90,sem_chave_pct,ferro_media");
        var rng = new Random(61721);
        for (String mode : List.of("FIXED","FIXED7","SIMULATE")) for (int i=0;i<3;i++) for (int minutes : new int[]{30,60}) {
            var policy = KeyPolicy.parse(mode.equals("FIXED7")
                    ? DEFAULTS.replace("mode=OFF","mode=FIXED").replace("fixed.marks=8","fixed.marks=7")
                    : DEFAULTS.replace("mode=OFF","mode="+mode));
            double valid = new double[]{.55,.65,.8}[i];
            int[] scores = new int[10000];
            int iron=0;
            for (int n=0;n<scores.length;n++) {
                var state = new State();
                for (int t=0;t<minutes;t++) if (rng.nextDouble()<valid) {
                    var key = policy.advance(state,Source.ORE,t,LEVEL[i],()->rng.nextInt(100));
                    if (IRON.equals(key)) iron++;
                }
                scores[n]=state.today;
            }
            Arrays.sort(scores);
            keys.add("%s,%s,%d,%.2f,%.3f,%d,%d,%.2f,%.3f".formatted(mode,PROFILES[i],minutes,valid,
                    Arrays.stream(scores).average().orElseThrow(), scores[4999],scores[8999],
                    Arrays.stream(scores).filter(x -> x==0).count()/100.0,iron/10000.0));
        }
        Files.write(dir.resolve("keys-pace.csv"),keys);
    }
    static void tables(SkillXpTables tables,SkillId id) {
        new TreeMap<>(tables.actionTable(id)).forEach((k,v) -> actions.add(id.path()+",actions-xp,"+k+","+v));
        new TreeMap<>(tables.table(id)).forEach((k,v) -> actions.add(id.path()+",block-xp,"+k+","+v));
    }
}
