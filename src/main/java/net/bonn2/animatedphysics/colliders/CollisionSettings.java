package net.bonn2.animatedphysics.colliders;

import net.bonn2.animatedphysics.AnimatedPhysics;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.logging.Level;

/**
 * The collision mode chosen for individual structures, saved in structure-modes.yml by structure id. Structures without
 * a choice use the {@code collision-mode} from config.yml. Only use from the main thread.
 */
public final class CollisionSettings {

    private static YamlConfiguration modes;

    private CollisionSettings() {
    }

    public static CollisionMode get(long structure) {
        return CollisionMode.parse(modes().getString(Long.toString(structure)), AnimatedPhysics.defaultMode());
    }

    public static void set(long structure, CollisionMode mode) {
        modes().set(Long.toString(structure), mode.name().toLowerCase(java.util.Locale.ROOT));
        try {
            modes().save(file());
        } catch (IOException e) {
            AnimatedPhysics.plugin.getLogger().log(Level.WARNING, "Failed to save " + file(), e);
        }
    }

    private static YamlConfiguration modes() {
        if (modes == null) modes = YamlConfiguration.loadConfiguration(file());
        return modes;
    }

    private static File file() {
        return new File(AnimatedPhysics.plugin.getDataFolder(), "structure-modes.yml");
    }
}
