package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.api.ProgressionScope;
import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.progression.PlayerProgress;
import com.bigbangcraft.bigbangskills.common.progression.SkillProgress;
import com.bigbangcraft.bigbangskills.common.skill.CombatAction;
import com.bigbangcraft.bigbangskills.common.skill.CombatSkillEngine;
import com.bigbangcraft.bigbangskills.common.skill.DirectAttack;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DirectAttackTest {
    private final Object attacker = new Object(), target = new Object(), source = new Object();

    private DirectAttack claim() {
        return DirectAttack.claim(attacker, target, source);
    }

    private double serrated(float strength) {
        var skill = SkillId.parse("bigbangskills:swords");
        var profile = new PlayerProgress(UUID.randomUUID());
        profile.put(new SkillProgress(skill, BigDecimal.ZERO, 50, 0));
        try (var attack = new DirectAttack(attacker, target, source, strength)) {
            var action = new CombatAction(profile.playerId(), skill, "minecraft:diamond_sword", BigDecimal.ONE,
                    7, claim().strength(), false, false, true, ProgressionScope.server("default"));
            return new CombatSkillEngine(() -> .999).resolve(profile, action).effect().aoeDamage();
        }
    }

    @Test void usesCommittedStrengthAtFixedDamage() {
        assertEquals(.07, serrated(.5f / (20 / 1.6f)), .00001); // after vanilla reset
        assertEquals(1.75, serrated(1));
        assertEquals(.4375, serrated(.25f));
        assertEquals(0, serrated(0));
    }

    @Test void cannotLoanOrReplayThePrimarySample() {
        try (var attack = new DirectAttack(attacker, target, source, .25f)) {
            assertNull(DirectAttack.claim(new Object(), target, source));
            assertNull(DirectAttack.claim(attacker, new Object(), source));
            assertNull(DirectAttack.claim(attacker, target, new Object()));
            assertSame(attack, claim());
            assertNull(claim());
        }
        assertNull(claim()); // vanilla sweep after primary returns
    }

    @Test void cancellationAndExceptionsLeaveNoUsableSampleOrReceipt() {
        try (var cancelled = new DirectAttack(attacker, target, source, 1)) {
            assertTrue(cancelled.current()); // hurt rejected before incoming damage
        }
        assertNull(claim());
        var denied = new DirectAttack(attacker, target, source, 1);
        try (denied) {
            assertSame(denied, claim()); // rejected after incoming damage
        }
        assertFalse(denied.current());
        assertThrows(IllegalStateException.class, () -> {
            try (var failed = new DirectAttack(attacker, target, source, 1)) {
                throw new IllegalStateException();
            }
        });
        assertNull(claim());
        try (var next = new DirectAttack(attacker, target, source, .25f)) {
            assertFalse(denied.current());
            assertEquals(.25f, claim().strength());
        }
    }

    @Test void nestedAttackRestoresOuterEvenForIdenticalArguments() {
        try (var outer = new DirectAttack(attacker, target, source, 1)) {
            try (var inner = new DirectAttack(attacker, target, source, .25f)) {
                assertFalse(outer.current());
                assertSame(inner, claim());
                assertNull(claim());
            }
            assertSame(outer, claim());
            assertNull(claim());
        }
    }
}
