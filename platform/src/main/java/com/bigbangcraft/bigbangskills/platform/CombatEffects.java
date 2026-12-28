package com.bigbangcraft.bigbangskills.platform;

import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.config.SkillConfig;
import com.bigbangcraft.bigbangskills.common.config.SkillFormulaConfig;
import com.bigbangcraft.bigbangskills.common.persistence.PlayerProgressService;
import com.bigbangcraft.bigbangskills.common.skill.CombatEffect;
import com.bigbangcraft.bigbangskills.common.skill.CombatSkillEngine;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Shared application following the loader's final damage and successful credit. */
public final class CombatEffects {
    private static final ThreadLocal<Boolean> COMBAT_AREA = ThreadLocal.withInitial(() -> false);
    private final Map<UUID, RuptureState> ruptures = new ConcurrentHashMap<>();
    private final CombatSkillEngine combat;
    private final SkillConfig skillConfig;
    private final SkillFormulaConfig formulas;

    public CombatEffects(CombatSkillEngine combat, SkillConfig skillConfig, SkillFormulaConfig formulas) {
        this.combat = combat;
        this.skillConfig = skillConfig;
        this.formulas = formulas;
    }

    public static boolean secondaryDamage() { return COMBAT_AREA.get(); }

    public static CombatSkillEngine.Target target(LivingEntity entity, String type, boolean pvp) {
        var tags = entity.getTags();
        var origin = tags.contains("bigbangskills_cotw") ? CombatSkillEngine.Origin.SUMMONED
                : tags.contains("bigbangskills_spawner_mob") ? CombatSkillEngine.Origin.SPAWNER
                : tags.contains("bigbangskills_egg_mob") ? CombatSkillEngine.Origin.EGG
                : tags.contains("bigbangskills_nether_portal_mob") ? CombatSkillEngine.Origin.PORTAL
                : tags.contains("bigbangskills_bred_mob") ? CombatSkillEngine.Origin.BRED : CombatSkillEngine.Origin.NATURAL;
        boolean tamed = entity instanceof net.minecraft.world.entity.TamableAnimal tame && tame.isTame()
                || entity instanceof net.minecraft.world.entity.animal.horse.AbstractHorse horse && horse.isTamed();
        return new CombatSkillEngine.Target(type, pvp, tamed, origin);
    }

    public void applyCombatEffect(PlayerProgressService progress, boolean petAttack,
                                  ServerPlayer attacker, LivingEntity target, CombatEffect effect, DamageSource source, float damage, boolean skillPvp) {
        if (!ClassicGate.allows(attacker, target)) return;
        if (effect.aoeDamage() > 0 && !COMBAT_AREA.get()) {
            COMBAT_AREA.set(true);
            try {
                target.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(2.5), entity -> entity != target && entity != attacker && entity.isAlive() && ClassicGate.allows(attacker, entity)
                                && CombatSkillEngine.secondaryTargetAllowed(entity instanceof ServerPlayer,
                                skillPvp && attacker.level().getServer() != null && attacker.level().getServer().isPvpAllowed(),
                                entity instanceof ServerPlayer player && player.isSpectator(), ownedBy(attacker, entity)))
                        .stream().limit(areaTargetLimit(attacker)).forEach(entity -> entity.hurt(target.damageSources().playerAttack(attacker), (float) effect.aoeDamage()));
            } finally {
                COMBAT_AREA.set(false);
            }
        }
        if (!target.isAlive()) return;
        if (effect.daze()) {
            target.addEffect(new MobEffectInstance(MobEffects.CONFUSION, effect.statusDurationTicks(), effect.statusAmplifier()));
            if (target instanceof ServerPlayer victim) victim.setXRot(java.util.concurrent.ThreadLocalRandom.current().nextFloat() * 180.0F - 90.0F);
        }
        if (effect.cripple() && !target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN))
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, effect.statusDurationTicks(), effect.statusAmplifier()));
        if (effect.momentum()) attacker.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, effect.statusDurationTicks(), effect.statusAmplifier()));
        if (effect.greaterImpact()) {
            var strength = formulas.value("combat.axes.greater_impact_knockback");
            target.knockback(strength, target.getX() - attacker.getX(), target.getZ() - attacker.getZ());
        }
        if (effect.rupture() && effect.ruptureTickDamage() > 0 && !(target instanceof ServerPlayer victim && victim.isBlocking())) {
            ruptures.compute(target.getUUID(), (id, current) -> {
                if (current == null) return new RuptureState(attacker, target, effect.ruptureTickDamage(), effect.ruptureDurationTicks());
                current.ticksRemaining = effect.ruptureDurationTicks();
                current.damage = effect.ruptureTickDamage();
                return current;
            });
        }
        if (effect.armorDurabilityDamage() > 0) {
            for (var slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                var armor = target.getItemBySlot(slot);
                if (!armor.isEmpty()) {
                    var cap = (int) Math.ceil(armor.getMaxDamage() * (formulas.value("combat.axes.armor_impact_max_percent")) / 100.0);
                    armor.hurtAndBreak(Math.max(1, Math.min(effect.armorDurabilityDamage(), cap)), target, slot);
                }
            }
        }
        var grip = target instanceof ServerPlayer victim && progress != null
                && skillConfig.rule(SkillId.parse("bigbangskills:unarmed")).enabled()
                && progress.progress(victim.getUUID()).map(combat::ironGrip).orElse(false);
        if (effect.disarm() && !grip && target instanceof ServerPlayer victim && !victim.getMainHandItem().isEmpty()) {
            var held = victim.getMainHandItem();
            var drop = victim.drop(held, false);
            if (drop != null && formulas.value("combat.unarmed.disarm_anti_theft") > 0) {
                drop.addTag("bigbangskills_disarm_owner_" + victim.getUUID());
            }
            if (drop != null && victim.getMainHandItem() == held) victim.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
        if (petAttack && source.getEntity() instanceof LivingEntity pet) {
            if (effect.fastFood() && pet.getHealth() < pet.getMaxHealth())
                pet.setHealth(Math.min(pet.getMaxHealth(), pet.getHealth() + damage));
            if (effect.pummel()) target.knockback(1.5, target.getX() - pet.getX(), target.getZ() - pet.getZ());
        }
        if (target instanceof ServerPlayer victim && source.getEntity() instanceof LivingEntity damager
                && source.getDirectEntity() == damager && progress != null) {
            var skill = SkillId.parse("bigbangskills:swords");
            if (skillConfig.rule(skill).enabled()) {
                var profile = progress.progress(victim.getUUID()).orElse(null);
                var reflected = profile == null ? 0 : combat.counterAttackDamage(profile, damage);
                if (reflected > 0) damager.hurt(victim.damageSources().generic(), (float) reflected);
            }
        }
    }

    private static boolean ownedBy(ServerPlayer player, LivingEntity entity) {
        return entity instanceof net.minecraft.world.entity.TamableAnimal tame && tame.getOwner() == player
                || entity instanceof net.minecraft.world.entity.animal.horse.AbstractHorse horse && horse.isTamed()
                && player.getUUID().equals(horse.getOwnerUUID());
    }

    private static long areaTargetLimit(ServerPlayer attacker) {
        var path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(attacker.getMainHandItem().getItem()).getPath();
        return path.contains("netherite") ? 4 : path.contains("diamond") ? 3 : path.contains("iron") ? 2 : 1;
    }

    public void tickRuptures() {
        ruptures.entrySet().removeIf(entry -> {
            var rupture = entry.getValue();
            if (!rupture.target.isAlive() || !ClassicGate.allows(rupture.attacker, rupture.target) || rupture.ticksRemaining-- <= 0) return true;
            if (rupture.ticksRemaining % 10 == 0) rupture.target.hurt(rupture.target.damageSources().generic(), (float) rupture.damage);
            return false;
        });
    }

    private static final class RuptureState {
        private final LivingEntity target;
        private double damage;
        private int ticksRemaining;
        private final ServerPlayer attacker;
        private RuptureState(ServerPlayer attacker, LivingEntity target, double damage, int ticksRemaining) {
            this.attacker = attacker; this.target = target; this.damage = damage; this.ticksRemaining = ticksRemaining;
        }
    }
}
