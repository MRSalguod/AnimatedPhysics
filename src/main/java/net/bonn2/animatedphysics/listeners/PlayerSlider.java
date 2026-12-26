package net.bonn2.animatedphysics.listeners;

import net.bonn2.animatedphysics.colliders.BarrierColliders;
import net.bonn2.animatedphysics.util.PlayerNudge;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Slides players off a rising structure towards its hinge. Players are simulated by their own client, so instead of
 * being teleported every tick they are pushed with velocity, down a staircase of barriers that leads to the ground.
 */
final class PlayerSlider {

    private static final double START_SPEED = 0.06;
    private static final double ACCELERATION = 0.008;
    private static final double MAX_SPEED = 0.22;
    private static final double HALF_WIDTH = 0.3;
    private static final double BODY_HEIGHT = 2.2;

    /**
     * How many blocks ahead of a player the way is prepared, to allow for the delay before the server sees them move.
     */
    private static final int LOOKAHEAD = 4;

    private static final class State {
        private final EntityCarrier.Slide slide;
        private final int groundTop;
        private final double startHeight;
        private final double startDistance;
        private double speed = START_SPEED;

        private State(EntityCarrier.Slide slide, Location location) {
            this.slide = slide;
            this.groundTop = (int) Math.floor(slide.groundY());
            this.startHeight = Math.max(0.0, location.getY() - groundTop);
            this.startDistance = Math.max(0.5, remaining(location));
        }

        private double remaining(Location location) {
            return (slide.goal() - (slide.alongX() ? location.getX() : location.getZ())) * slide.direction();
        }

        /**
         * @return The height of the staircase in a column of blocks.
         */
        private int top(int column) {
            final double distance = (slide.goal() - (column + 0.5)) * slide.direction();
            final double part = Math.clamp(distance / startDistance, 0.0, 1.0);
            return groundTop + (int) Math.floor(startHeight * part + 0.001);
        }
    }

    private static final Map<UUID, State> sliding = new HashMap<>();

    private PlayerSlider() {
    }

    static boolean isSliding(Player player) {
        return sliding.containsKey(player.getUniqueId());
    }

    /**
     * Starts sliding a player standing on the block, if it is tilted enough.
     *
     * @return True if the player is sliding.
     */
    static boolean start(Player player, AnimatedBlockListener block) {
        if (isSliding(player)) return true;
        if (!canSlide(player)) return false;
        final EntityCarrier.Slide slide = block.slide(player);
        if (slide == null) return false;
        final State state = new State(slide, player.getLocation());
        if (state.remaining(player.getLocation()) <= 0.0) return false;
        sliding.put(player.getUniqueId(), state);
        AnimatedBlockListener.debug("slide player=" + player.getName() + " start=" + player.getLocation().toVector());
        return true;
    }

    private static boolean canSlide(Player player) {
        return player.isOnline() && !player.isDead() && !player.isFlying() && !player.isGliding()
                && !player.isInsideVehicle() && player.getGameMode() != GameMode.SPECTATOR;
    }

    /**
     * Adds the staircase of every sliding player to the barriers, and takes out the ones that would block their way.
     */
    static void prepare(Set<BarrierColliders.Cell> cells, List<AnimatedBlockListener> blocks) {
        sliding.entrySet().removeIf(entry -> {
            final Player player = Bukkit.getPlayer(entry.getKey());
            return player == null || !canSlide(player) || !isBeside(player, entry.getValue(), blocks);
        });
        // Clearing comes last, so that one player's staircase does not end up inside another player.
        sliding.forEach((id, state) -> forEachColumn(Bukkit.getPlayer(id), state, (world, x, z, top) ->
                cells.add(new BarrierColliders.Cell(world, x, top - 1, z))));
        sliding.forEach((id, state) -> {
            final Player player = Bukkit.getPlayer(id);
            final double head = player.getLocation().getY() + BODY_HEIGHT;
            forEachColumn(player, state, (world, x, z, top) -> {
                for (int y = top; y < head; y++)
                    cells.remove(new BarrierColliders.Cell(world, x, y, z));
            });
        });
    }

    /**
     * @return Whether the player is still between the sides of the structure, rather than having walked off one.
     */
    private static boolean isBeside(Player player, State state, List<AnimatedBlockListener> blocks) {
        final Location location = player.getLocation();
        final double across = state.slide.alongX() ? location.getZ() : location.getX();
        for (AnimatedBlockListener block : blocks)
        {
            final BarrierColliders.Cell cell = block.lastCell;
            if (cell == null || !cell.world().equals(player.getWorld().getName())) continue;
            final int side = state.slide.alongX() ? cell.z() : cell.x();
            if (Math.abs(across - (side + 0.5)) < 0.5 + HALF_WIDTH) return true;
        }
        return false;
    }

    private interface ColumnAction {
        void accept(String world, int x, int z, int top);
    }

    private static void forEachColumn(Player player, State state, ColumnAction action) {
        final Location location = player.getLocation();
        final String world = player.getWorld().getName();
        final boolean alongX = state.slide.alongX();
        final double along = alongX ? location.getX() : location.getZ();
        final double across = alongX ? location.getZ() : location.getX();
        final double direction = state.slide.direction();
        final double behind = along - direction * (HALF_WIDTH + 0.01);
        final double ahead = along + direction * Math.min(LOOKAHEAD, Math.max(0.0, state.remaining(location)));
        final int from = (int) Math.floor(Math.min(behind, ahead));
        final int to = (int) Math.floor(Math.max(behind, ahead));
        final int left = (int) Math.floor(across - HALF_WIDTH - 0.01);
        final int right = (int) Math.floor(across + HALF_WIDTH + 0.01);
        for (int column = from; column <= to; column++)
            for (int side = left; side <= right; side++)
                action.accept(world, alongX ? column : side, alongX ? side : column, state.top(column));
    }

    /**
     * Pushes a sliding player one step further.
     *
     * @param last Where the player was on the previous tick, or null.
     */
    static void push(Player player, Location last) {
        final State state = sliding.get(player.getUniqueId());
        if (state == null) return;
        final Location location = player.getLocation();
        final double remaining = state.remaining(location);

        // The server does not know a player's velocity, so estimate the parts that should be kept.
        double fall = 0.0;
        double sideways = 0.0;
        if (last != null && last.getWorld().equals(location.getWorld()))
        {
            final double dy = location.getY() - last.getY();
            if (!player.isOnGround()) fall = Math.clamp((dy - 0.08) * 0.98, -1.0, 0.4);
            final double moved = state.slide.alongX()
                    ? location.getZ() - last.getZ()
                    : location.getX() - last.getX();
            sideways = Math.clamp(moved * 0.5, -0.2, 0.2);
        }

        player.setFallDistance(0);
        if (remaining <= 0.0)
        {
            sliding.remove(player.getUniqueId());
            player.setVelocity(new Vector(0.0, fall, 0.0));
            AnimatedBlockListener.debug("slide player=" + player.getName() + " arrived=" + location.toVector());
            return;
        }
        final double step = Math.min(state.speed, remaining + 0.05) * state.slide.direction();
        state.speed = Math.min(MAX_SPEED, state.speed + ACCELERATION);
        player.setVelocity(state.slide.alongX()
                ? new Vector(step, fall, sideways)
                : new Vector(sideways, fall, step));
    }

    /**
     * Puts anyone still sliding onto the ground, for when the structure stops moving and its barriers disappear.
     */
    static void finish() {
        sliding.forEach((id, state) -> {
            final Player player = Bukkit.getPlayer(id);
            if (player == null || !canSlide(player)) return;
            final Location location = player.getLocation();
            final double distance = state.remaining(location) * state.slide.direction();
            if (state.remaining(location) <= 0.0) return;
            final double dx = state.slide.alongX() ? distance : 0.0;
            final double dz = state.slide.alongX() ? 0.0 : distance;
            final Location goal = location.clone().add(dx, 0.0, dz);
            goal.setY(state.slide.groundY());
            // Leave the player alone if something is built there.
            if (!goal.getBlock().isPassable() || !goal.clone().add(0.0, 1.0, 0.0).getBlock().isPassable()) return;
            PlayerNudge.move(player, dx, goal.getY(), dz);
            player.setFallDistance(0);
        });
        sliding.clear();
    }
}
