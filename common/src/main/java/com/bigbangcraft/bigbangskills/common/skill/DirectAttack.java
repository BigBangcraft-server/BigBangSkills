package com.bigbangcraft.bigbangskills.common.skill;

/** A single synchronous Player.attack -> Entity.hurt call. Identity matters even on the same tick. */
public final class DirectAttack implements AutoCloseable {
    private static final ThreadLocal<DirectAttack> ACTIVE = new ThreadLocal<>();
    private final DirectAttack parent;
    private final Object player, target, source;
    private final float strength;
    private boolean claimed;

    public DirectAttack(Object player, Object target, Object source, float strength) {
        this.player = player;
        this.target = target;
        this.source = source;
        this.strength = strength;
        parent = ACTIVE.get();
        ACTIVE.set(this);
    }

    public static DirectAttack claim(Object player, Object target, Object source) {
        var hit = ACTIVE.get();
        if (hit == null || hit.claimed || hit.player != player || hit.target != target || hit.source != source
                || !(hit.strength >= 0 && hit.strength <= 1)) return null;
        hit.claimed = true;
        return hit;
    }

    public float strength() {
        return strength;
    }

    public boolean current() {
        return ACTIVE.get() == this;
    }

    @Override public void close() {
        if (parent == null) ACTIVE.remove();
        else ACTIVE.set(parent);
    }
}
