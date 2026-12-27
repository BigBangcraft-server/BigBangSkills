package com.bigbangcraft.bigbangskills.platform;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.ability.*;
import com.bigbangcraft.bigbangskills.common.config.SkillConfig;
import com.bigbangcraft.bigbangskills.common.config.SkillFormulaConfig;
import com.bigbangcraft.bigbangskills.common.notification.NotificationService;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService;
import com.bigbangcraft.bigbangskills.common.skill.SkillMessages;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import static net.minecraft.ChatFormatting.*;
import static com.bigbangcraft.bigbangskills.platform.SkillChat.*;

/** Commands ask for a reason. An ordinary right-click must also work when a skill is locked. */
public final class AbilityActivation {
    private AbilityActivation() {}

    public static int activateAbility(ServerPlayer player, SkillId skill, String requested, boolean explicit,
                                      PlayerProgressService progress, SkillConfig config, SkillFormulaConfig formulas,
                                      AbilityService abilities, NotificationService notifications) {
        if (!ClassicGate.allows(player) || !player.isAlive()) {
            if (explicit) bar(player, RED, "ability.context");
            return 0;
        }
        var ability = skill == null ? null : DefaultAbilityCatalog.all().getOrDefault(skill, List.of()).stream()
                .filter(a -> a.type() == AbilityType.ACTIVE && (a.id().equals(skill.path() + "." + requested) || a.id().equals(requested)))
                .findFirst().orElse(null);
        if (ability == null) {
            if (explicit) bar(player, RED, "ability.unknown");
            return 0;
        }
        var id = player.getUUID();
        var state = progress == null ? null : progress.progress(id).map(p -> p.get(skill)).orElse(null);
        if (state == null) {
            if (explicit) bar(player, YELLOW, progress == null ? "runtime.unavailable" : "profile.loading");
            return 0;
        }
        var rule = config.rule(skill);
        var level = state.level();
        var locale = locale(player);
        var name = SkillMessages.text("bigbangskills.ability." + ability.id(), locale);
        if (!config.available(ability, formulas)) {
            if (explicit) bar(player, RED, "ability.disabled", name);
            return 0;
        }
        if (level < ability.unlockLevel()) {
            if (explicit) bar(player, YELLOW, "ability.locked", name, ability.unlockLevel(),
                    SkillMessages.text("bigbangskills.skill." + skill.path(), locale));
            return 0;
        }
        if (config.abilityOnlyWhenSneaking() && !player.isCrouching()) {
            if (explicit) bar(player, YELLOW, "ability.sneak", name);
            return 0;
        }
        var now = Instant.now();
        boolean notify = notifications.newAbilityAttempt(id, now) || explicit;
        if (abilities.isActive(id, ability.id(), now)) {
            if (explicit) bar(player, AQUA, "ability.active", name);
            return 0;
        }
        var duration = rule.abilityDurationSeconds() == 0
                ? AbilityService.levelDuration(level, (int) formulas.value("abilities.duration_cap_level"),
                        (int) formulas.value("abilities.duration_increase_level"))
                : Duration.ofSeconds(rule.abilityDurationSeconds());
        if (abilities.activate(id, ability, level, now, config.abilityCooldown(ability), duration)) {
            bar(player, GREEN, "ability.activated", name, duration.getSeconds());
            return 1;
        }
        if (notify) {
            if (!abilities.available()) bar(player, RED, "ability.storage");
            else bar(player, YELLOW, "ability.cooldown", name, Math.max(1L, abilities.secondsLeft(id, ability.id())));
        }
        return 0;
    }
}
