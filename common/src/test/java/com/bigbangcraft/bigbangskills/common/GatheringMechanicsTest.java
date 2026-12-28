package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.api.ProgressionScope;
import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.progression.PlayerProgress;
import com.bigbangcraft.bigbangskills.common.progression.SkillProgress;
import com.bigbangcraft.bigbangskills.common.skill.BlockBreakAction;
import com.bigbangcraft.bigbangskills.common.skill.BlockBreakEffect;
import com.bigbangcraft.bigbangskills.common.skill.GameplayService;
import com.bigbangcraft.bigbangskills.common.skill.DefaultSkills;
import com.bigbangcraft.bigbangskills.common.skill.SkillAwardAction;
import com.bigbangcraft.bigbangskills.api.XpSource;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GatheringMechanicsTest {
    private static final SkillId MINING = SkillId.parse("bigbangskills:mining");
    private static final SkillId WOODCUTTING = SkillId.parse("bigbangskills:woodcutting");
    private static final SkillId EXCAVATION = SkillId.parse("bigbangskills:excavation");

    @Test void extraBreakCanApplyEffectsWithoutChangingXp() {
        var id = UUID.randomUUID();
        var player = new PlayerProgress(id);
        player.put(new SkillProgress(MINING, BigDecimal.valueOf(75500), 50, 7));
        var service = new GameplayService(DefaultSkills.registry(), com.bigbangcraft.bigbangskills.common.config.SkillXpTables.defaults(),
                com.bigbangcraft.bigbangskills.common.config.SkillConfig.defaults(), () -> 0.0);
        var action = new BlockBreakAction(id, "minecraft:diamond_ore", "world", true, false, true, false, false, true, false, true);
        var result = service.blockEffectsWithoutXp(player, action);
        assertTrue(result.accepted());
        assertTrue(result.blockEffect().abilityDurabilityCost());
        assertEquals(0, result.amount().signum());
        assertEquals(BigDecimal.valueOf(75500), player.get(MINING).totalXp());
        assertEquals(7, player.get(MINING).revision());
        assertFalse(service.blockEffectsWithoutXp(player, new BlockBreakAction(id, "minecraft:diamond_ore", "world", true, false, true, false, true, true, false, true)).accepted());
    }

    @Test void activeMiningStillRollsAndHonorsSilkAndTriplePolicies(@org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        var id = SkillId.parseUserInput("mining");
        for (int expected : new int[]{0,1,2}) for (boolean silk : new boolean[]{false,true}) {
            var file = Files.writeString(directory.resolve("drops"), "mining.double_drops_silk_touch=0\n"
                    + "mining.super_breaker_allow_triple_drops=" + (expected == 1 ? 0 : 1) + "\n");
            var formulas = com.bigbangcraft.bigbangskills.common.config.SkillFormulaConfig.loadOrCreate(file);
            var service = new GameplayService(DefaultSkills.registry(), com.bigbangcraft.bigbangskills.common.config.SkillXpTables.defaults(),
                    com.bigbangcraft.bigbangskills.common.config.SkillConfig.defaults(), formulas, () -> expected == 0 ? .99 : 0);
            var player = new PlayerProgress(UUID.randomUUID());
            player.put(new SkillProgress(id, BigDecimal.valueOf(75500), 50, 0));
            var result = service.blockBreak(player, new BlockBreakAction(player.playerId(), "minecraft:diamond_ore", "world",
                    true, false, true, false, false, true, silk, true), ProgressionScope.server("test"));
            assertEquals(silk ? 0 : expected, result.blockEffect().extraDrops());
            assertTrue(result.blockEffect().abilityDurabilityCost());
        }
    }

    @Test void miningUsesReferenceXpAndDoubleDropChance() {
        var player = UUID.randomUUID();
        var service = new GameplayService(DefaultSkills.registry(), com.bigbangcraft.bigbangskills.common.config.SkillXpTables.defaults(), com.bigbangcraft.bigbangskills.common.config.SkillConfig.defaults(), () -> 0.005);
        var result = service.blockBreak(new PlayerProgress(player), new BlockBreakAction(player, "minecraft:diamond_ore", "world", true, false, true, false, false, true, true, false), ProgressionScope.server("test"));
        assertTrue(result.accepted());
        assertEquals(2400, result.amount().intValue());
        assertEquals(0, result.blockEffect().extraDrops(), "Level zero has no passive");
        var trained = new PlayerProgress(player);
        var mining = SkillId.parse("bigbangskills:mining");
        trained.put(new SkillProgress(mining, new BigDecimal("11100"), 10, 0));
        var next = service.blockBreak(trained, new BlockBreakAction(player, "minecraft:diamond_ore", "world",
                true, false, true, false, false, true, true, false), ProgressionScope.server("test"));
        assertEquals(1, next.blockEffect().extraDrops());
    }

    @Test void miningBonusDropsFollowMcMmoBlockAllowlist() {
        var tables = com.bigbangcraft.bigbangskills.common.config.SkillXpTables.defaults();
        assertTrue(tables.miningBonusDropsEnabled("minecraft:diamond_ore"));
        assertFalse(tables.miningBonusDropsEnabled("minecraft:reinforced_deepslate"));
        var service = new GameplayService(DefaultSkills.registry(), tables, com.bigbangcraft.bigbangskills.common.config.SkillConfig.defaults(), () -> 0.0);
        var player = UUID.randomUUID();
        var result = service.blockBreak(new PlayerProgress(player), new BlockBreakAction(player, "minecraft:reinforced_deepslate", "world", true, false, true, false, false, true, false, false), ProgressionScope.server("test"));
        assertTrue(result.accepted());
        assertEquals(0, result.blockEffect().extraDrops());
    }

    @Test void woodcuttingCleanCutsWinsAtConfiguredLevel() {
        var player = UUID.randomUUID();
        var progress = new PlayerProgress(player);
        var curve = DefaultSkills.registry().get(WOODCUTTING).orElseThrow().curve();
        progress.put(new SkillProgress(WOODCUTTING, curve.totalXpForLevel(1000), 1000, 0));
        var service = new GameplayService(DefaultSkills.registry(), com.bigbangcraft.bigbangskills.common.config.SkillXpTables.defaults(), com.bigbangcraft.bigbangskills.common.config.SkillConfig.defaults(), () -> 0.0);
        var result = service.blockBreak(progress, new BlockBreakAction(player, "minecraft:oak_log", "world", false, true, true, false, false, true, false, false), ProgressionScope.server("test"));
        assertTrue(result.accepted());
        assertEquals(2, result.blockEffect().extraDrops());
    }

    @Test void woodcuttingBonusDropsFollowMcMmoBlockAllowlist() {
        var tables = com.bigbangcraft.bigbangskills.common.config.SkillXpTables.defaults();
        assertTrue(tables.woodcuttingBonusDropsEnabled("minecraft:oak_log"));
        assertFalse(tables.woodcuttingBonusDropsEnabled("minecraft:nether_wart_block"));
        var service = new GameplayService(DefaultSkills.registry(), tables, com.bigbangcraft.bigbangskills.common.config.SkillConfig.defaults(), () -> 0.0);
        assertEquals(2, service.woodcuttingBonusDropCopies("minecraft:oak_log", 1000, () -> 0.0));
        assertEquals(0, service.woodcuttingBonusDropCopies("minecraft:nether_wart_block", 1000, () -> 0.0));
    }

    @Test void woodcuttingDropLevelLimitsAreConfigurable(@org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("formulas.properties"), "woodcutting.clean_cuts_max_level=1\n");
        var formulas = com.bigbangcraft.bigbangskills.common.config.SkillFormulaConfig.loadOrCreate(directory.resolve("formulas.properties"));
        var player = UUID.randomUUID();
        var progress = new PlayerProgress(player);
        var registry = DefaultSkills.registry();
        progress.put(new SkillProgress(WOODCUTTING, registry.get(WOODCUTTING).orElseThrow().curve().totalXpForLevel(1000), 1000, 0));
        var service = new GameplayService(registry, com.bigbangcraft.bigbangskills.common.config.SkillXpTables.defaults(), com.bigbangcraft.bigbangskills.common.config.SkillConfig.defaults(), formulas, () -> 0.0);
        var result = service.blockBreak(progress, new BlockBreakAction(player, "minecraft:oak_log", "world", false, true, true, false, false, true, false, false), ProgressionScope.server("test"));
        assertEquals(2, result.blockEffect().extraDrops());
    }

    @Test void genericAwardsUseTheSameConfiguredProgressionPath() {
        var player = UUID.randomUUID();
        var progress = new PlayerProgress(player);
        var skill = SkillId.parse("bigbangskills:fishing");
        var service = new GameplayService(DefaultSkills.registry(), com.bigbangcraft.bigbangskills.common.config.SkillXpTables.defaults(), com.bigbangcraft.bigbangskills.common.config.SkillConfig.defaults(), () -> 0.0);
        var result = service.award(progress, new SkillAwardAction(player, skill, BigDecimal.valueOf(100), XpSource.INTEGRATION,
                "fishing_cod", ProgressionScope.server("test"), true, false, false, false));
        assertTrue(result.accepted());
        assertEquals(BigDecimal.valueOf(100).stripTrailingZeros(), result.amount());
        assertEquals(100, progress.get(skill).totalXp().intValue());
    }

    @Test void actionAwardsReadExternalizableReferenceValues() {
        var player = UUID.randomUUID();
        var progress = new PlayerProgress(player);
        var service = new GameplayService(DefaultSkills.registry(), com.bigbangcraft.bigbangskills.common.config.SkillXpTables.defaults(), com.bigbangcraft.bigbangskills.common.config.SkillConfig.defaults(), () -> 0.0);
        var result = service.award(progress, SkillId.parse("bigbangskills:fishing"), "cod", XpSource.INTEGRATION, "fishing_cod", ProgressionScope.server("test"), false, false, player);
        assertTrue(result.accepted());
        assertEquals(100, result.amount().intValue());
    }

    @Test void excavationAndHerbalismUseReferenceBlockActions() {
        var player = UUID.randomUUID();
        var service = new GameplayService(DefaultSkills.registry(), com.bigbangcraft.bigbangskills.common.config.SkillXpTables.defaults(), com.bigbangcraft.bigbangskills.common.config.SkillConfig.defaults(), () -> 0.0);
        var excavation = service.blockBreak(new PlayerProgress(player), new BlockBreakAction(player, "minecraft:mud", "world", false, false, true, false, false, true, false, false, true, false), ProgressionScope.server("test"));
        assertTrue(excavation.accepted());
        assertEquals(80, excavation.amount().intValue());
        var herbalism = service.blockBreak(new PlayerProgress(player), new BlockBreakAction(player, "minecraft:dandelion", "world", false, false, true, false, false, true, false, false, false, true), ProgressionScope.server("test"));
        assertTrue(herbalism.accepted());
        assertEquals(100, herbalism.amount().intValue());
        assertEquals(0, herbalism.blockEffect().extraDrops(), "No passive on the first plant");
    }

    @Test void herbalismPreventsVehicleAfkLevelingByDefault() {
        var player = UUID.randomUUID();
        var service = new GameplayService(DefaultSkills.registry(), com.bigbangcraft.bigbangskills.common.config.SkillXpTables.defaults(), com.bigbangcraft.bigbangskills.common.config.SkillConfig.defaults(), com.bigbangcraft.bigbangskills.common.config.SkillFormulaConfig.defaults(), () -> 0.0);
        var result = service.blockBreak(new PlayerProgress(player), new BlockBreakAction(player, "minecraft:dandelion", "world", false, false, true, false, false, true, false, false, false, true, true), ProgressionScope.server("test"));
        assertFalse(result.accepted());
        assertEquals("afk_leveling_disabled", result.reason());
    }

    @Test void activeTreeAndGigaDrillEffectsHaveBoundedChains() {
        var player = UUID.randomUUID();
        var registry = DefaultSkills.registry();
        var service = new GameplayService(registry, com.bigbangcraft.bigbangskills.common.config.SkillXpTables.defaults(), com.bigbangcraft.bigbangskills.common.config.SkillConfig.defaults(), () -> 0.0);
        var wood = new PlayerProgress(player);
        var woodCurve = registry.get(WOODCUTTING).orElseThrow().curve();
        wood.put(new SkillProgress(WOODCUTTING, woodCurve.totalXpForLevel(50), 50, 0));
        var tree = service.blockBreak(wood, new BlockBreakAction(player, "minecraft:oak_log", "world", false, true, true, false, false, true, false, true), ProgressionScope.server("test"));
        assertEquals(1000, tree.blockEffect().chainBreaks());
        var dirt = new PlayerProgress(player);
        var dirtCurve = registry.get(EXCAVATION).orElseThrow().curve();
        dirt.put(new SkillProgress(EXCAVATION, dirtCurve.totalXpForLevel(50), 50, 0));
        var giga = service.blockBreak(dirt, new BlockBreakAction(player, "minecraft:dirt", "world", false, false, true, false, false, true, false, true, true, false), ProgressionScope.server("test"));
        assertEquals(0, giga.blockEffect().chainBreaks());
        assertEquals(3, giga.blockEffect().treasureRolls());
        assertEquals(BlockBreakAction.Activity.WOODCUTTING, BlockBreakAction.Activity.classify(true, true, true, true));
        assertEquals(BlockBreakAction.Origin.UNKNOWN, BlockBreakAction.Origin.from(false, false));
    }

    @Test void gigaTriplesOnlyEligibleBaseXpAndRejectsUntrustedActions() {
        var registry = DefaultSkills.registry();
        var game = new GameplayService(registry);
        var player = new PlayerProgress(UUID.randomUUID());
        var scope = ProgressionScope.server("test");
        var start = registry.get(EXCAVATION).orElseThrow().curve().totalXpForLevel(50);
        player.put(new SkillProgress(EXCAVATION, start, 50, 0));
        for (boolean active : new boolean[]{false, true}) {
            var result = game.blockBreak(player, dirt(player, active, false, false, true), scope);
            assertTrue(result.accepted());
            assertEquals(active ? 120 : 40, result.amount().intValueExact());
            assertEquals(active, result.blockEffect().abilityDurabilityCost());
        }
        var paid = player.get(EXCAVATION);
        assertEquals(160, paid.totalXp().subtract(start).intValueExact());
        for (var denied : java.util.List.of(dirt(player, true, true, false, true),
                dirt(player, true, false, true, true), dirt(player, true, false, false, false))) {
            var result = game.blockBreak(player, denied, scope);
            assertFalse(result.accepted());
            assertEquals(BlockBreakEffect.none(), result.blockEffect());
            assertEquals(paid, player.get(EXCAVATION));
        }
    }

    private BlockBreakAction dirt(PlayerProgress player, boolean active, boolean cancelled, boolean placed, boolean known) {
        return new BlockBreakAction(player.playerId(), "minecraft:dirt", "world", false, false,
                true, cancelled, placed, known, false, active, true, false);
    }

    @Test void activeAbilityDurabilityLossCanBeDisabled(@org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("formulas.properties"), "abilities.durability_loss=0\n");
        var formulas = com.bigbangcraft.bigbangskills.common.config.SkillFormulaConfig.loadOrCreate(directory.resolve("formulas.properties"));
        var registry = DefaultSkills.registry();
        var service = new GameplayService(registry, com.bigbangcraft.bigbangskills.common.config.SkillXpTables.defaults(), com.bigbangcraft.bigbangskills.common.config.SkillConfig.defaults(), formulas, () -> 0.0);
        var player = UUID.randomUUID();
        var progress = new PlayerProgress(player);
        progress.put(new SkillProgress(WOODCUTTING, registry.get(WOODCUTTING).orElseThrow().curve().totalXpForLevel(50), 50, 0));
        var result = service.blockBreak(progress, new BlockBreakAction(player, "minecraft:oak_log", "world", false, true, true, false, false, true, false, true), ProgressionScope.server("test"));
        assertFalse(result.blockEffect().abilityDurabilityCost());
    }

    @Test void leafBlowerExtendsTreeFellerToLeaves() {
        var player = UUID.randomUUID();
        var registry = DefaultSkills.registry();
        var service = new GameplayService(registry, com.bigbangcraft.bigbangskills.common.config.SkillXpTables.defaults(), com.bigbangcraft.bigbangskills.common.config.SkillConfig.defaults(), () -> 0.0);
        var progress = new PlayerProgress(player);
        progress.put(new SkillProgress(WOODCUTTING, BigDecimal.ZERO, 150, 0));
        var result = service.blockBreak(progress, new BlockBreakAction(player, "minecraft:oak_log", "world", false, true, true, false, false, true, false, true), ProgressionScope.server("test"));
        assertTrue(result.blockEffect().includeLeaves());
    }

    @Test void knockOnWoodUsesReferenceDropAndOrbBoundaries() {
        var engine = new com.bigbangcraft.bigbangskills.common.skill.WoodcuttingEngine();
        assertEquals(2, engine.bonusDropCopies(1000, true, true, true, 50, 1000, 100, 100, () -> 0.0));
        assertEquals(1, engine.bonusDropCopies(100, true, true, true, 50, 1000, 100, 100, () -> 0.99));
        assertEquals(0, engine.bonusDropCopies(100, false, true, true, 50, 1000, 100, 100, () -> 0.0));
        assertFalse(engine.normalTreePartDrops(() -> .74));
        assertFalse(engine.normalTreePartDrops(() -> .75));
        assertTrue(engine.normalTreePartDrops(() -> .76));
        assertFalse(engine.knockOnWoodXpOrb(1, true, () -> 0.0));
        assertTrue(engine.knockOnWoodXpOrb(2, true, () -> 0.09));
        assertFalse(engine.knockOnWoodXpOrb(2, false, () -> 0.0));
    }
}
