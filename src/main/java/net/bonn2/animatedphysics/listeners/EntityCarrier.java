package net.bonn2.animatedphysics.listeners;

import io.papermc.paper.entity.TeleportFlag;
import net.bonn2.animatedphysics.colliders.BarrierColliders;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Vehicle;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps mobs, dropped items and other loose entities on top of the barriers of a moving structure. Unlike players, these
 * are simulated by the server, so they can simply be teleported. Display and hanging entities are left alone, which
 * includes the animated blocks themselves.
 */
final class EntityCarrier {

    private static final double MAX_LIFT = 1.05;
    private static final double MARGIN = 0.01;

    /**
     * A slide along one horizontal axis, ending on solid ground at the hinge end.
     *
     * @param alongX    Whether the slide is along the x axis rather than the z axis.
     * @param direction 1 or -1.
     * @param goal      The coordinate along the axis where the slide ends.
     * @param groundY   The height to leave the entity at.
     */
    record Slide(boolean alongX, double direction, double goal, double groundY) {
    }

    private static final double START_SPEED = 0.05;
    private static final double ACCELERATION = 0.01;
    private static final double MAX_SPEED = 0.3;

    private static final class Sliding {
        private final Slide slide;
        private double speed = START_SPEED;

        private Sliding(Slide slide) {
            this.slide = slide;
        }
    }

    private static final Map<Entity, Sliding> sliding = new HashMap<>();

    private EntityCarrier() {
    }

    private static boolean isCarried(Entity entity) {
        if (entity instanceof Player || entity.isInsideVehicle() || entity.isDead())
            return false;
        if (entity.getScoreboardTags().stream().anyMatch(tag -> tag.startsWith("AnimatedPhysics")))
            return false;
        return entity instanceof LivingEntity || entity instanceof Item || entity instanceof ExperienceOrb
                || entity instanceof Vehicle || entity instanceof TNTPrimed;
    }

    private static boolean overlaps(Entity entity, Location location, BarrierColliders.Cell cell) {
        final double reach = 0.5 + entity.getWidth() / 2 - 0.001;
        return Math.abs(location.getX() - (cell.x() + 0.5)) < reach
                && Math.abs(location.getZ() - (cell.z() + 0.5)) < reach;
    }

    private static boolean intersects(Entity entity, BarrierColliders.Cell cell, double feet) {
        return cell.y() + 1 > feet + 0.001 && cell.y() < feet + entity.getHeight();
    }

    /**
     * @return Every carried entity that is close to one of the structure's barriers.
     */
    private static List<Entity> nearby() {
        final Map<String, BoundingBox> areas = new HashMap<>();
        for (BarrierColliders.Cell cell : BarrierColliders.placed())
        {
            final BoundingBox box =
                    new BoundingBox(cell.x(), cell.y(), cell.z(), cell.x() + 1, cell.y() + 1, cell.z() + 1);
            areas.merge(cell.world(), box, BoundingBox::union);
        }
        return areas.entrySet().stream()
                .flatMap(area -> {
                    final World world = Bukkit.getWorld(area.getKey());
                    if (world == null) return java.util.stream.Stream.<Entity>empty();
                    return world.getNearbyEntities(area.getValue().expand(2.0), EntityCarrier::isCarried).stream();
                })
                .toList();
    }

    /**
     * Determines what each entity is standing on. Must run before the barriers move.
     */
    static Map<Entity, AnimatedBlockListener> findRiders(List<AnimatedBlockListener> blocks) {
        final Map<Entity, AnimatedBlockListener> riders = new HashMap<>();
        for (Entity entity : nearby())
        {
            if (sliding.containsKey(entity)) continue;
            final Location location = entity.getLocation();
            double closest = Double.MAX_VALUE;
            for (AnimatedBlockListener block : blocks)
            {
                final BarrierColliders.Cell cell = block.lastCell;
                if (cell == null || !cell.world().equals(entity.getWorld().getName())
                        || Math.abs(location.getY() - (cell.y() + 1)) > 0.1 || !overlaps(entity, location, cell))
                    continue;
                final double dx = location.getX() - (cell.x() + 0.5);
                final double dz = location.getZ() - (cell.z() + 0.5);
                if (dx * dx + dz * dz >= closest) continue;
                closest = dx * dx + dz * dz;
                riders.put(entity, block);
            }
        }
        return riders;
    }

    /**
     * Moves riders along with their block, then moves anything a barrier has appeared inside of out of it. Must run
     * after the barriers move.
     *
     * @param riders The result of {@link #findRiders}.
     * @param blocks The block occupying each barrier.
     */
    static void carry(Map<Entity, AnimatedBlockListener> riders,
                      Map<BarrierColliders.Cell, AnimatedBlockListener> blocks) {
        riders.forEach((entity, block) -> {
            if (startSliding(entity, block)) return;
            final BarrierColliders.Cell from = block.riddenFrom;
            final BarrierColliders.Cell to = block.lastCell;
            if (from == null || from.equals(to)) return;
            final Location location = entity.getLocation().add(to.x() - from.x(), 0, to.z() - from.z());
            location.setY(to.y() + 1 + MARGIN);
            move(entity, location);
        });

        for (Entity entity : nearby())
        {
            if (sliding.containsKey(entity)) continue;
            final Location location = entity.getLocation();
            final double feet = location.getY();
            final List<BarrierColliders.Cell> near = BarrierColliders.placed().stream()
                    .filter(cell -> cell.world().equals(entity.getWorld().getName())
                            && overlaps(entity, location, cell))
                    .toList();
            final List<BarrierColliders.Cell> inside = near.stream()
                    .filter(cell -> intersects(entity, cell, feet))
                    .toList();
            if (inside.isEmpty()) continue;
            if (inside.stream().map(blocks::get).anyMatch(block -> block != null && startSliding(entity, block)))
                continue;

            double top = feet;
            for (BarrierColliders.Cell cell : inside)
                top = Math.max(top, cell.y() + 1);
            final double lifted = top + MARGIN;
            if (top - feet <= MAX_LIFT && near.stream().noneMatch(cell -> intersects(entity, cell, lifted)))
            {
                location.setY(lifted);
                move(entity, location);
                continue;
            }

            // The structure is steep here, so push the entity out ahead of it.
            final double reach = 0.5 + entity.getWidth() / 2 + MARGIN;
            double pushX = 0.0;
            double pushZ = 0.0;
            for (BarrierColliders.Cell cell : inside)
            {
                final AnimatedBlockListener block = blocks.get(cell);
                if (block == null) continue;
                if (Math.abs(block.motionX) > Math.abs(block.motionZ))
                {
                    final double push = cell.x() + 0.5 + Math.signum(block.motionX) * reach - location.getX();
                    if (Math.abs(push) > Math.abs(pushX)) pushX = push;
                }
                else if (block.motionZ != 0.0)
                {
                    final double push = cell.z() + 0.5 + Math.signum(block.motionZ) * reach - location.getZ();
                    if (Math.abs(push) > Math.abs(pushZ)) pushZ = push;
                }
            }
            if (pushX != 0.0 || pushZ != 0.0)
                move(entity, location.add(pushX, 0, pushZ));
        }

        slideAll();
    }

    private static boolean startSliding(Entity entity, AnimatedBlockListener block) {
        final Slide slide = block.slide(entity);
        if (slide == null) return false;
        sliding.put(entity, new Sliding(slide));
        return true;
    }

    /**
     * Moves every sliding entity one step towards the hinge, following the barriers down.
     */
    private static void slideAll() {
        sliding.entrySet().removeIf(entry -> {
            final Entity entity = entry.getKey();
            if (!entity.isValid() || entity.isInsideVehicle()) return true;
            final Sliding state = entry.getValue();
            final Slide slide = state.slide;
            final Location location = entity.getLocation();
            final double feet = location.getY();
            final double remaining =
                    (slide.goal() - (slide.alongX() ? location.getX() : location.getZ())) * slide.direction();
            if (remaining <= 0.0) return true;

            final double step = Math.min(state.speed, remaining) * slide.direction();
            state.speed = Math.min(MAX_SPEED, state.speed + ACCELERATION);
            location.add(slide.alongX() ? step : 0.0, 0.0, slide.alongX() ? 0.0 : step);

            final boolean arrived = remaining <= Math.abs(step) + 1.0e-6;
            if (arrived)
                location.setY(slide.groundY());
            else
                BarrierColliders.placed().stream()
                        .filter(cell -> cell.world().equals(entity.getWorld().getName())
                                && overlaps(entity, location, cell)
                                && cell.y() + 1 <= feet + MAX_LIFT)
                        .mapToInt(BarrierColliders.Cell::y)
                        .max()
                        .ifPresent(y -> location.setY(y + 1 + MARGIN));

            // Something built at the hinge end is in the way, so leave the entity where it is.
            final Material ahead = location.getBlock().getType();
            if (ahead != Material.BARRIER && ahead.isSolid()) return true;

            entity.setVelocity(new Vector());
            move(entity, location);
            return arrived;
        });
    }

    /**
     * Puts anything still sliding straight onto the ground, for when the structure stops moving.
     */
    static void finishSliding() {
        sliding.forEach((entity, state) -> {
            if (!entity.isValid() || entity.isInsideVehicle()) return;
            final Location location = entity.getLocation();
            if (state.slide.alongX())
                location.setX(state.slide.goal());
            else
                location.setZ(state.slide.goal());
            location.setY(state.slide.groundY());
            move(entity, location);
        });
        sliding.clear();
    }

    private static void move(Entity entity, Location location) {
        // Before Minecraft 1.21.10, an entity that is being ridden only teleports with this flag.
        entity.teleport(location, TeleportFlag.EntityState.RETAIN_PASSENGERS);
        entity.setFallDistance(0);
    }
}
