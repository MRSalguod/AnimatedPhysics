package net.bonn2.animatedphysics;

import net.bonn2.animatedphysics.bstats.Metrics;
import net.bonn2.animatedphysics.colliders.BarrierColliders;
import net.bonn2.animatedphysics.colliders.CollisionMode;
import net.bonn2.animatedphysics.listeners.AnimatedBlockListener;
import net.bonn2.animatedphysics.listeners.AnimationListener;
import net.bonn2.animatedphysics.listeners.EntityDamageListener;
import net.bonn2.animatedphysics.listeners.MenuListener;
import net.bonn2.animatedphysics.util.ModrinthUpdateChecker;
import nl.pim16aap2.animatedarchitecture.spigot.core.AnimatedArchitecturePlugin;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

public final class AnimatedPhysics extends JavaPlugin {

    public static AnimatedPhysics plugin;

    private static volatile boolean debugLogging = false;

    private static CollisionMode defaultMode = CollisionMode.BARRIER;

    private AnimatedArchitecturePlugin animatedArchitecturePlugin;

    /**
     * The collision mode of structures that have none chosen in their menu. Set from the {@code collision-mode} key in
     * config.yml.
     */
    public static CollisionMode defaultMode() {
        return defaultMode;
    }

    /**
     * Whether extra diagnostics are written to the server log.
     * Set from the {@code debug-logging} key in config.yml, which defaults to false.
     *
     * @return True if debug logging is enabled.
     */
    public static boolean isDebugLogging() {
        return debugLogging;
    }

    @Override
    public void onEnable() {
        // Plugin startup logic
        plugin = this;

        saveDefaultConfig();
        debugLogging = getConfig().getBoolean("debug-logging", false);
        if (debugLogging)
            getLogger().info("Debug logging is enabled (config.yml: debug-logging)");

        defaultMode = CollisionMode.parse(getConfig().getString("collision-mode"), CollisionMode.BARRIER);
        getLogger().info("Default collision mode: " + defaultMode.name().toLowerCase(java.util.Locale.ROOT));
        BarrierColliders.removeLeftovers();

        // Register Bukkit events
        getServer().getPluginManager().registerEvents(new EntityDamageListener(), this);

        // Get animated architecture instance
        animatedArchitecturePlugin =
                (AnimatedArchitecturePlugin) Bukkit.getPluginManager().getPlugin("AnimatedArchitecture");
        if (animatedArchitecturePlugin == null) {
            getLogger().warning("Failed to get AnimatedArchitecture instance!");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        AnimatedBlockListener.registerFactory(
                getAnimatedArchitecturePlugin().getAnimatedArchitectureSpigotPlatform(this).get()
        );

        AnimationListener.registerFactory(
                getAnimatedArchitecturePlugin().getAnimatedArchitectureSpigotPlatform(this).get()
        );

        getServer().getPluginManager().registerEvents(
                new MenuListener(getAnimatedArchitecturePlugin().getAnimatedArchitectureSpigotPlatform(this).get()),
                this);

        // Start metrics
        new Metrics(this, 18565);

        // Check for updates
        ModrinthUpdateChecker.check(this);
    }

    @Override
    public void onDisable() {
        // Plugin shutdown logic
        while (AnimatedBlockListener.instances.size() > 0)
            AnimatedBlockListener.instances.get(0).removeNow();
        BarrierColliders.removeAll();
    }

    public AnimatedArchitecturePlugin getAnimatedArchitecturePlugin() {
        return animatedArchitecturePlugin;
    }
}
