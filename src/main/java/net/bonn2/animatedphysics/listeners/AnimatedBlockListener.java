package net.bonn2.animatedphysics.listeners;

import net.bonn2.animatedphysics.AnimatedPhysics;
import net.bonn2.animatedphysics.colliders.BarrierColliders;
import net.bonn2.animatedphysics.colliders.CollisionMode;
import net.bonn2.animatedphysics.colliders.CollisionShulker;
import net.bonn2.animatedphysics.util.PlayerNudge;
import nl.pim16aap2.animatedarchitecture.core.animation.RotatedPosition;
import nl.pim16aap2.animatedarchitecture.core.api.IAnimatedArchitecturePlatform;
import nl.pim16aap2.animatedarchitecture.core.api.animatedblock.IAnimatedBlock;
import nl.pim16aap2.animatedarchitecture.core.api.animatedblock.IAnimatedBlockHook;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;


public class AnimatedBlockListener implements IAnimatedBlockHook
{
    /**
     * How long to keep sampling nearby players after an animation starts.
     */
    private static final int TRACE_TICKS = 40;

    /**
     * How far something must be tilted before players and loose entities start sliding off it.
     */
    private static final double SLIDE_ANGLE = Math.toRadians(35.0);

    /**
     * Horizontal radius, in blocks, within which a player is treated as standing on the structure.
     */
    private static final double TRACE_RADIUS = 4.0;

    /**
     * The largest distance a player's feet may be inside a collider and still be lifted on top of it. Barriers appear a
     * whole block at a time, so they need more than the vanilla step height used for shulkers.
     */
    private static final double SHULKER_MAX_LIFT = 0.6;
    private static final double BARRIER_MAX_LIFT = 1.05;

    /**
     * How far above or beside the collider a moved player is placed.
     */
    private static final double LIFT_MARGIN = 0.02;

    /**
     * Maximum horizontal distance per axis at which a player (0.6 wide) overlaps a collider (1.0 wide).
     */
    private static final double OVERLAP = 0.799;

    /**
     * Upward steps higher than this are made with a jump-like hop instead of a teleport.
     */
    private static final double HOP_STEP = 0.5;

    /**
     * Upward velocity of a hop. Clears one block in three ticks.
     */
    private static final double HOP_VELOCITY = 0.45;

    /**
     * How long a new barrier is held back while a player hops over it, and how long before they can hop again.
     */
    private static final int HOP_HOLD_TICKS = 8;
    private static final int HOP_COOLDOWN_TICKS = 10;

    /**
     * How long a player stays carried by a block after last standing on it, so hops and steps down do not leave them
     * behind.
     */
    private static final int SUPPORT_MEMORY_TICKS = 12;

    private record Support(AnimatedBlockListener listener, int tick) {
    }

    private static final Map<UUID, Support> lastSupports = new HashMap<>();
    private static final Map<UUID, Integer> hopStarts = new HashMap<>();
    // Player positions at the end of the previous tick, used to keep their walking speed through a hop.
    private static final Map<UUID, Location> lastPositions = new HashMap<>();

    /**
     * Height of a standing player.
     */
    private static final double PLAYER_HEIGHT = 1.8;

    /**
     * A solid unit cube, positioned by the center of its bottom face, and the direction it is moving in.
     */
    private record Collider(World world, double x, double y, double z, double motionX, double motionZ,
                            double maxLift) {
    }

    public static final List<AnimatedBlockListener> instances = new ArrayList<>();

    private static final Map<IAnimatedBlock, CollisionMode> chosenModes = new WeakHashMap<>();

    private static BukkitTask carryTask;

    private static BukkitTask traceTask;
    private static int traceEndTick = -1;

    public static void registerFactory(IAnimatedArchitecturePlatform animatedArchitecturePlatform) {
        animatedArchitecturePlatform.getAnimatedBlockHookManager().registerFactory(AnimatedBlockListener::new);
    }

    private final IAnimatedBlock animatedBlock;
    private CollisionShulker shulker;
    // Chosen per structure, so only known once the animation as a whole has been set up.
    private CollisionMode mode;
    private int count = 0;
    private boolean firstMoveLogged = false;
    // Written by preMove, which runs off the main thread.
    private volatile RotatedPosition currentPosition;
    private boolean active = false;
    // The barrier space used on the previous tick, so players standing on it can be moved along with it.
    BarrierColliders.Cell lastCell;
    BarrierColliders.Cell riddenFrom;
    private RotatedPosition trackedPosition;
    // Most recent non-zero horizontal movement of the block.
    double motionX;
    double motionZ;

    private AnimatedBlockListener(IAnimatedBlock animatedBlock)
    {
        this.animatedBlock = animatedBlock;
        this.currentPosition = animatedBlock.getStartPosition();
        instances.add(this);
    }

    @Override
    public @NotNull String getName() {
        return "AnimatedPhysicsBlockHook";
    }

    @Override
    public void preSpawn() {
        final int call = ++count;
        debug("preSpawn call=" + call
                + " block=" + animatedBlock.getStartPosition()
                + " world=" + animatedBlock.getWorld().worldName());
        // Temp: Fix preDeleteOriginalBlock being called multiple times
        if (call > 1) return;
        active = true;
        solidify(chosenModes.get(animatedBlock));
        carryPlayers();
        tracePlayers();
    }

    /**
     * Remembers how the blocks of one animation should be made solid. Depending on AnimatedArchitecture's timing this
     * runs before or after they spawn, so the blocks look their mode up when they need it.
     */
    static void choose(List<IAnimatedBlock> blocks, CollisionMode mode) {
        blocks.forEach(block -> chosenModes.put(block, mode));
    }

    /**
     * Makes a spawned block solid, once.
     */
    private void solidify(CollisionMode mode) {
        if (this.mode != null || mode == null) return;
        this.mode = mode;
        if (mode == CollisionMode.BARRIER)
        {
            lastCell = cell();
            BarrierColliders.place(lastCell);
        }
        else if (mode == CollisionMode.SHULKER)
            shulker = new CollisionShulker(animatedBlock.getStartPosition(), animatedBlock.getWorld());
    }

    /**
     * Once per tick while colliders exist, lifts players that a rising collider has moved into. Without this the player
     * ends up inside the collider, where the client ignores its collision and lets them fall through.
     */
    private static void carryPlayers() {
        if (carryTask != null) return;
        carryTask = Bukkit.getScheduler().runTaskTimer(
                AnimatedPhysics.plugin, AnimatedBlockListener::carryTick, 1L, 1L);
    }

    private void trackMotion() {
        final RotatedPosition now = currentPosition;
        if (trackedPosition != null)
        {
            final double dx = now.position().x() - trackedPosition.position().x();
            final double dz = now.position().z() - trackedPosition.position().z();
            if (Math.abs(dx) > 1.0e-4 || Math.abs(dz) > 1.0e-4)
            {
                motionX = dx;
                motionZ = dz;
            }
        }
        trackedPosition = now;
    }

    /**
     * @return How an entity on this block should slide off, or null if it should stay on. Entities slide when the block
     * is part of something that swings up from flat, such as a drawbridge being raised, once it is tilted enough. They
     * slide towards where the block ends up, and stop just past it, which is beyond the hinge.
     */
    EntityCarrier.Slide slide(Entity entity) {
        final RotatedPosition start = animatedBlock.getStartPosition();
        final RotatedPosition end = animatedBlock.getFinalPosition();
        if (end.position().y() - start.position().y() < 0.5) return null;

        final double dx = end.position().x() - start.position().x();
        final double dz = end.position().z() - start.position().z();
        final boolean alongX = Math.abs(dx) > Math.abs(dz);
        final double distance = alongX ? dx : dz;
        if (Math.abs(distance) < 0.5) return null;

        final RotatedPosition now = currentPosition;
        final double endAlong = alongX ? end.position().x() : end.position().z();
        final double nowAlong = alongX ? now.position().x() : now.position().z();
        final double rise = now.position().y() - start.position().y();
        if (Math.atan2(rise, Math.abs(nowAlong - endAlong)) < SLIDE_ANGLE) return null;

        final double direction = Math.signum(distance);
        final double goal = endAlong + 0.5 + direction * (0.5 + entity.getWidth() / 2 + 0.05);
        return new EntityCarrier.Slide(alongX, direction, goal, start.position().y() + 1.01);
    }

    /**
     * @return The block space the animated block currently occupies the most.
     */
    private BarrierColliders.Cell cell() {
        final RotatedPosition position = currentPosition;
        return new BarrierColliders.Cell(animatedBlock.getWorld().worldName(),
                (int) Math.floor(position.position().x() + 0.5),
                (int) Math.floor(position.position().y() + 0.5),
                (int) Math.floor(position.position().z() + 0.5));
    }

    private static void carryTick() {
        for (AnimatedBlockListener listener : instances)
        {
            if (listener.active)
                listener.solidify(chosenModes.getOrDefault(listener.animatedBlock, AnimatedPhysics.defaultMode()));
            listener.trackMotion();
        }
        // Who is standing on what has to be determined before the barriers move.
        final Map<Player, AnimatedBlockListener> riders = findRiders();
        final Map<Entity, AnimatedBlockListener> entityRiders = EntityCarrier.findRiders(instances);
        final List<Collider> colliders = updateBarriers(riders, entityRiders);
        colliders.addAll(shulkerColliders());

        if (instances.isEmpty())
        {
            EntityCarrier.finishSliding();
            PlayerSlider.finish();
            carryTask.cancel();
            carryTask = null;
            hopStarts.clear();
            lastSupports.clear();
            lastPositions.clear();
            return;
        }

        for (Player player : Bukkit.getOnlinePlayers())
        {
            if (player.isDead() || player.isFlying() || player.isInsideVehicle()
                    || player.getGameMode() == GameMode.SPECTATOR)
                continue;
            if (PlayerSlider.isSliding(player))
                PlayerSlider.push(player, lastPositions.get(player.getUniqueId()));
            else
                carry(player, colliders);
            lastPositions.put(player.getUniqueId(), player.getLocation());
        }
    }

    private static Map<Player, AnimatedBlockListener> findRiders() {
        final Map<Player, AnimatedBlockListener> riders = new HashMap<>();
        for (Player player : Bukkit.getOnlinePlayers())
        {
            final Location location = player.getLocation();
            double closest = Double.MAX_VALUE;
            for (AnimatedBlockListener listener : instances)
            {
                final BarrierColliders.Cell cell = listener.lastCell;
                if (cell == null || !cell.world().equals(player.getWorld().getName())
                        || !BarrierColliders.placed().contains(cell)
                        || Math.abs(location.getY() - (cell.y() + 1)) > 0.1)
                    continue;
                final double dx = location.getX() - (cell.x() + 0.5);
                final double dz = location.getZ() - (cell.z() + 0.5);
                if (Math.abs(dx) >= OVERLAP || Math.abs(dz) >= OVERLAP || dx * dx + dz * dz >= closest) continue;
                closest = dx * dx + dz * dz;
                riders.put(player, listener);
            }

            final int tick = Bukkit.getCurrentTick();
            final Integer hopStart = hopStarts.get(player.getUniqueId());
            if (hopStart != null && tick - hopStart < HOP_COOLDOWN_TICKS) riders.remove(player);
            final AnimatedBlockListener standingOn = riders.get(player);
            if (standingOn != null)
            {
                lastSupports.put(player.getUniqueId(), new Support(standingOn, tick));
                continue;
            }
            // Airborne: keep following the last block for as long as the player is still over it.
            final Support support = lastSupports.get(player.getUniqueId());
            if (support == null || tick - support.tick() > SUPPORT_MEMORY_TICKS
                    || !instances.contains(support.listener()))
                continue;
            final BarrierColliders.Cell cell = support.listener().lastCell;
            final double above = location.getY() - (cell.y() + 1);
            if (cell.world().equals(player.getWorld().getName())
                    && Math.abs(location.getX() - (cell.x() + 0.5)) < OVERLAP
                    && Math.abs(location.getZ() - (cell.z() + 0.5)) < OVERLAP
                    && above > -1.5 && above < 1.5)
                riders.put(player, support.listener());
        }
        return riders;
    }

    /**
     * Moves a player standing on this block's barrier sideways by the same amount the barrier just moved.
     * Upward steps are handled by {@link #holdForHops}, and downward steps by gravity.
     */
    private void ride(Player player) {
        final BarrierColliders.Cell from = riddenFrom;
        final BarrierColliders.Cell to = lastCell;
        if (from == null || from.equals(to)) return;
        if (to.x() == from.x() && to.z() == from.z()) return;
        PlayerNudge.move(player, to.x() - from.x(), player.getLocation().getY(), to.z() - from.z());
        player.setFallDistance(0);
        debug("ride player=" + player.getName() + " from=" + from + " to=" + to);
    }

    /**
     * Starts a hop for players a new barrier is about to step up under, and leaves that barrier out until their feet
     * are above it. If they do not make it in time, it is placed anyway and {@link #carry} moves them on top.
     */
    private static void holdForHops(Set<BarrierColliders.Cell> wanted,
                                    Map<BarrierColliders.Cell, AnimatedBlockListener> blocks) {
        final int tick = Bukkit.getCurrentTick();
        for (Player player : Bukkit.getOnlinePlayers())
        {
            if (player.isDead() || player.isFlying() || player.isInsideVehicle()
                    || player.getGameMode() == GameMode.SPECTATOR || PlayerSlider.isSliding(player))
                continue;
            final Location location = player.getLocation();
            final double feet = location.getY();
            final Integer start = hopStarts.get(player.getUniqueId());

            final List<BarrierColliders.Cell> inTheWay = wanted.stream()
                    .filter(cell -> !BarrierColliders.placed().contains(cell)
                            && cell.world().equals(player.getWorld().getName())
                            && Math.abs(location.getX() - (cell.x() + 0.5)) < OVERLAP
                            && Math.abs(location.getZ() - (cell.z() + 0.5)) < OVERLAP
                            && cell.y() + 1 - feet > 0.001
                            && cell.y() + 1 - feet <= BARRIER_MAX_LIFT)
                    .toList();

            if (start != null && tick - start < HOP_HOLD_TICKS)
            {
                inTheWay.forEach(wanted::remove);
            }
            else if ((start == null || tick - start >= HOP_COOLDOWN_TICKS)
                    && inTheWay.stream().anyMatch(cell -> cell.y() + 1 - feet > HOP_STEP))
            {
                hop(player);
                hopStarts.put(player.getUniqueId(), tick);
                // Follow the block being hopped onto, in case it moves sideways while the player is in the air.
                inTheWay.stream()
                        .filter(cell -> cell.y() + 1 - feet > HOP_STEP)
                        .findFirst()
                        .ifPresent(cell -> lastSupports.put(player.getUniqueId(), new Support(blocks.get(cell), tick)));
                inTheWay.forEach(wanted::remove);
            }
        }
    }

    /**
     * While a player is mid-hop, keeps the barriers they took off from, so they do not sink before the new one appears.
     */
    private static void keepFootingForHops(Set<BarrierColliders.Cell> cells) {
        final int tick = Bukkit.getCurrentTick();
        for (Player player : Bukkit.getOnlinePlayers())
        {
            final Integer start = hopStarts.get(player.getUniqueId());
            if (start == null || tick - start >= HOP_HOLD_TICKS || PlayerSlider.isSliding(player)) continue;
            final Location location = player.getLocation();
            for (BarrierColliders.Cell cell : BarrierColliders.placed())
            {
                if (cell.world().equals(player.getWorld().getName())
                        && Math.abs(location.getX() - (cell.x() + 0.5)) < OVERLAP
                        && Math.abs(location.getZ() - (cell.z() + 0.5)) < OVERLAP
                        && location.getY() >= cell.y() + 1 - 0.1
                        && location.getY() <= cell.y() + 2.5)
                    cells.add(cell);
            }
        }
    }

    private static void hop(Player player) {
        // The server does not know a player's velocity, so estimate it from how far they moved last tick.
        final Location last = lastPositions.get(player.getUniqueId());
        final Vector velocity = new Vector(0.0, HOP_VELOCITY, 0.0);
        if (last != null && last.getWorld().equals(player.getWorld()))
        {
            final double dx = player.getLocation().getX() - last.getX();
            final double dz = player.getLocation().getZ() - last.getZ();
            // Larger distances are teleports, not walking.
            if (dx * dx + dz * dz < 0.16)
                velocity.setX(dx).setZ(dz);
        }
        player.setVelocity(velocity);
        player.setFallDistance(0);
        debug("hop player=" + player.getName() + " y=" + String.format("%.3f", player.getLocation().getY()));
    }

    private static List<Collider> updateBarriers(Map<Player, AnimatedBlockListener> riders,
                                                 Map<Entity, AnimatedBlockListener> entityRiders) {
        final Map<BarrierColliders.Cell, AnimatedBlockListener> wanted = new HashMap<>();
        for (AnimatedBlockListener listener : instances)
        {
            if (!listener.active || listener.mode != CollisionMode.BARRIER) continue;
            listener.riddenFrom = listener.lastCell;
            listener.lastCell = listener.cell();
            wanted.put(listener.lastCell, listener);
        }
        riders.forEach((player, listener) -> {
            if (!PlayerSlider.start(player, listener)) listener.ride(player);
        });
        final Set<BarrierColliders.Cell> cells = new HashSet<>(wanted.keySet());
        holdForHops(cells, wanted);
        keepFootingForHops(cells);
        PlayerSlider.prepare(cells, instances);
        BarrierColliders.update(cells);
        EntityCarrier.carry(entityRiders, wanted);

        final List<Collider> colliders = new ArrayList<>();
        for (BarrierColliders.Cell cell : BarrierColliders.placed())
        {
            final AnimatedBlockListener listener = wanted.get(cell);
            final World world = Bukkit.getWorld(cell.world());
            if (listener == null || world == null) continue;
            colliders.add(new Collider(world, cell.x() + 0.5, cell.y(), cell.z() + 0.5,
                    listener.motionX, listener.motionZ, BARRIER_MAX_LIFT));
        }
        return colliders;
    }

    private static List<Collider> shulkerColliders() {
        final List<Collider> colliders = new ArrayList<>();
        for (AnimatedBlockListener listener : instances)
        {
            if (listener.shulker == null) continue;
            final Location location = listener.shulker.getLocation();
            colliders.add(new Collider(location.getWorld(), location.getX(), location.getY(), location.getZ(),
                    listener.motionX, listener.motionZ, SHULKER_MAX_LIFT));
        }
        return colliders;
    }

    private static void carry(Player player, List<Collider> colliders) {
        final Location location = player.getLocation();
        final double feet = location.getY();

        final List<Collider> near = colliders.stream()
                .filter(collider -> collider.world().equals(player.getWorld())
                        && Math.abs(location.getX() - collider.x()) < OVERLAP
                        && Math.abs(location.getZ() - collider.z()) < OVERLAP)
                .toList();
        final List<Collider> inside = near.stream()
                .filter(collider -> intersects(collider, feet))
                .toList();
        if (inside.isEmpty()) return;
        final double maxLift = inside.stream().mapToDouble(Collider::maxLift).max().orElse(0.0);

        // Lift on top of whatever the player is inside of, if that is a small enough step and leaves them free.
        double top = feet;
        for (Collider collider : inside)
            top = Math.max(top, collider.y() + 1.0);
        final double lifted = top + LIFT_MARGIN;
        final boolean canLift = top - feet <= maxLift
                && near.stream().noneMatch(collider -> intersects(collider, lifted));

        // Otherwise the structure is steep here, so push the player out ahead of it.
        double newY = feet;
        double pushX = 0.0;
        double pushZ = 0.0;
        if (canLift)
        {
            newY = lifted;
        }
        else
        {
            for (Collider collider : inside)
            {
                if (Math.abs(collider.motionX()) > Math.abs(collider.motionZ()))
                {
                    final double push = collider.x()
                            + Math.signum(collider.motionX()) * (OVERLAP + LIFT_MARGIN) - location.getX();
                    if (Math.abs(push) > Math.abs(pushX)) pushX = push;
                }
                else if (collider.motionZ() != 0.0)
                {
                    final double push = collider.z()
                            + Math.signum(collider.motionZ()) * (OVERLAP + LIFT_MARGIN) - location.getZ();
                    if (Math.abs(push) > Math.abs(pushZ)) pushZ = push;
                }
            }
            if (pushX == 0.0 && pushZ == 0.0) return;
        }

        PlayerNudge.move(player, pushX, newY, pushZ);
        player.setFallDistance(0);
        debug("move player=" + player.getName()
                + " y=" + String.format("%.3f", feet) + "->" + String.format("%.3f", newY)
                + " push=" + String.format("%.3f", pushX) + "," + String.format("%.3f", pushZ));
    }

    private static boolean intersects(Collider collider, double feet) {
        return collider.y() + 1.0 > feet + 0.001 && collider.y() < feet + PLAYER_HEIGHT;
    }

    static void debug(String message) {
        if (!AnimatedPhysics.isDebugLogging()) return;
        Bukkit.getLogger().info("[AnimatedPhysics/debug] tick=" + Bukkit.getCurrentTick()
                + " thread=" + (Bukkit.isPrimaryThread() ? "main" : Thread.currentThread().getName())
                + " " + message);
    }

    @Override
    public void preMove(@NotNull RotatedPosition newPosition) {
        if (!firstMoveLogged)
        {
            firstMoveLogged = true;
            debug("first preMove from=" + animatedBlock.getStartPosition() + " to=" + newPosition);
        }
        currentPosition = newPosition;
        if (AnimatedPhysics.plugin.isEnabled())
            Bukkit.getScheduler().runTask(AnimatedPhysics.plugin, () -> {
                if (shulker != null) shulker.move(newPosition);
            });
    }

    @Override
    public void postKill() {
        if (AnimatedPhysics.plugin.isEnabled())
            Bukkit.getScheduler().runTask(AnimatedPhysics.plugin, () -> {
                if (shulker != null) shulker.remove();
                instances.remove(this);
            });
    }

    public void removeNow() {
        if (shulker != null) shulker.remove();
        instances.remove(this);
    }

    /**
     * Starts sampling nearby players once per tick for {@link #TRACE_TICKS} ticks, so the log shows whether a player
     * standing on the structure keeps support as it moves. Only active while debug logging is enabled.
     */
    private static void tracePlayers() {
        if (!AnimatedPhysics.isDebugLogging()) return;
        traceEndTick = Math.max(traceEndTick, Bukkit.getCurrentTick() + TRACE_TICKS);
        if (traceTask != null) return;
        traceTask = Bukkit.getScheduler().runTaskTimer(
                AnimatedPhysics.plugin, AnimatedBlockListener::traceTick, 0L, 1L);
    }

    private static void traceTick() {
        final int tick = Bukkit.getCurrentTick();
        if (!AnimatedPhysics.isDebugLogging() || tick > traceEndTick)
        {
            if (traceTask != null) traceTask.cancel();
            traceTask = null;
            return;
        }

        for (Player player : Bukkit.getOnlinePlayers())
        {
            double nearestHorizSq = Double.MAX_VALUE;
            double nearestBlockY = 0.0;
            AnimatedBlockListener nearest = null;
            for (AnimatedBlockListener listener : instances)
            {
                final RotatedPosition position = listener.currentPosition;
                if (position == null) continue;
                if (!listener.animatedBlock.getWorld().worldName().equals(player.getWorld().getName()))
                    continue;
                final double dx = player.getLocation().getX() - (position.position().x() + 0.5);
                final double dz = player.getLocation().getZ() - (position.position().z() + 0.5);
                final double distSq = dx * dx + dz * dz;
                if (distSq < nearestHorizSq)
                {
                    nearestHorizSq = distSq;
                    nearestBlockY = position.position().y();
                    nearest = listener;
                }
            }
            if (nearestHorizSq > TRACE_RADIUS * TRACE_RADIUS) continue;

            final String collider = nearest == null || nearest.shulker == null
                    ? "collider=none"
                    : "collider[" + nearest.shulker.describe() + "]";

            Bukkit.getLogger().info("[AnimatedPhysics/trace] tick=" + tick
                    + " player=" + player.getName()
                    + " y=" + String.format("%.3f", player.getLocation().getY())
                    + " vy=" + String.format("%.3f", player.getVelocity().getY())
                    + " fall=" + String.format("%.2f", player.getFallDistance())
                    + " onGround=" + player.isOnGround()
                    + " nearestBlockY=" + nearestBlockY
                    + " horizDist=" + String.format("%.2f", Math.sqrt(nearestHorizSq))
                    + " instances=" + instances.size()
                    + " " + collider);
        }
    }
}
