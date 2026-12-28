package com.bigbangcraft.bigbangskills.common.progression;

import com.bigbangcraft.bigbangskills.common.skill.*;

public final class PowerLevelCalculator {
    public static boolean counts(SkillDefinition skill) {
        return skill.enabled() && !SkillRelationships.isChild(skill.id());
    }

    public static long power(PlayerProgress profile, SkillRegistry registry) {
        return registry.snapshot().values().stream().filter(PowerLevelCalculator::counts).mapToLong(def -> {
            var state = profile.get(def.id());
            return state == null ? def.curve().initialLevel() : state.level();
        }).sum();
    }

    public int calculate(PlayerProgress progress) { return (int) Math.min(Integer.MAX_VALUE, progress.skills().values().stream().filter(state -> !SkillRelationships.isChild(state.skillId())).mapToLong(SkillProgress::level).sum()); }
}
