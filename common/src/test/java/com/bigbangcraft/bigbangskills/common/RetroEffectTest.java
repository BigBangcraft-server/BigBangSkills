package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.common.config.SkillConfig;
import com.bigbangcraft.bigbangskills.common.config.SkillXpTables;
import com.bigbangcraft.bigbangskills.api.ProgressionScope;
import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.ability.DefaultAbilityCatalog;
import com.bigbangcraft.bigbangskills.common.config.SkillFormulaConfig;
import com.bigbangcraft.bigbangskills.common.progression.PlayerProgress;
import com.bigbangcraft.bigbangskills.common.progression.SkillProgress;
import com.bigbangcraft.bigbangskills.common.skill.*;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.function.IntToDoubleFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/** Check resolved effects independently of the rank table and of the translated descriptions. */
class RetroEffectTest {
    private final UUID player = UUID.randomUUID();
    private final CombatSkillEngine hit = new CombatSkillEngine(() -> 0);
    private final CombatSkillEngine miss = new CombatSkillEngine(() -> .999999);
    private final ProgressionScope scope = ProgressionScope.server("test");

    private PlayerProgress profile(String name, int level) {
        var p = new PlayerProgress(player);
        var skill = SkillId.parseUserInput(name);
        var xp = DefaultSkills.registry().get(skill).orElseThrow().curve().totalXpForLevel(level);
        p.put(new SkillProgress(skill, xp, level, 0));
        return p;
    }

    private CombatEffect effect(CombatSkillEngine engine, String name, int level, boolean pvp, boolean active) {
        var action = new CombatAction(player, SkillId.parseUserInput(name), "test:weapon", BigDecimal.ONE,
                10, 1, pvp, true, 16, active, scope);
        var result = engine.resolve(profile(name, level), action);
        assertEquals(0, BigDecimal.TEN.compareTo(result.award().amount()));
        return result.effect();
    }

    private CombatEffect primary(String name, int level) {
        return effect(hit, name, level, false, true);
    }

    private void unlock(int threshold, double before, double after, IntToDoubleFunction effect) {
        assertEquals(before, effect.applyAsDouble(threshold - 1), .00001, "before level " + threshold);
        assertEquals(after, effect.applyAsDouble(threshold), .00001, "at level " + threshold);
        assertEquals(after, effect.applyAsDouble(threshold + 1), .00001, "after level " + threshold);
    }

    @ParameterizedTest
    @ValueSource(strings = {"archery", "axes", "crossbows", "maces", "spears", "swords", "tridents", "unarmed"})
    void limitBreakOnlyInPvpWithUnchangedBaseXp(String name) {
        IntToDoubleFunction extra = n -> effect(miss, name, n, true, false).bonusDamage()
                - effect(miss, name, n, false, false).bonusDamage();
        for (int rank = 1; rank <= 10; rank++) unlock(rank * 100, rank - 1, rank, extra);
        assertEquals(10, extra.applyAsDouble(1050), .00001);
    }

    @Test void swordsAndTridents() {
        unlock(1, 0, .5, n -> primary("swords", n).ruptureTickDamage());
        unlock(50, 0, 2.5, n -> primary("swords", n).aoeDamage());
        unlock(200, 0, 5, n -> hit.counterAttackDamage(profile("swords", n), 10));
        unlock(750, 0, 2.5, n -> primary("swords", n).bonusDamage());
        unlock(50, 0, 1.5, n -> primary("tridents", n).bonusDamage());
        assertFalse(effect(miss, "swords", 1000, true, false).rupture());
        assertEquals(0, effect(hit, "swords", 1000, true, false).aoeDamage());
    }

    @Test void axesArmorAndArea() {
        unlock(1, 0, 6, n -> primary("axes", n).armorDurabilityDamage());
        unlock(1, 1, 2, n -> primary("axes", n).damageMultiplier());
        unlock(50, 0, 1, n -> primary("axes", n).bonusDamage());
        unlock(50, 0, 5, n -> primary("axes", n).aoeDamage());
        unlock(250, 0, 1, n -> primary("axes", n).greaterImpact() ? 1 : 0);
        var failure = effect(miss, "axes", 1000, true, false);
        assertEquals(0, failure.armorDurabilityDamage());
        assertFalse(failure.greaterImpact());
        assertEquals(1, failure.damageMultiplier());
        assertEquals(0, failure.aoeDamage());
    }

    @Test void archeryAndCrossbows() {
        unlock(1, 0, 1, n -> primary("archery", n).bonusDamage());
        unlock(1, 0, 1, n -> primary("crossbows", n).bonusDamage());
        unlock(1, 0, 1, n -> hit.arrowRetrieval(profile("archery", n)) ? 1 : 0);
        unlock(1, 0, 1, n -> effect(hit, "archery", n, true, false).daze() ? 1 : 0);
        assertFalse(primary("archery", 1000).daze());
        assertFalse(effect(miss, "archery", 1000, true, false).daze());
        IntToDoubleFunction bounces = n -> hit.trickShotBounces(profile("crossbows", n));
        unlock(50, 0, 1, bounces);
        unlock(200, 1, 2, bounces);
        unlock(400, 2, 3, bounces);
    }

    @Test void maceAndSpear() {
        unlock(100, 0, 1.5, n -> primary("maces", n).bonusDamage());
        unlock(50, 0, 1, n -> primary("maces", n).cripple() ? 1 : 0);
        unlock(50, 0, .4, n -> primary("spears", n).bonusDamage());
        unlock(1, 0, 40, n -> primary("spears", n).momentum() ? primary("spears", n).statusDurationTicks() : 0);
        assertFalse(effect(miss, "spears", 1000, true, false).momentum());
        assertFalse(effect(miss, "maces", 1000, true, false).cripple());
    }

    @Test void unarmedIncludingVictimDefense() {
        unlock(1, 0, 1, n -> primary("unarmed", n).bonusDamage());
        unlock(50, 1, 1.5, n -> primary("unarmed", n).damageMultiplier());
        unlock(200, 0, 1, n -> hit.arrowDeflect(profile("unarmed", n)) ? 1 : 0);
        unlock(250, 0, 1, n -> effect(hit, "unarmed", n, true, false).disarm() ? 1 : 0);
        unlock(600, 0, 1, n -> hit.ironGrip(profile("unarmed", n)) ? 1 : 0);
        assertFalse(primary("unarmed", 1000).disarm());
        assertFalse(effect(miss, "unarmed", 1000, true, false).disarm());
        assertEquals(1, effect(hit, "unarmed", 1000, false, false).damageMultiplier());
    }

    @Test void pets() {
        var defense = new TamingEngine();
        unlock(100, 12, 0, n -> defense.incomingDamage(profile("taming", n), 12, false, false, true));
        unlock(150, 1, 2, n -> primary("taming", n).damageMultiplier());
        unlock(200, 0, 1, n -> primary("taming", n).fastFood() ? 1 : 0);
        unlock(200, 0, 1, n -> primary("taming", n).pummel() ? 1 : 0);
        unlock(250, 12, 6, n -> defense.incomingDamage(profile("taming", n), 12, false, true, false));
        unlock(500, 12, 2, n -> defense.incomingDamage(profile("taming", n), 12, true, false, false));
        unlock(750, 0, 2, n -> primary("taming", n).bonusDamage());
        var failure = effect(miss, "taming", 200, false, false);
        assertEquals(1, failure.damageMultiplier());
        assertFalse(failure.pummel());
        assertFalse(failure.fastFood());
    }

    @Test void dodgeAndLethalRoll() {
        var acrobatics = new AcrobaticsEngine(() -> 0);
        unlock(1, 1, .5, n -> acrobatics.resolveDodge(profile("acrobatics", n), 10, 20).damageMultiplier());
        var trained = profile("acrobatics", 1000);
        assertFalse(acrobatics.resolveDodge(trained, 10, 5).dodgeTriggered());
        assertFalse(acrobatics.resolve(trained, 13, false, 3).rollTriggered());
        assertTrue(acrobatics.resolve(trained, 13, false, 3.01).rollTriggered());
        assertEquals(0, acrobatics.resolve(trained, 13, true, 1).damageMultiplier());
    }

    @Test void fishingAndDiets() {
        var fishing = new FishingEngine();
        var plants = new HerbalismEngine();
        unlock(1, 0, 10, n -> fishing.masterAnglerMinWaitReduction(n, false));
        unlock(1, 0, 1, fishing::treasureTier);
        unlock(50, 0, 1, n -> fishing.canIceFish(n, true, true, false) ? 1 : 0);
        assertFalse(fishing.canIceFish(1000, true, false, false));
        unlock(150, 0, 1, fishing::shakeRank);
        unlock(200, 0, 1, n -> fishing.magicHunter(n) ? 1 : 0);
        for (int rank = 1; rank <= 5; rank++) {
            unlock(rank * 200, rank + 1, rank + 2, n -> fishing.fishermanDiet(n, 2));
            unlock(rank * 200, rank + 1, rank + 2, n -> plants.farmersDiet(n, 2));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"mining", "herbalism", "woodcutting"})
    void passiveDropsUseThePreBreakRankAndNeverStack(String name) {
        var skill = SkillId.parseUserInput(name);
        var type = BlockBreakAction.Activity.valueOf(name.toUpperCase(java.util.Locale.ROOT));
        var block = switch (type) {
            case HERBALISM -> "minecraft:dandelion";
            case MINING -> "minecraft:diamond_ore";
            case WOODCUTTING -> "minecraft:oak_log";
            default -> throw new AssertionError();
        };
        var service = new GameplayService(DefaultSkills.registry(), SkillXpTables.defaults(), SkillConfig.defaults(), () -> 0);
        IntToDoubleFunction drops = n -> {
            var action = BlockBreakAction.playerBreak(player, block, "world", type, BlockBreakAction.Origin.NATURAL,
                    false, false, false, false);
            var outcome = service.blockBreak(profile(name, n), action, scope);
            assertTrue(outcome.accepted());
            assertFalse(outcome.blockEffect().abilityDurabilityCost());
            return outcome.blockEffect().extraDrops();
        };
        unlock(1, 0, 1, drops);
        unlock(1000, 1, 2, drops);
        var action = BlockBreakAction.playerBreak(player, block, "world", type, BlockBreakAction.Origin.PLACED,
                false, false, true, false);
        var denied = service.blockBreak(profile(name, 1000), action, scope);
        assertFalse(denied.accepted());
        assertEquals(0, denied.blockEffect().extraDrops());
        assertEquals(0, denied.blockEffect().chainBreaks());
        assertEquals(0, denied.blockEffect().treasureRolls());
    }

    @Test void stationsUseRetroUnits() {
        var smelt = new SmeltingEngine();
        var brew = new AlchemyEngine();
        IntToDoubleFunction fuel = n -> smelt.fuelEfficiency(100,
                DefaultAbilityCatalog.rank("smelting", "fuel_efficiency", n));
        unlock(100, 100, 200, fuel);
        unlock(500, 200, 300, fuel);
        unlock(750, 300, 400, fuel);
        assertFalse(smelt.secondSmelt(0, true, 0, 50, 1000));
        assertTrue(smelt.secondSmelt(1, true, 0, 50, 1000));
        assertFalse(smelt.secondSmelt(1000, true, .5, 50, 1000));
        assertTrue(smelt.secondSmelt(1000, true, .499, 50, 1000));
        assertEquals(5, smelt.vanillaXp(1, DefaultAbilityCatalog.rank("smelting", "understanding_the_art", 1000)));
        assertEquals(1, brew.brewSpeed(0, 0, false, 1, 4, 1000));
        assertEquals(2.5, brew.brewSpeed(500, 0, false, 1, 4, 1000));
        assertEquals(4, brew.brewSpeed(1050, 0, false, 1, 4, 1000));
        assertEquals(1, brew.concoctionsRank(0));
        unlock(100, 1, 2, brew::concoctionsRank);
        assertEquals(8, brew.concoctionsRank(1000));
    }

    @Test void arcaneAndDurability() {
        var repair = new RepairEngine(SkillFormulaConfig.defaults(), () -> 0);
        var salvage = new SalvageEngine();
        unlock(100, 0, 4, n -> repair.arcaneForgingLevel(DefaultAbilityCatalog.rank("repair", "arcane_forging", n), 4));
        unlock(100, 0, 4, n -> salvage.arcaneSalvageLevel(DefaultAbilityCatalog.rank("salvage", "arcane_salvage", n), 4, () -> 0));
        assertEquals(0, salvage.arcaneSalvageLevel(1, 4, () -> .999));
        assertEquals(0, new RepairEngine(SkillFormulaConfig.defaults(), () -> .999999).arcaneForgingLevel(1, 4));
        unlock(400, 18, 36, n -> repair.repairedDurability(100, 10, n));
        assertEquals(30, new RepairEngine(SkillFormulaConfig.defaults(), () -> .999999)
                .repairedDurability(100, 10, 999));
    }
}
