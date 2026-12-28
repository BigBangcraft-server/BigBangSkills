package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.common.config.AlchemyConcoctionTables;
import com.bigbangcraft.bigbangskills.common.config.TamingSummonTables;
import com.bigbangcraft.bigbangskills.common.config.CombatWeaponTables;
import com.bigbangcraft.bigbangskills.common.config.HerbalismTreasureTables;
import com.bigbangcraft.bigbangskills.common.skill.FishingTreasureEngine;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ConfigTablesTest {
    @Test void tamingSummonsAcceptNamespacedModdedRecipes() throws Exception {
        var file = Files.createTempFile("bigbangskills-taming", ".properties");
        Files.writeString(file, "mod:beast=mod:feed|3|4|1200\n");
        var recipe = TamingSummonTables.loadOrCreate(file).recipe("mod:beast");
        assertEquals("mod:feed", recipe.itemId());
        assertEquals(4, recipe.ownerLimit());
        Files.deleteIfExists(file);
    }

    @Test void alchemyAcceptsConfiguredRegistryEffect() throws Exception {
        var file = Files.createTempFile("bigbangskills-alchemy", ".properties");
        Files.writeString(file, "mod:ingredient=3|mod:effect|120|1\n");
        var recipe = AlchemyConcoctionTables.loadOrCreate(file).recipe("mod:ingredient");
        assertNotNull(recipe);
        assertEquals(3, recipe.tier());
        assertEquals("mod:effect", recipe.effectId());
        Files.deleteIfExists(file);
    }

    @Test void combatWeaponsAcceptNamespacedMappings() throws Exception {
        var file = Files.createTempFile("bigbangskills-weapons", ".properties");
        Files.writeString(file, "mod:halberd=spears\n");
        assertEquals("bigbangskills:spears", CombatWeaponTables.loadOrCreate(file).skillFor("mod:halberd").toString());
        Files.deleteIfExists(file);
    }

    @Test void spearsRespectWeaponNamesAndExplicitOverrides(@org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        var file = Files.writeString(directory.resolve("weapons.properties"), "mod:iron_spear=tridents\n");
        var weapons = CombatWeaponTables.loadOrCreate(file);
        assertEquals("tridents", weapons.skillFor("mod:iron_spear").path());
        assertEquals("spears", weapons.skillFor("mod:stone_spear").path());
        assertEquals("spears", weapons.skillFor("mod:spear").path());
        assertNull(weapons.skillFor("cobblemon:aspear_berry"));
        assertNull(weapons.skillFor("spear_mod:helmet"));
        assertNull(weapons.skillFor("mod:spearhead"));
    }

    @Test void fishingTreasureTableAcceptsNamespacedRewards() throws Exception {
        var file = Files.createTempFile("bigbangskills-fishing", ".properties");
        Files.writeString(file, "0|mod:crystal=2,321,false\n");
        var reward = FishingTreasureEngine.loadOrCreate(file).roll(1, 0, () -> 0.0).orElseThrow();
        assertEquals("mod:crystal", reward.itemId());
        assertEquals(321, reward.xp());
        Files.deleteIfExists(file);
    }

    @Test void herbalismTreasureTablePreservesConfiguredOrder() throws Exception {
        var file = Files.createTempFile("bigbangskills-herbalism", ".properties");
        Files.writeString(file, "flowers|mod:first=1,0,100,0\nflowers|mod:second=1,0,100,0\n");
        var rewards = HerbalismTreasureTables.loadOrCreate(file).all();
        assertEquals("mod:first", rewards.get(0).itemId());
        assertEquals("mod:second", rewards.get(1).itemId());
        Files.deleteIfExists(file);
    }
}
