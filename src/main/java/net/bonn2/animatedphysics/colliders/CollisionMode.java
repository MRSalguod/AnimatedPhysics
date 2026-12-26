package net.bonn2.animatedphysics.colliders;

/**
 * How a moving structure is made solid.
 */
public enum CollisionMode {
    BARRIER,
    SHULKER,
    NONE;

    public CollisionMode next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public static CollisionMode parse(String name, CollisionMode fallback) {
        for (CollisionMode mode : values())
            if (mode.name().equalsIgnoreCase(name)) return mode;
        return fallback;
    }
}
