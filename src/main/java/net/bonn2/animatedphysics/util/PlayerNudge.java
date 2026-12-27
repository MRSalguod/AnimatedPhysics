package net.bonn2.animatedphysics.util;

import io.papermc.paper.entity.TeleportFlag;
import net.bonn2.animatedphysics.AnimatedPhysics;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Level;

/**
 * Moves a player a short distance without touching their view direction or horizontal momentum.
 * <p>
 * Up to Minecraft 1.21.1, Paper's relative teleport flags do this. Later versions no longer send a relative rotation, so
 * every API teleport snaps the camera back to the last rotation the server saw. There, this uses the server's own
 * relative teleport through reflection instead.
 */
public final class PlayerNudge {

    private static Constructor<?> positionConstructor;
    private static Constructor<?> vectorConstructor;
    private static Set<Object> relatives;
    private static boolean available;

    static {
        try {
            final Class<?> vector = Class.forName("net.minecraft.world.phys.Vec3");
            vectorConstructor = vector.getConstructor(double.class, double.class, double.class);
            positionConstructor = Class.forName("net.minecraft.world.entity.PositionMoveRotation")
                    .getConstructor(vector, vector, float.class, float.class);
            final Class<?> relative = Class.forName("net.minecraft.world.entity.Relative");
            relatives = new HashSet<>();
            for (String name : new String[]{"X", "Z", "Y_ROT", "X_ROT", "DELTA_X", "DELTA_Z"})
                relatives.add(relative.getField(name).get(null));
            available = true;
        } catch (ClassNotFoundException e) {
            // Minecraft 1.21.1 or older, where the flags work.
        } catch (ReflectiveOperationException e) {
            AnimatedPhysics.plugin.getLogger().log(Level.WARNING,
                    "Smooth player movement is unavailable on this server version", e);
        }
    }

    private PlayerNudge() {
    }

    /**
     * @param player The player to move.
     * @param dx     The offset to apply on the x-axis.
     * @param y      The new absolute height.
     * @param dz     The offset to apply on the z-axis.
     */
    public static void move(Player player, double dx, double y, double dz) {
        if (available) {
            try {
                final Object handle = player.getClass().getMethod("getHandle").invoke(player);
                final Object connection = handle.getClass().getField("connection").get(handle);
                final Object position = positionConstructor.newInstance(
                        vectorConstructor.newInstance(dx, y, dz),
                        vectorConstructor.newInstance(0.0, 0.0, 0.0),
                        0.0f, 0.0f);
                final Method teleport = connection.getClass().getMethod("teleport",
                        position.getClass(), Set.class, PlayerTeleportEvent.TeleportCause.class);
                teleport.invoke(connection, position, relatives, PlayerTeleportEvent.TeleportCause.PLUGIN);
                return;
            } catch (ReflectiveOperationException e) {
                available = false;
                AnimatedPhysics.plugin.getLogger().log(Level.WARNING,
                        "Smooth player movement failed, falling back to normal teleports", e);
            }
        }
        final Location location = player.getLocation();
        player.teleport(location.add(dx, y - location.getY(), dz), PlayerTeleportEvent.TeleportCause.PLUGIN,
                TeleportFlag.Relative.X, TeleportFlag.Relative.Z,
                TeleportFlag.Relative.YAW, TeleportFlag.Relative.PITCH,
                TeleportFlag.EntityState.RETAIN_PASSENGERS, TeleportFlag.EntityState.RETAIN_OPEN_INVENTORY);
    }
}
