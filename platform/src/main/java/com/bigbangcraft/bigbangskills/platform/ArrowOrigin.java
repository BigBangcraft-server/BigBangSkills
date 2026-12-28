package com.bigbangcraft.bigbangskills.platform;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.phys.Vec3;

/** Captured before impact. A piercing shot may pay once per distinct victim. */
public record ArrowOrigin(Vec3 position, long expiresAt, double force, boolean allowed, UUID shooter,
                          boolean crossbow, net.minecraft.world.level.Level level, Set<UUID> paid) {
    public static ArrowOrigin capture(AbstractArrow arrow, ServerPlayer owner) {
        return new ArrowOrigin(arrow.position(), arrow.level().getGameTime() + 2400,
                arrow.getDeltaMovement().length() / 3.0, ClassicGate.allows(owner, arrow), owner.getUUID(),
                arrow.getWeaponItem() != null && arrow.getWeaponItem().getItem() instanceof CrossbowItem,
                arrow.level(), new HashSet<>());
    }

    public boolean valid(AbstractArrow arrow) {
        return allowed && level == arrow.level() && level.getGameTime() < expiresAt
                && arrow.getOwner() instanceof ServerPlayer owner && owner.level() == level && shooter.equals(owner.getUUID());
    }

    public static boolean claim(java.util.Map<UUID, ArrowOrigin> origins, Entity direct, Entity victim) {
        if (!(direct instanceof AbstractArrow arrow)) return true;
        var shot = origins.get(arrow.getUUID());
        return shot != null && shot.valid(arrow) && victim.level() == shot.level && shot.paid.add(victim.getUUID());
    }
}
