package net.bonn2.animatedphysics.listeners;

import net.bonn2.animatedphysics.colliders.CollisionShulker;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.jetbrains.annotations.NotNull;

public class EntityDamageListener implements Listener {

    @EventHandler
    public void protectEntities(@NotNull EntityDamageEvent event) {
        if (CollisionShulker.isCollider(event.getEntity()))
            event.setCancelled(true);
    }
}
