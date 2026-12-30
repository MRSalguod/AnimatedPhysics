package net.bonn2.animatedphysics;

import net.bonn2.animatedphysics.bstats.Metrics;
import net.bonn2.animatedphysics.colliders.BarrierColliders;
import net.bonn2.animatedphysics.colliders.CollisionMode;
import net.bonn2.animatedphysics.listeners.AnimatedBlockListener;
import net.bonn2.animatedphysics.listeners.AnimationListener;
import net.bonn2.animatedphysics.listeners.EntityDamageListener;
import net.bonn2.animatedphysics.listeners.LeftoverShulkerListener;
import net.bonn2.animatedphysics.listeners.MenuListener;
import net.bonn2.animatedphysics.util.Notices;
import nl.pim16aap2.animatedarchitecture.spigot.core.AnimatedArchitecturePlugin;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.logging.Level;

public final class AnimatedPhysics extends JavaPlugin {

    /**
     * The name of the original plugin, which this fork also used up to version 1.0.0.
     */
    private static final String OLD_NAME = "AnimatedPhysics";

    /**
     * This fork's own page: https://bstats.org/plugin/bukkit/AnimatedPhysics-Reborn/36306
     */
    private static final int BSTATS_ID = 36306;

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

        if (getServer().getPluginManager().getPlugin(OLD_NAME) != null) {
            getLogger().severe("The older " + OLD_NAME + " plugin is also installed. Remove its jar from the plugins"
                    + " folder and restart: only one of the two can run.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        moveOldSettings();

        boolean firstInstall = !new File(getDataFolder(), "config.yml").exists();
        saveDefaultConfig();
        addNewSettings();
        debugLogging = getConfig().getBoolean("debug-logging", false);
        if (debugLogging)
            getLogger().info("Debug logging is enabled (config.yml: debug-logging)");

        defaultMode = CollisionMode.parse(getConfig().getString("collision-mode"), CollisionMode.BARRIER);
        getLogger().info("Default collision mode: " + defaultMode.name().toLowerCase(java.util.Locale.ROOT));
        BarrierColliders.removeLeftovers();

        // Register Bukkit events
        getServer().getPluginManager().registerEvents(new EntityDamageListener(), this);
        getServer().getPluginManager().registerEvents(new LeftoverShulkerListener(), this);
        LeftoverShulkerListener.removeLoaded();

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
        boolean bstats = getConfig().getBoolean("bstats", true);
        if (bstats)
            new Metrics(this, BSTATS_ID);
        else
            getLogger().info("bStats is turned off (config.yml: bstats)");

        // Check for updates and tell the server's operators what they should know
        boolean updateChecker = getConfig().getBoolean("update-checker", true);
        if (!updateChecker)
            getLogger().info("The update checker is turned off (config.yml: update-checker)");
        new Notices(this, updateChecker).start(firstInstall, bstats && isBstatsOnForServer());
    }

    @Override
    public void onDisable() {
        // Plugin shutdown logic
        if (animatedArchitecturePlugin == null) return; // Never finished starting, so there is nothing to clean up
        while (AnimatedBlockListener.instances.size() > 0)
            AnimatedBlockListener.instances.get(0).removeNow();
        BarrierColliders.removeAll();
    }

    /**
     * Takes over the settings folder that version 1.0.0 and older saved under the old plugin name.
     */
    private void moveOldSettings() {
        File oldFolder = new File(getDataFolder().getParentFile(), OLD_NAME);
        if (!oldFolder.isDirectory() || getDataFolder().exists()) return;
        try {
            Files.move(oldFolder.toPath(), getDataFolder().toPath());
            getLogger().info("Moved settings from " + oldFolder + " to " + getDataFolder());
        } catch (IOException e) {
            getLogger().log(Level.WARNING, "Failed to move settings from " + oldFolder, e);
        }
    }

    /**
     * Adds settings that did not exist yet when an older version saved config.yml, so they can be found and changed.
     */
    private void addNewSettings() {
        addSetting("bstats", """

                # Send anonymous usage statistics to bStats (https://bstats.org), such as the number of servers and players.
                # Set to false to turn this off for this plugin only. Takes effect after a restart.
                bstats: true
                """);
        addSetting("update-checker", """

                # Check Hangar for new versions of this plugin at startup and every 12 hours. A new version is announced once in the
                # console and once to each operator in chat. Nothing is downloaded or installed.
                # Set to false to turn this off. Takes effect after a restart.
                update-checker: true
                """);
    }

    private void addSetting(String key, String text) {
        if (getConfig().contains(key, true)) return;
        try {
            Files.writeString(new File(getDataFolder(), "config.yml").toPath(), text, StandardOpenOption.APPEND);
        } catch (IOException e) {
            getLogger().log(Level.WARNING, "Failed to add the " + key + " setting to config.yml", e);
        }
    }

    /**
     * Whether the server's own bStats setting, which covers all plugins, allows statistics. {@link Metrics} creates the
     * file, so this is only meaningful after that has started.
     */
    private boolean isBstatsOnForServer() {
        File config = new File(getDataFolder().getParentFile(), "bStats/config.yml");
        return YamlConfiguration.loadConfiguration(config).getBoolean("enabled", true);
    }

    public AnimatedArchitecturePlugin getAnimatedArchitecturePlugin() {
        return animatedArchitecturePlugin;
    }
}
