package com.elementalchains;

import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Helpers for orienting item-display models. */
public final class Orient {
    private Orient() {
    }

    /**
     * Rotation that makes a model whose tip points along +Z (model space) point along {@code dir}.
     * Item displays render the item rotated 180 degrees about Y, so with {@code flip} (the default)
     * the visible tip is -Z; configurable because it cannot be verified without a client.
     */
    public static Quaternionf aim(Vector dir, boolean flip) {
        Vector3f to = new Vector3f((float) dir.getX(), (float) dir.getY(), (float) dir.getZ());
        if (to.lengthSquared() < 1.0E-8f) {
            return new Quaternionf();
        }
        to.normalize();
        Vector3f from = flip ? new Vector3f(0, 0, -1) : new Vector3f(0, 0, 1);
        return new Quaternionf().rotationTo(from, to);
    }
}
