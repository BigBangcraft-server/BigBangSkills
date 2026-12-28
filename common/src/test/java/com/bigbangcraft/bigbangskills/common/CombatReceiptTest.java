package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.common.config.SkillXpTables;
import com.bigbangcraft.bigbangskills.common.config.DiminishedReturnsConfig;
import com.bigbangcraft.bigbangskills.common.progression.SkillProgress;
import com.bigbangcraft.bigbangskills.common.config.SkillFormulaConfig;
import com.bigbangcraft.bigbangskills.common.config.SkillConfig;
import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.progression.PlayerProgress;
import com.bigbangcraft.bigbangskills.common.skill.*;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CombatReceiptTest {
    private final CombatSkillEngine engine = new CombatSkillEngine(() -> .999);
    private final PlayerProgress player = new PlayerProgress(UUID.randomUUID());
    private final SkillId swords = SkillId.parse("bigbangskills:swords");

    private CombatReceipt hit(float hp, int xp) {
        var action = new CombatAction(player.playerId(), swords, "minecraft:iron_sword", BigDecimal.valueOf(xp),
                7, 1, false, false, false, ProgressionScope.server("default"));
        return new CombatReceipt(engine.resolve(player, action), action.baseXp(), hp);
    }

    @Test void zombiePaysFortyXpAcrossFractionalDamageAndLethalOverkill() {
        var game = new GameplayService(DefaultSkills.registry());
        assertEquals(0, game.combatXp("minecraft:armor_stand", false).signum());
        var base = game.combatXp("minecraft:zombie", false);
        var action = new CombatAction(player.playerId(), swords, "minecraft:iron_sword", base,
                30, 1, false, false, false, ProgressionScope.server("default"));
        var first = new CombatReceipt(engine.resolve(player, action), base, 20);
        var blocked = new CombatReceipt(engine.resolve(player, action), base, 14.75f);
        var lethal = new CombatReceipt(engine.resolve(player, action), base, 14.75f);
        var partial = game.award(player, first.settle(engine, false, 7, 14.75f).award());
        assertEquals(0, new BigDecimal("10.5").compareTo(partial.amount()));
        assertNull(blocked.settle(engine, false, 7, 14.75f));
        assertNull(blocked.settle(engine, true, 0, 0), "A denied receipt must also be consumed");
        var last = game.award(player, lethal.settle(engine, true, 30, 0).award());
        assertEquals(0, new BigDecimal("29.5").compareTo(last.amount()));
        assertNull(lethal.settle(engine, false, 30, 0));
        assertEquals(40, player.get(swords).totalXp().intValueExact());
        assertEquals(2, player.get(swords).revision());
    }

    @Test void directPveOnlyScalesOnceAndDoesNotChangeAtUnlocks(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)
            throws Exception {
        var file = dir.resolve("skills.properties");
        var defaults = SkillConfig.loadOrCreate(file);
        var text = java.nio.file.Files.readString(file);
        var target = new CombatSkillEngine.Target("minecraft:zombie", false, false, CombatSkillEngine.Origin.NATURAL);
        var vanilla = new CombatSkillEngine(SkillFormulaConfig.defaults(), defaults);
        var game = new GameplayService(DefaultSkills.registry());
        var curve = DefaultSkills.registry().get(swords).orElseThrow().curve();
        for (int factor : new int[]{1, 3, 10}) {
            java.nio.file.Files.writeString(file, text.replace("experience.direct_pve_xp_multiplier=1\n",
                    "experience.direct_pve_xp_multiplier=" + factor + "\n"));
            var scaled = new CombatSkillEngine(SkillFormulaConfig.defaults(), SkillConfig.loadOrCreate(file), () -> .999);
            var base = scaled.baseXp(game, swords, target, null);
            assertEquals(2 * factor, base.intValueExact());
            for (int level : new int[]{0, 49, 50, 51, 150, 200}) {
                var start = level == 49 ? curve.totalXpForLevel(50).subtract(BigDecimal.ONE) : curve.totalXpForLevel(level);
                player.put(new SkillProgress(swords, start, level, 0));
                var attack = new CombatAction(player.playerId(), swords, "minecraft:iron_sword", base, 30, 1,
                        false, false, false, ProgressionScope.server("default"));
                var first = new CombatReceipt(scaled.resolve(player, attack), base, 20);
                var partial = game.award(player, first.settle(scaled, false, 7, 14.75f).award());
                assertEquals(0, BigDecimal.valueOf(10.5 * factor).compareTo(partial.amount()));
                if (level == 49) assertEquals(50, partial.currentLevel());
                var last = new CombatReceipt(scaled.resolve(player, attack), base, 14.75f);
                assertTrue(game.award(player, last.settle(scaled, true, 30, 0).award()).accepted());
                assertEquals(40 * factor, player.get(swords).totalXp().subtract(start).intValueExact());
                assertNull(last.settle(scaled, true, 30, 0));
            }
            for (String name : new String[]{"archery", "crossbows", "taming", "tridents"}) {
                var skill = SkillId.parseUserInput(name);
                var shot = name.equals("taming") ? null : new CombatSkillEngine.Shot(25, .75);
                assertEquals(vanilla.baseXp(game, skill, target, shot), scaled.baseXp(game, skill, target, shot));
            }
            var pvp = new CombatSkillEngine.Target("minecraft:player", true, false, CombatSkillEngine.Origin.NATURAL);
            assertEquals(vanilla.baseXp(game, swords, pvp, null), scaled.baseXp(game, swords, pvp, null));
        }
    }

    @Test void factorPrecedesDiminishingReturnsAndHeadBonusWithoutCompounding(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)
            throws Exception {
        var file = dir.resolve("skills.properties");
        SkillConfig.loadOrCreate(file);
        java.nio.file.Files.writeString(file, java.nio.file.Files.readString(file)
                .replace("experience.direct_pve_xp_multiplier=1\n", "experience.direct_pve_xp_multiplier=3\n")
                .replace("skill.swords.xp_multiplier=1\n", "skill.swords.xp_multiplier=1.5\n"));
        var config = SkillConfig.loadOrCreate(file);
        var formulas = SkillFormulaConfig.defaults();
        var scaled = new CombatSkillEngine(formulas, config, () -> .999);
        var returns = new DiminishedReturnsConfig(true, new BigDecimal(".05"), 10,
                java.util.Map.of(swords, BigDecimal.valueOf(180)));
        var game = new GameplayService(DefaultSkills.registry(), SkillXpTables.defaults(), config, formulas, returns);
        var zombie = new CombatSkillEngine.Target("minecraft:zombie", false, false, CombatSkillEngine.Origin.NATURAL);
        var base = scaled.baseXp(game, swords, zombie, null);
        var attack = new CombatAction(player.playerId(), swords, "minecraft:iron_sword", base, 30, 1,
                false, false, false, ProgressionScope.server("default"));
        for (String[] expected : new String[][]{{"192", "12"}, {"172.8", "10.8"}, {"9.6", "0.6"}}) {
            var receipt = new CombatReceipt(scaled.resolve(player, attack), base, 20);
            var result = game.award(player, receipt.settle(scaled, true, 30, 0).award(), 10);
            assertEquals(0, new BigDecimal(expected[0]).compareTo(result.amount()), result.toString());
            assertEquals(0, new BigDecimal(expected[1]).compareTo(result.headExtra()));
            assertNull(receipt.settle(scaled, true, 30, 0));
        }
        assertEquals(0, new BigDecimal("374.4").compareTo(player.get(swords).totalXp()));
        assertEquals(3, player.get(swords).revision());
        for (var origin : java.util.List.of(CombatSkillEngine.Origin.SPAWNER, CombatSkillEngine.Origin.EGG,
                CombatSkillEngine.Origin.PORTAL, CombatSkillEngine.Origin.SUMMONED)) {
            var farm = new CombatSkillEngine.Target("minecraft:zombie", false, false, origin);
            assertEquals(0, scaled.baseXp(game, swords, farm, null).signum());
        }
        for (String boss : new String[]{"minecraft:wither", "minecraft:ender_dragon"}) {
            var target = new CombatSkillEngine.Target(boss, false, false, CombatSkillEngine.Origin.NATURAL);
            var bossXp = scaled.baseXp(game, swords, target, null);
            assertEquals(300, scaled.xpForDamage(bossXp, 200).intValueExact());
        }
        var bred = new CombatSkillEngine.Target("minecraft:cow", false, false, CombatSkillEngine.Origin.BRED);
        assertEquals(3, scaled.baseXp(game, swords, bred, null).intValueExact());
    }

    @Test void cancelledHitCannotBeSettledEvenWithAReportedDeath() {
        var cancelled = new SkillAwardAction(player.playerId(), swords, BigDecimal.valueOf(40),
                XpSource.INTEGRATION, "combat_hit", ProgressionScope.server("default"), true, true, false, true);
        var receipt = new CombatReceipt(new CombatResolution(cancelled, CombatEffect.none()), BigDecimal.TWO, 20);
        assertNull(receipt.settle(engine, true, 20, 0));
        assertFalse(new GameplayService(DefaultSkills.registry()).award(player, cancelled).accepted());
        assertNull(player.get(swords));
    }

    @Test void lethalHitPaysRemainingHealthOnceThroughNormalProgression() {
        var gameplay = new GameplayService(DefaultSkills.registry());
        var first = hit(10, 1).settle(engine, false, 7, 3);
        assertTrue(gameplay.award(player, first.award()).accepted());
        var last = hit(3, 1);
        var death = last.settle(engine, true, 0, 0);
        assertTrue(gameplay.award(player, death.award()).accepted());
        assertEquals(10, player.get(swords).totalXp().intValueExact());
        assertNull(last.settle(engine, true, 0, 0));
        assertNull(last.settle(engine, false, 7, 0));
        assertEquals(3, hit(3, 1).settle(engine, false, 7, 0).award().amount().intValueExact());
    }

    @Test void invalidOrDeniedHitsCannotEarnXp() {
        assertNull(hit(10, 1).settle(engine, false, 7, 10));
        assertEquals(2, hit(10, 1).settle(engine, false, 7, 8).award().amount().intValueExact());
        assertNull(hit(10, 1).settle(engine, false, 0, 10));
        assertNull(hit(10, 1).settle(engine, true, 0, 1));
        assertNull(hit(10, 0).settle(engine, true, 0, 0));
        assertNull(hit(0, 1).settle(engine, true, 0, 0));
        assertNull(hit(10, 1).settle(engine, false, Float.NaN, 3));
    }
}
