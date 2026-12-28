package com.bigbangcraft.bigbangskills.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import com.bigbangcraft.bigbangskills.common.skill.GameplayService;
import com.bigbangcraft.bigbangskills.common.skill.BlockBreakAction;
import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.ability.*;
import com.bigbangcraft.bigbangskills.common.config.SkillConfig;
import com.bigbangcraft.bigbangskills.common.config.SkillFormulaConfig;
import com.bigbangcraft.bigbangskills.common.notification.NotificationService;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService;
import com.bigbangcraft.bigbangskills.common.skill.SkillMessages;
import java.time.Instant;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerPlayer;
import static net.minecraft.ChatFormatting.*;
import static com.bigbangcraft.bigbangskills.platform.SkillChat.*;

/** Commands ask for a reason. An ordinary right-click must also work when a skill is locked. */
public final class AbilityActivation {
    private final Supplier<CombatWeapons> combatWeapons;

    public AbilityActivation(Supplier<CombatWeapons> combatWeapons) {
        this.combatWeapons = combatWeapons;
    }

    private record Ready(ServerPlayer player, net.minecraft.world.item.ItemStack tool, int slot,
                         Object dimension, String action, long tick) {
        boolean matches(ServerPlayer current) {
            return current == player && player.isAlive() && dimension == player.level().dimension()
                    && slot == player.getInventory().selected && tool == player.getMainHandItem()
                    && AbilityService.inWindow(tick, player.level().getGameTime());
        }
    }
    private final java.util.Map<java.util.UUID, Ready> ready = new java.util.HashMap<>();

    private static final ResourceLocation SPEED = ResourceLocation.fromNamespaceAndPath("bigbangskills", "break_speed");
    private record Mining(ServerPlayer player, BlockPos pos, String ability, net.minecraft.world.item.ItemStack tool) {}
    private final java.util.Map<java.util.UUID, Mining> mining = new java.util.HashMap<>();

    public boolean prepared(ServerPlayer player, AbilityDefinition ability) {
        var state = ready.get(player.getUUID());
        return state != null && state.matches(player) && correctTool(player, ability.skillId().path())
                && (state.action().equals(ability.id()) || state.action().equals("axe"));
    }

    public void clear(java.util.UUID id) {
        ready.remove(id);
        stopBreaking(id);
    }

    public void stopBreaking(java.util.UUID id) {
        var state = mining.remove(id);
        if (state != null) state.player().getAttribute(Attributes.BLOCK_BREAK_SPEED).removeModifier(SPEED);
    }

    public boolean interested(ServerPlayer player, AbilityService abilities) {
        var id = player.getUUID();
        return ready.containsKey(id) || abilities.isActive(id, "mining.super_breaker", Instant.now())
                || abilities.isActive(id, "excavation.giga_drill_breaker", Instant.now());
    }

    /** Called after the start checks, before vanilla evaluates the very first break increment. */
    public void startBreaking(ServerPlayer player, BlockPos pos, GameplayService game, PlayerProgressService progress,
                              SkillConfig config, SkillFormulaConfig formulas, AbilityService abilities) {
        var state = player.level().getBlockState(pos);
        var item = player.getMainHandItem();
        if (state.isAir() || state.getDestroySpeed(player.level(), pos) < 0 || !player.hasCorrectToolForDrops(state)
                || !ClassicGate.allows(player, player.level(), pos) || !ClassicGate.hasBuildingAccess(player)) return;
        boolean pick = correctTool(player, "mining");
        if (!pick && !correctTool(player, "excavation")) return;
        var skill = SkillId.parseUserInput(pick ? "mining" : "excavation");
        var ability = pick ? "mining.super_breaker" : "excavation.giga_drill_breaker";
        var block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (!game.hasBlockXp(skill, block) || !config.rule(skill).pve()) return;
        if (!abilities.isActive(player.getUUID(), ability, Instant.now())
                && !begin(player, skill, false, progress, config, formulas, abilities)) return;
        var speed = player.getAttribute(Attributes.BLOCK_BREAK_SPEED);
        var multiplier = formulas.value("abilities.break_speed_multiplier");
        if (multiplier <= 1 || speed == null || speed.hasModifier(SPEED)) return;
        speed.addTransientModifier(new AttributeModifier(SPEED, multiplier - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        mining.put(player.getUUID(), new Mining(player, pos.immutable(), ability, item));
    }

    public void tick(net.minecraft.server.MinecraftServer server, AbilityService abilities) {
        mining.values().removeIf(m -> {
            var p = m.player();
            if (p == server.getPlayerList().getPlayer(p.getUUID()) && p.isAlive() && p.getMainHandItem() == m.tool()
                    && ClassicGate.allows(p, p.level(), m.pos()) && ClassicGate.hasBuildingAccess(p)
                    && abilities.isActive(p.getUUID(), m.ability(), Instant.now())) return false;
            p.getAttribute(Attributes.BLOCK_BREAK_SPEED).removeModifier(SPEED);
            return true;
        });
        ready.values().removeIf(r -> !r.matches(server.getPlayerList().getPlayer(r.player().getUUID()))
                || !ClassicGate.allows(r.player()));
    }

    private boolean correctTool(ServerPlayer player, String skill) {
        var held = player.getMainHandItem();
        var item = held.getItem();
        return switch (skill) {
            case "swords", "axes" -> combatWeapons.get().matches(held, skill);
            case "unarmed" -> held.isEmpty();
            case "woodcutting" -> item instanceof net.minecraft.world.item.AxeItem;
            case "mining" -> item instanceof net.minecraft.world.item.PickaxeItem;
            case "excavation" -> item instanceof net.minecraft.world.item.ShovelItem;
            case "herbalism" -> item instanceof net.minecraft.world.item.HoeItem;
            default -> false;
        };
    }

    public BlockBreakAction confirmBreak(ServerPlayer player, BlockBreakAction action, GameplayService game,
                                         PlayerProgressService progress, SkillConfig config,
                                         SkillFormulaConfig formulas, AbilityService abilities) {
        stopBreaking(player.getUUID());
        if (action.abilityActive() || action.eventCancelled() || !action.provenanceKnown() || action.placed()
                || !ready.containsKey(player.getUUID()) || action.herbalismBlock() && action.insideVehicle()
                && formulas.value("herbalism.prevent_afk_leveling") > 0) return action;
        var skill = GameplayService.skillFor(action);
        return skill != null && game.hasBlockXp(skill, action.blockId())
                && begin(player, skill, false, progress, config, formulas, abilities) ? action.activated() : action;
    }

    public boolean begin(ServerPlayer player, SkillId skill, boolean pvp, PlayerProgressService progress,
                         SkillConfig config, SkillFormulaConfig formulas, AbilityService abilities) {
        var id = player.getUUID();
        var prep = ready.get(id);
        if (prep == null) return false;
        if (!prep.matches(player) || !ClassicGate.allows(player)) {
            clear(id);
            return false;
        }
        if (skill == null || !correctTool(player, skill.path()) || !config.rule(skill).allowsCombat(pvp)
                || progress == null) return false;
        var ability = DefaultAbilityCatalog.all().getOrDefault(skill, List.of()).stream()
                .filter(a -> a.type() == AbilityType.ACTIVE && !a.id().equals("mining.blast_mining")
                        && (prep.action().equals(a.id()) || prep.action().equals("axe"))).findFirst().orElse(null);
        if (ability == null || !config.available(ability, formulas)) return false;
        var state = progress.progress(id).map(profile -> profile.get(skill)).orElse(null);
        if (state == null || state.level() < ability.unlockLevel()) return false;
        clear(id);
        return confirm(player, ability, state.level(), config, formulas, abilities, true) != 0;
    }

    public int activateAbility(ServerPlayer player, SkillId skill, String requested, boolean explicit,
                                      PlayerProgressService progress, SkillConfig config, SkillFormulaConfig formulas,
                                      AbilityService abilities, NotificationService notifications) {
        boolean blockSkill = skill != null && switch (skill.path()) {
            case "mining", "excavation", "herbalism", "woodcutting" -> true;
            default -> false;
        };
        if (!ClassicGate.allows(player) || !player.isAlive() || blockSkill && !ClassicGate.hasBuildingAccess(player)) {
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
        if (ability.id().equals("mining.blast_mining"))
            return confirm(player, ability, level, config, formulas, abilities, notify);
        if (!correctTool(player, skill.path())) {
            if (explicit) bar(player, RED, "ability.tool", name);
            return 0;
        }
        if (!abilities.available() || abilities.secondsLeft(id, ability.id()) > 0) {
            if (notify) failure(player, ability, abilities, name);
            return 0;
        }
        String action = !explicit && skill.path().equals("axes") && player.getMainHandItem().getItem() instanceof net.minecraft.world.item.AxeItem
                ? "axe" : ability.id();
        var previous = ready.get(id);
        if (previous != null && previous.matches(player) && previous.action().equals(action)) {
            if (explicit) bar(player, AQUA, "ability.ready", name);
            return 0;
        }
        ready.put(id, new Ready(player, player.getMainHandItem(), player.getInventory().selected,
                player.level().dimension(), action, player.level().getGameTime()));
        bar(player, AQUA, "ability.ready", name);
        return 1;
    }

    private static int confirm(ServerPlayer player, AbilityDefinition ability, int level, SkillConfig config,
                               SkillFormulaConfig formulas, AbilityService abilities, boolean notify) {
        var id = player.getUUID();
        var name = SkillMessages.text("bigbangskills.ability." + ability.id(), locale(player));
        var now = Instant.now();
        var duration = config.abilityDuration(ability, level, formulas);
        if (abilities.activate(id, ability, level, now, config.abilityCooldown(ability), duration)) {
            bar(player, GREEN, "ability.activated", name, duration.getSeconds());
            return 1;
        }
        if (notify) failure(player, ability, abilities, name);
        return 0;
    }

    private static void failure(ServerPlayer player, AbilityDefinition ability, AbilityService abilities, String name) {
        if (!abilities.available()) bar(player, RED, "ability.storage");
        else bar(player, YELLOW, "ability.cooldown", name, Math.max(1L, abilities.secondsLeft(player.getUUID(), ability.id())));
    }
}
