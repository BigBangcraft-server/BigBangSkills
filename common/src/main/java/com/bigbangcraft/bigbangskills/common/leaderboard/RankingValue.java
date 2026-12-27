package com.bigbangcraft.bigbangskills.common.leaderboard;

import com.bigbangcraft.bigbangskills.api.SkillId;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** One skill balance. The player/skill pair is also the cursor within a scope. */
public record RankingValue(UUID player, SkillId skill, BigDecimal xp, Instant updatedAt) {}
