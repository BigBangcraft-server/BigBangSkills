import com.bigbangcraft.bigbangskills.api.ProgressionScope;
import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.config.SkillConfig;
import com.bigbangcraft.bigbangskills.common.config.SkillFormulaConfig;
import com.bigbangcraft.bigbangskills.common.config.SkillXpTables;
import com.bigbangcraft.bigbangskills.common.progression.PlayerProgress;
import com.bigbangcraft.bigbangskills.common.progression.SkillProgress;
import com.bigbangcraft.bigbangskills.common.skill.BlockBreakAction;
import com.bigbangcraft.bigbangskills.common.skill.DefaultSkills;
import com.bigbangcraft.bigbangskills.common.skill.GameplayService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Focused test: read staged config copies and exercise real common gameplay code. */
public final class MiningProfileProbe {
    public static void main(String[] args) throws Exception {
        Path staging = Path.of(args[0]);
        Path temp = Path.of(args[1]);
        Files.createDirectories(temp);
        Path skills = temp.resolve("skills.properties");
        Path formulas = temp.resolve("formulas.properties");
        Files.copy(staging.resolve("skills.properties"), skills);
        Files.copy(staging.resolve("skills/formulas.properties"), formulas);
        var cfg = SkillConfig.loadOrCreate(skills);
        var f = SkillFormulaConfig.loadOrCreate(formulas);
        var mining = SkillId.parse("bigbangskills:mining");
        if (cfg.rules().size()!=19 || !cfg.rule(mining).enabled() || cfg.pvpRewards()
                || cfg.fishingDropsEnabled() || cfg.fishingExtraFish() || cfg.fishingOverrideVanillaTreasures()) throw new AssertionError("profile flags");
        for (var entry: cfg.rules().entrySet()) {
            if (entry.getValue().abilitiesEnabled() || entry.getValue().enabled()!=entry.getKey().equals(mining))
                throw new AssertionError("skill switch " + entry.getKey());
        }
        if (f.value("mining.double_drops_max_percent")!=0 || f.value("mining.mother_lode_max_percent")!=0
                || f.value("mining.blast_bonus_drops_enabled")!=0) throw new AssertionError("drop odds");
        var registry=DefaultSkills.registry();
        for (int level : new int[]{0,100,1000}) {
            for (boolean silk : new boolean[]{false,true}) {
                var id=UUID.randomUUID(); var progress=new PlayerProgress(id);
                var curve=registry.get(mining).orElseThrow().curve();
                progress.put(new SkillProgress(mining, curve.totalXpForLevel(level),level,0));
                var gameplay=new GameplayService(registry,SkillXpTables.defaults(),cfg,f,()->0.0);
                var action=new BlockBreakAction(id,"minecraft:diamond_ore","minecraft:overworld",true,false,true,false,false,true,silk,false);
                var result=gameplay.blockBreak(progress,action,ProgressionScope.server("lab"));
                if (!result.accepted() || result.amount().signum()<=0 || result.blockEffect().extraDrops()!=0
                        || result.blockEffect().chainBreaks()!=0 || result.blockEffect().abilityDurabilityCost())
                    throw new AssertionError("mining result level="+level+" silk="+silk+" "+result);
            }
        }
        var id=UUID.randomUUID(); var gameplay=new GameplayService(registry,SkillXpTables.defaults(),cfg,f,()->0.0);
        for (var bad : new BlockBreakAction[]{
                new BlockBreakAction(id,"minecraft:diamond_ore","minecraft:overworld",true,false,true,false,true,true),
                new BlockBreakAction(id,"minecraft:diamond_ore","minecraft:overworld",true,false,true,false,false,false),
                new BlockBreakAction(id,"minecraft:diamond_ore","minecraft:overworld",true,false,false,false,false,true),
                new BlockBreakAction(id,"minecraft:diamond_ore","minecraft:overworld",true,false,true,true,false,true),
                new BlockBreakAction(id,"minecraft:oak_log","minecraft:overworld",false,true,true,false,false,true)}) {
            if (gameplay.blockBreak(new PlayerProgress(id),bad,ProgressionScope.server("lab")).accepted())
                throw new AssertionError("invalid/disabled action accepted");
        }
        System.out.println("PASS mining XP and zero extra effects at 0/100/1000, silk on/off; placed/unknown/fake/cancelled/disabled rejected");
    }
}
