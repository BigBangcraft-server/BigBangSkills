import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.config.*;
import com.bigbangcraft.bigbangskills.common.progression.*;
import com.bigbangcraft.bigbangskills.common.skill.*;
import java.nio.file.*;
import java.math.BigDecimal;
import java.util.*;

public final class ClassicBroadProfileProbe {
    public static void main(String[] args) throws Exception {
        Path profile=Path.of(args[0]), dir=Path.of(args[1]);
        Files.copy(profile.resolve("skills.properties"),dir.resolve("skills.properties"));
        Files.copy(profile.resolve("skills/formulas.properties"),dir.resolve("formulas.properties"));
        var cfg=SkillConfig.loadOrCreate(dir.resolve("skills.properties"));
        var formulas=SkillFormulaConfig.loadOrCreate(dir.resolve("formulas.properties"));
        if (cfg.rules().size()!=19 || cfg.pvpRewards() || cfg.fishingDropsEnabled()) throw new AssertionError("profile");
        for (var e:cfg.rules().entrySet()) if (!e.getValue().enabled() || !e.getValue().abilitiesEnabled() || e.getValue().pvp()) throw new AssertionError(e.getKey());
        var registry=DefaultSkills.registry(cfg); var mining=SkillId.parse("bigbangskills:mining");
        var player=UUID.randomUUID(); var progress=new PlayerProgress(player);
        progress.put(new SkillProgress(mining,registry.get(mining).orElseThrow().curve().totalXpForLevel(1000),1000,0));
        var service=new GameplayService(registry,SkillXpTables.defaults(),cfg,formulas,()->0.0);
        var natural=new BlockBreakAction(player,"minecraft:diamond_ore","minecraft:overworld",true,false,true,false,false,true);
        var placed=new BlockBreakAction(player,"minecraft:diamond_ore","minecraft:overworld",true,false,true,false,true,true);
        var outcome=service.blockBreak(progress,natural,ProgressionScope.server("lab"));
        if (!outcome.accepted() || outcome.amount().signum()<=0 || outcome.blockEffect().extraDrops()<=0) throw new AssertionError("natural benefit " + outcome);
        if (service.blockBreak(progress,placed,ProgressionScope.server("lab")).accepted()) throw new AssertionError("placed block");
        var acrobatics=SkillId.parse("bigbangskills:acrobatics");
        var unarmed=SkillId.parse("bigbangskills:unarmed");
        progress.put(new SkillProgress(acrobatics,BigDecimal.ZERO,1000,0));
        progress.put(new SkillProgress(unarmed,BigDecimal.ZERO,1000,0));
        if (new AcrobaticsEngine(formulas,()->0.0).resolveDodge(progress).dodgeTriggered()) throw new AssertionError("dodge enabled");
        if (new CombatSkillEngine(formulas,cfg,()->0.0).arrowDeflect(progress)) throw new AssertionError("deflect enabled");
        var swords=SkillId.parse("bigbangskills:swords");
        progress.put(new SkillProgress(swords,BigDecimal.ZERO,100,0));
        var combat=new CombatSkillEngine(formulas,cfg,()->0.0);
        var pvp=combat.resolve(progress,new CombatAction(player,swords,"minecraft:diamond_sword",BigDecimal.ONE,10,1,true,false,true,ProgressionScope.server("lab")));
        var pve=combat.resolve(progress,new CombatAction(player,swords,"minecraft:diamond_sword",BigDecimal.ONE,10,1,false,false,true,ProgressionScope.server("lab")));
        if (pvp.award().amount().signum()!=0 || !pvp.effect().equals(CombatEffect.none())) throw new AssertionError("pvp effects");
        if (pve.award().amount().signum()<=0 || pve.effect().aoeDamage()<=0) throw new AssertionError("pve benefit");
        System.out.println("PASS 19 enabled; direct PvP, dodge and deflection off; PvE/mining benefits; placed block rejected");
    }
}
