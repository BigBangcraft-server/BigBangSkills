package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.ability.*;
import com.bigbangcraft.bigbangskills.common.config.SkillConfig;
import com.bigbangcraft.bigbangskills.common.config.SkillXpTables;
import com.bigbangcraft.bigbangskills.common.notification.NotificationService;
import com.bigbangcraft.bigbangskills.common.skill.*;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class FeedbackAuditTest {
    private static final Instant START = Instant.parse("2026-12-27T12:00:00Z");
    private static final String BASE = "com.bigbangcraft.bigbangskills.common.messages";

    @Test void completeBundlesAndCompatibleArguments() {
        var pt = ResourceBundle.getBundle(BASE, SkillMessages.PT_BR);
        var en = ResourceBundle.getBundle(BASE, Locale.ENGLISH);
        assertEquals(en.keySet(), pt.keySet());
        var argument = Pattern.compile("\\{[0-9]+[},]");
        for (String key : en.keySet()) {
            assertFalse(pt.getString(key).isBlank(), key);
            assertEquals(argument.matcher(en.getString(key)).results().map(m -> m.group()).sorted().toList(),
                    argument.matcher(pt.getString(key)).results().map(m -> m.group()).sorted().toList(), key);
            assertDoesNotThrow(() -> new MessageFormat(pt.getString(key), SkillMessages.PT_BR), key);
        }
        var registry = DefaultSkills.registry().snapshot();
        assertEquals(19, registry.size());
        for (var skill : registry.keySet()) assertTrue(pt.containsKey("bigbangskills.skill." + skill.path()));
        var all = DefaultAbilityCatalog.all().values().stream().flatMap(List::stream).toList();
        assertEquals(81, all.size());
        for (var ability : all) {
            assertTrue(pt.containsKey("bigbangskills.ability." + ability.id()), ability.id());
            assertEquals(0, ability.rankForLevel(ability.unlockLevel() - 1));
            for (int rank : ability.rankUnlockLevels())
                assertTrue(ability.rankForLevel(rank) > ability.rankForLevel(rank - 1), ability.id());
        }
        assertEquals("12,5", SkillMessages.number(new BigDecimal("12.500"), SkillMessages.PT_BR));
        assertEquals("12.5", SkillMessages.number(new BigDecimal("12.500"), Locale.US));
    }

    @Test void eightActivesRespectUnlockCooldownAndExpiryAcrossSessions(@TempDir Path dir) {
        var file = dir.resolve("cooldowns");
        var id = UUID.randomUUID();
        var active = DefaultAbilityCatalog.all().values().stream().flatMap(List::stream)
                .filter(a -> a.type() == AbilityType.ACTIVE).toList();
        assertEquals(8, active.size());
        for (var a : active) {
            var service = AbilityService.persistent(Clock.fixed(START, ZoneOffset.UTC), file);
            assertFalse(service.activate(id, a, a.unlockLevel() - 1, START));
            assertTrue(service.activate(id, a, a.unlockLevel(), START));
            assertTrue(service.isActive(id, "bigbangskills:" + a.id(), START));
            service.clear(id);
            assertFalse(service.isActive(id, a.id(), START));
            assertEquals(a.cooldown().getSeconds(), service.secondsLeft(id, a.id()));
            var until = START.plus(a.cooldown());
            var early = AbilityService.persistent(Clock.fixed(until.minusMillis(1), ZoneOffset.UTC), file);
            assertEquals(1, early.secondsLeft(id, "bigbangskills:" + a.id()));
            assertFalse(early.activate(id, a, 100, until.minusMillis(1)));
            var ready = AbilityService.persistent(Clock.fixed(until, ZoneOffset.UTC), file);
            assertEquals(0, ready.secondsLeft(id, a.id()));
            assertTrue(ready.activate(id, a, 100, until));
        }
    }

    @Test void holdingUseNeverFloodsAndContinuousXpStillFlushes() {
        var notifications = new NotificationService(Duration.ofMillis(500));
        var id = UUID.randomUUID();
        var skill = SkillId.parseUserInput("mining");
        assertTrue(notifications.newAbilityAttempt(id, START));
        for (int i = 1; i <= 1200; i++) assertFalse(notifications.newAbilityAttempt(id, START.plusMillis(50L * i)));
        assertTrue(notifications.newAbilityAttempt(UUID.randomUUID(), START));
        assertTrue(notifications.newAbilityAttempt(id, START.plusSeconds(65)));
        assertTrue(notifications.notifyQueued(id, START));
        assertFalse(notifications.notifyQueued(id, START.plusSeconds(9)));
        for (int i = 0; i < 5; i++) assertTrue(notifications.recordXp(id, skill, BigDecimal.TEN, 1, 1, START.plusMillis(i * 100)).isEmpty());
        var second = SkillId.parseUserInput("repair");
        assertTrue(notifications.recordXp(id, second, BigDecimal.ONE, 1, 2, START.plusMillis(450)).isEmpty());
        assertEquals(BigDecimal.valueOf(50), notifications.flush(START.plusMillis(500)).getFirst().amount());
        assertEquals(2, notifications.flush(START.plusSeconds(1)).getFirst().toLevel());
        notifications.clear(id);
        assertTrue(notifications.notifyQueued(id, START));
        assertTrue(notifications.newAbilityAttempt(id, START));
    }

    @Test void separatesCommandActivationFromToolPreparation(@TempDir Path dir) throws Exception {
        var player = new com.bigbangcraft.bigbangskills.common.progression.PlayerProgress(UUID.randomUUID());
        var mining = SkillId.parseUserInput("mining");
        player.put(new com.bigbangcraft.bigbangskills.common.progression.SkillProgress(mining, BigDecimal.ZERO, 0, 0));
        var path = dir.resolve("skills.properties");
        Files.writeString(path, "skill.mining.abilities_enabled=false\n");
        var disabled = SkillConfig.loadOrCreate(path);
        for (var locale : List.of(SkillMessages.PT_BR, Locale.ENGLISH)) {
            var lines = SkillMessageFormatter.skill(player, DefaultSkills.registry(), "mining", locale);
            String direct = SkillMessages.text("bigbangskills.ability.mining.blast_mining", locale) + " · "
                    + SkillMessages.text("skill.blast", locale);
            String prepared = SkillMessages.text("bigbangskills.ability.mining.super_breaker", locale) + " · "
                    + SkillMessages.text("skill.preparation", locale);
            assertTrue(lines.contains(direct) && direct.contains("TNT"));
            assertTrue(lines.contains(prepared) && prepared.contains("4 s"));
            var paused = SkillMessageFormatter.skill(player, DefaultSkills.registry(), "mining", locale, disabled);
            assertFalse(paused.contains(direct) || paused.contains(prepared));
        }
    }

    @Test void detailAndMenuFollowServerSettings(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("skills.properties"), "skill.unarmed.pvp=false\n");
        Files.writeString(dir.resolve("formulas.properties"),
                "acrobatics.dodge_chance_max=0\ncombat.unarmed.arrow_deflect_max_percent=0\n");
        var config = SkillConfig.loadOrCreate(dir.resolve("skills.properties"));
        var formulas = com.bigbangcraft.bigbangskills.common.config.SkillFormulaConfig.loadOrCreate(dir.resolve("formulas.properties"));
        var unarmed = SkillId.parseUserInput("unarmed");
        var unavailable = DefaultAbilityCatalog.all().get(unarmed).stream().filter(a -> !config.available(a, formulas))
                .map(AbilityDefinition::id).collect(java.util.stream.Collectors.toSet());
        assertEquals(Set.of("unarmed.disarm", "unarmed.arrow_deflect", "unarmed.unarmed_limit_break"), unavailable);
        var player = new com.bigbangcraft.bigbangskills.common.progression.PlayerProgress(UUID.randomUUID());
        player.put(new com.bigbangcraft.bigbangskills.common.progression.SkillProgress(unarmed, BigDecimal.ZERO, 1, 0));
        var details = SkillMessageFormatter.skill(player, DefaultSkills.registry(), "unarmed", SkillMessages.PT_BR, config, formulas);
        var disabled = details.stream().filter(line -> line.startsWith("Desativadas")).findFirst().orElseThrow();
        for (var id : unavailable) assertTrue(disabled.contains(SkillMessages.text("bigbangskills.ability." + id, SkillMessages.PT_BR)));
    }

    @Test void customIdsAndDeliberateZeroMultipliersAreRespected(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("actions-xp.properties"), "combat|multiplier.zombie=0\ncombat|multiplier.mod:wolf=4\n");
        var tables = SkillXpTables.loadOrCreate(dir);
        var service = new GameplayService(DefaultSkills.registry(), tables);
        assertEquals(0, service.combatXp("minecraft:zombie", false).signum());
        assertEquals(4, service.combatXp("mod:wolf", false).intValueExact());
        assertEquals(1, service.combatXp("mod:zombie", false).intValueExact());
        var fishing = SkillId.parseUserInput("fishing");
        assertEquals(100, tables.xpForAction(fishing, "minecraft:cod").intValueExact());
        assertEquals(0, tables.xpForAction(fishing, "mod:cod").signum());
        var pve = new SkillConfig.Rule(true, 0, BigDecimal.ONE, false, true, false, 0, 0);
        assertFalse(pve.allowsCombat(true));
        assertTrue(pve.allowsCombat(false));
    }
}
