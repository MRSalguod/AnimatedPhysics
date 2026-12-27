package net.bonn2.animatedphysics.colliders;

import io.papermc.paper.entity.TeleportFlag;
import net.kyori.adventure.text.Component;
import nl.pim16aap2.animatedarchitecture.core.animation.RotatedPosition;
import nl.pim16aap2.animatedarchitecture.core.api.IWorld;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Shulker;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class CollisionShulker {

    // Height at which a shulker rides a small armor stand, so that the shulker sits exactly on the block position.
    // Minecraft 1.20.2 raised it.
    public static final double SHULKER_OFFSET =
            List.of("1.20", "1.20.1").contains(Bukkit.getMinecraftVersion()) ? 0.740625 : 0.9875;

    private static final String STAND_TAG = "AnimatedPhysicsAS";
    private static final String SHULKER_TAG = "AnimatedPhysicsS";

    // Entity ids of the colliders in use. An entity gets a new id each time it is loaded from disk, so a collider that is
    // not in here was left behind.
    private static final Set<Integer> inUse = new HashSet<>();

    private final ArmorStand armorStand;
    private final Shulker shulker;

    public CollisionShulker(RotatedPosition rotatedPosition, IWorld iWorld) {
        World world = Bukkit.getWorld(iWorld.worldName());
        armorStand = world.spawn(
                new Location(world, rotatedPosition.position().x() + 0.5, rotatedPosition.position().y() - SHULKER_OFFSET, rotatedPosition.position().z() + 0.5),
                ArmorStand.class,
                entity -> {
                    inUse.add(entity.getEntityId());
                    entity.setPersistent(true);
                    entity.customName(Component.text("AnimatedPhysicsAS"));
                    entity.addScoreboardTag(STAND_TAG);
                    entity.setCustomNameVisible(false);
                    entity.setGravity(false);
                    entity.setBasePlate(false);
                    entity.setInvisible(true);
                    entity.setInvulnerable(true);
                    entity.setAI(false);
                    entity.setSilent(true);
                    entity.setCanPickupItems(false);
                    entity.setSmall(true);
        });
        shulker = world.spawn(
                new Location(world, rotatedPosition.position().x() + 0.5, rotatedPosition.position().y(), rotatedPosition.position().z() + 0.5),
                Shulker.class,
                entity -> {
                    inUse.add(entity.getEntityId());
                    entity.setPersistent(true);
                    entity.customName(Component.text("AnimatedPhysicsS"));
                    entity.addScoreboardTag(SHULKER_TAG);
                    entity.setPeek(0);
                    entity.setAware(false);
                    entity.setCustomNameVisible(false);
                    entity.setGravity(false);
                    entity.setInvisible(true);
                    entity.setInvulnerable(true);
                    entity.setAI(false);
                    entity.setSilent(true);
                    entity.setCanPickupItems(false);
                    armorStand.addPassenger(entity);
        });
    }

    public void move(RotatedPosition rotatedPosition) {
        // Before Minecraft 1.21.10, a teleport drops the passengers unless told otherwise.
        armorStand.teleport(
                new Location(armorStand.getWorld(), rotatedPosition.position().x() + 0.5, rotatedPosition.position().y() - SHULKER_OFFSET, rotatedPosition.position().z() + 0.5),
                TeleportFlag.EntityState.RETAIN_PASSENGERS
        );
    }

    public Location getLocation() {
        return shulker.getLocation();
    }

    public void remove() {
        shulker.remove();
        armorStand.remove();
        inUse.remove(shulker.getEntityId());
        inUse.remove(armorStand.getEntityId());
    }

    /**
     * Whether the entity is one of the shulkers or armor stands that this plugin uses as colliders.
     */
    public static boolean isCollider(Entity entity) {
        final Set<String> tags = entity.getScoreboardTags();
        return tags.contains(STAND_TAG) || tags.contains(SHULKER_TAG);
    }

    /**
     * Removes the colliders among the given entities that no moving structure uses, such as those saved with the world
     * before a crash.
     *
     * @return The number of entities removed.
     */
    public static int removeLeftovers(Collection<? extends Entity> entities) {
        int removed = 0;
        for (Entity entity : entities)
        {
            if (!isCollider(entity) || inUse.contains(entity.getEntityId())) continue;
            entity.remove();
            removed++;
        }
        return removed;
    }

    /**
     * Describes the current state of the collision entities for debug logging.
     *
     * @return A single-line description of the shulker and its armor stand.
     */
    public String describe() {
        return "shulker[y=" + String.format("%.3f", shulker.getLocation().getY())
                + ",valid=" + shulker.isValid()
                + ",dead=" + shulker.isDead()
                + ",vehicle=" + (shulker.getVehicle() != null)
                + ",passengers=" + armorStand.getPassengers().size()
                + "] stand[y=" + String.format("%.3f", armorStand.getLocation().getY())
                + ",valid=" + armorStand.isValid()
                + ",dead=" + armorStand.isDead()
                + "]";
    }
}
