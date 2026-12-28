package com.bigbangcraft.bigbangskills.common.progression;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.ability.DefaultAbilityCatalog;
import com.bigbangcraft.bigbangskills.common.config.SkillConfig;
import com.bigbangcraft.bigbangskills.common.skill.SkillRelationships;
import java.math.BigDecimal;
import java.util.*;

/** Pure projection of a single reconciled profile and scope. No reward, event or storage access. */
public record RetroPreview(long standardPower, long retroPower, List<Row> rows) {
    public record Row(SkillId skill, BigDecimal xp, int standard, int retro,
                      BigDecimal progress, int configuredCap, Map<String, String> lostRanks) {}

    public static RetroPreview project(SkillConfig config, Map<SkillId, BigDecimal> balances) {
        if (!"LINEAR".equals(config.experienceCurve())) throw new IllegalArgumentException("Review non-linear XP before migration");
        var old = new McMmoStandardLinearXpCurve(config.linearBase(), config.linearMultiplier());
        var next = new McMmoRetroXpCurve(config.linearBase(), config.linearMultiplier());
        var standard = DefaultAbilityCatalog.forScale(ProgressionScale.STANDARD);
        var retro = DefaultAbilityCatalog.forScale(ProgressionScale.RETRO);
        var rows = new ArrayList<Row>();
        long oldPower = 0, newPower = 0;
        for (var id : standard.keySet().stream().sorted(Comparator.comparing(SkillId::path)).toList()) {
            var rule = config.rule(id);
            boolean child = SkillRelationships.isChild(id);
            var xp = balances.getOrDefault(id, BigDecimal.ZERO);
            int before = level(old, id, config, balances);
            int after = level(next, id, config, balances);
            if (rule.enabled() && !child) {
                oldPower += before;
                newPower += after;
            }
            var losses = new TreeMap<String, String>();
            for (var ability : standard.get(id)) {
                int rank = ability.rankForLevel(before);
                var revised = retro.get(id).stream().filter(a -> a.id().equals(ability.id())).findFirst().orElseThrow();
                if (rank <= revised.rankForLevel(after)) continue;
                int target = revised.rankUnlockLevels().get(rank - 1);
                var recovery = child ? "parent average " + target
                        : rule.levelCap() > 0 && target > rule.levelCap() ? "above cap"
                        : next.totalXpForLevel(target).subtract(xp).toPlainString();
                losses.put(ability.id() + "#" + rank, recovery);
            }
            rows.add(new Row(id, xp, before, after, child ? BigDecimal.ZERO : xp.subtract(next.totalXpForLevel(after)),
                    rule.levelCap(), Collections.unmodifiableMap(losses)));
        }
        return new RetroPreview(oldPower, newPower, List.copyOf(rows));
    }

    private static int level(XpCurve curve, SkillId id, SkillConfig config, Map<SkillId, BigDecimal> balances) {
        var parents = SkillRelationships.parents(id);
        if (!parents.isEmpty()) return (int) (parents.stream().mapToLong(p -> level(curve, p, config, balances)).sum() / parents.size());
        int cap = config.rule(id).levelCap();
        return curve.levelAt(balances.getOrDefault(id, BigDecimal.ZERO), cap == 0 ? Integer.MAX_VALUE : cap);
    }
}
