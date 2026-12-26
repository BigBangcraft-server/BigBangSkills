package com.bigbangcraft.bigbangskills.common;

import com.bigbangcraft.bigbangskills.api.*;
import com.bigbangcraft.bigbangskills.common.progression.PlayerProgress;
import com.bigbangcraft.bigbangskills.common.skill.*;
import com.bigbangcraft.bigbangskills.common.xp.HeadBonus;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HeadBonusTest {
    private final PlayerProgress a = new PlayerProgress(UUID.randomUUID());
    private final PlayerProgress b = new PlayerProgress(UUID.randomUUID());
    private final GameplayService gameplay = new GameplayService(DefaultSkills.registry());
    private final ProgressionScope scope = ProgressionScope.server("fixture");

    private SkillAwardAction cast(PlayerProgress player, XpSource source, boolean pvp) {
        return new SkillAwardAction(player.playerId(), SkillId.parse("bigbangskills:fishing"),
                BigDecimal.valueOf(100), source, "cast", scope, true, false, pvp, !pvp);
    }

    @Test void twoProfilesAndSingleRevision() {
        var plus = gameplay.award(a, cast(a, XpSource.FISHING, false), 10);
        var standard = gameplay.award(b, cast(b, XpSource.FISHING, false));
        assertTrue(plus.accepted() && standard.accepted());
        assertTrue(plus.headExtra().signum() > 0);
        assertEquals(0, standard.amount().compareTo(plus.amount().subtract(plus.headExtra())));
        assertEquals(1, a.get(plus.skillId()).revision());
        assertEquals(0, standard.headExtra().signum());
    }

    @Test void derivedActionsCannotFeedBonusesToTheirParents() {
        for (String path : new String[]{"salvage", "smelting"}) {
            var skill = SkillId.parse("bigbangskills:" + path);
            assertTrue(SkillRelationships.isChild(skill));
            var action = new SkillAwardAction(a.playerId(), skill, BigDecimal.TEN,
                    XpSource.BLOCK_BREAK, "fixture", scope, true, false, false, true);
            assertFalse(HeadBonus.eligible(action));
            assertEquals(2, SkillRelationships.parents(skill).size());
        }
    }

    @Test void exclusionsAndCaps() {
        for (var src : new XpSource[]{XpSource.ADMIN, XpSource.CUSTOM, XpSource.INTEGRATION})
            assertFalse(HeadBonus.eligible(cast(a, src, false)));
        assertFalse(HeadBonus.eligible(cast(a, XpSource.FISHING, true)));
        var placed = new BlockBreakAction(a.playerId(), "minecraft:stone", "world", true, false, true, false, true, true);
        assertFalse(gameplay.blockBreak(a, placed, scope, 10).accepted());
        assertEquals(0, HeadBonus.extra(BigDecimal.TEN, BigDecimal.valueOf(30), 10).compareTo(BigDecimal.ONE));
        assertEquals(0, HeadBonus.extra(BigDecimal.TEN, BigDecimal.ONE, 10).compareTo(new BigDecimal("0.1")));
        assertEquals(0, HeadBonus.extra(BigDecimal.TEN, BigDecimal.ONE, 11).signum());
        assertEquals(0, HeadBonus.extra(BigDecimal.TEN, BigDecimal.ZERO, 10).signum());
    }
}
