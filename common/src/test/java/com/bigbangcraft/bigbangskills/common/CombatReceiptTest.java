package com.bigbangcraft.bigbangskills.common;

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
