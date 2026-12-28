package com.bigbangcraft.bigbangskills.platform;

import com.bigbangcraft.bigbangskills.common.config.CombatWeaponTables;
import com.bigbangcraft.bigbangskills.common.config.DiminishedReturnsConfig;
import com.bigbangcraft.bigbangskills.common.config.SkillConfig;
import com.bigbangcraft.bigbangskills.common.config.SkillFormulaConfig;
import com.bigbangcraft.bigbangskills.common.config.SkillXpTables;
import com.bigbangcraft.bigbangskills.common.skill.BlastMiningEngine;
import com.bigbangcraft.bigbangskills.common.skill.FishingEngine;
import com.bigbangcraft.bigbangskills.common.skill.GameplayService;
import com.bigbangcraft.bigbangskills.common.skill.SkillRegistry;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;

import java.nio.file.Path;
import java.util.concurrent.ThreadLocalRandom;

/** Publishes all gameplay settings together. Commands and gameplay run on the server thread. */
public final class GameplayReload {
    private record Settings(SkillConfig skills, SkillFormulaConfig formulas, SkillXpTables xp,
                            DiminishedReturnsConfig diminished, BlastMiningEngine blastMining,
                            FishingEngine fishing, CombatWeapons weapons) {}

    private final Path root;
    private volatile Settings current;
    private final SkillConfig skills = SkillConfig.live(() -> current.skills());
    private final SkillFormulaConfig formulas = SkillFormulaConfig.live(() -> current.formulas());

    public GameplayReload(Path root) {
        this.root = root;
        current = load(true);
    }

    public SkillConfig skills() { return skills; }
    public SkillFormulaConfig formulas() { return formulas; }
    public BlastMiningEngine blastMining() { return current.blastMining(); }
    public FishingEngine fishing() { return current.fishing(); }
    public CombatWeapons weapons() { return current.weapons(); }

    public GameplayService gameplay(SkillRegistry registry) {
        return new GameplayService(registry, () -> current.xp(), skills, formulas,
                () -> current.diminished(), () -> ThreadLocalRandom.current().nextDouble());
    }

    public int reload(CommandSourceStack source) {
        try {
            var replacement = load(false);
            var restartSetting = restartSetting(current.skills(), replacement.skills());
            if (restartSetting != null) {
                SkillChat.message(source, ChatFormatting.YELLOW, "reload.required", restartSetting);
                return 0;
            }
            current = replacement;
        } catch (IllegalArgumentException | IllegalStateException failure) {
            System.getLogger("BigBangSkills").log(System.Logger.Level.WARNING, "Gameplay reload failed", failure);
            SkillChat.message(source, ChatFormatting.RED, "reload.failed");
            return 0;
        }
        SkillChat.message(source, ChatFormatting.GREEN, "reload.success");
        SkillChat.message(source, ChatFormatting.YELLOW, "reload.restart");
        return 1;
    }

    private Settings load(boolean startup) {
        var skillsDir = root.resolve("skills");
        var rulesFile = root.resolve("skills.properties");
        var formulaFile = skillsDir.resolve("formulas.properties");
        var weaponsFile = skillsDir.resolve("combat-weapons.properties");
        var diminishedFile = root.resolve("diminished-returns.properties");

        var rules = startup ? SkillConfig.loadOrCreate(rulesFile) : SkillConfig.read(rulesFile);
        var formulas = startup ? SkillFormulaConfig.loadOrCreate(formulaFile) : SkillFormulaConfig.read(formulaFile);
        var tables = startup ? SkillXpTables.loadOrCreate(skillsDir) : SkillXpTables.read(skillsDir);
        var diminished = startup ? DiminishedReturnsConfig.loadOrCreate(diminishedFile) : DiminishedReturnsConfig.read(diminishedFile);
        var weapons = startup ? CombatWeaponTables.loadOrCreate(weaponsFile) : CombatWeaponTables.read(weaponsFile);

        int range = (int) formulas.value("fishing.exploit_move_range");
        int limit = (int) formulas.value("fishing.exploit_over_fish_limit");
        var fishing = startup ? new FishingEngine(range, limit, formulas)
                : current.fishing().withSettings(range, limit, formulas);
        return new Settings(rules, formulas, tables, diminished, new BlastMiningEngine(formulas), fishing,
                new CombatWeapons(weapons, formulas.value("combat.unarmed.items_as_unarmed") > 0));
    }

    private static String restartSetting(SkillConfig previous, SkillConfig next) {
        if (!previous.experienceCurve().equals(next.experienceCurve())
                || previous.linearBase() != next.linearBase()
                || previous.linearMultiplier() != next.linearMultiplier()
                || previous.exponentialBase() != next.exponentialBase()
                || previous.exponentialMultiplier().compareTo(next.exponentialMultiplier()) != 0
                || previous.exponentialExponent().compareTo(next.exponentialExponent()) != 0) {
            return "experience.curve / experience.linear_* / experience.exponential_*";
        }

        for (var entry : previous.rules().entrySet()) {
            var id = entry.getKey();
            var before = entry.getValue();
            var after = next.rule(id);
            if (before.levelCap() != after.levelCap()) return "skill." + id.path() + ".level_cap";
            if (before.enabled() != after.enabled()) return "skill." + id.path() + ".enabled";
        }
        return null;
    }
}
