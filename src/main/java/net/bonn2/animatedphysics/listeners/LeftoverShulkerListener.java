package net.bonn2.animatedphysics.listeners;

import net.bonn2.animatedphysics.AnimatedPhysics;
import net.bonn2.animatedphysics.colliders.CollisionShulker;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;

/**
 * Removes collision shulkers and their armor stands left in the world by a run that did not shut down cleanly. Entities
 * are only reachable while their chunk is loaded, so chunks that are not loaded at startup are cleaned when they load.
 */
public class LeftoverShulkerListener implements Listener {

    /**
     * Cleans the chunks that are already loaded.
     */
    public static void removeLoaded() {
        for (World world : Bukkit.getWorlds())
            remove(world, world.getEntities());
    }

    @EventHandler
    public void onEntitiesLoad(@NotNull EntitiesLoadEvent event) {
        remove(event.getWorld(), event.getEntities());
    }

    private static void remove(World world, Collection<? extends Entity> entities) {
        final int removed = CollisionShulker.removeLeftovers(entities);
        if (removed > 0)
            AnimatedPhysics.plugin.getLogger().info(
                    "Removed " + removed + " leftover collision entities in " + world.getName());
    }
}
