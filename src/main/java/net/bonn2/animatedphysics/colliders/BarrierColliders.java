package net.bonn2.animatedphysics.colliders;

import net.bonn2.animatedphysics.AnimatedPhysics;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.logging.Level;

/**
 * Keeps track of the invisible barrier blocks placed under moving structures. Barriers are only placed in air, and only
 * removed while they are still barriers. Their positions are saved to disk so that barriers left behind by a crash can
 * be removed on the next start. Only use from the main thread.
 */
public final class BarrierColliders {

    public record Cell(String world, int x, int y, int z) {
    }

    private static final Set<Cell> placed = new HashSet<>();

    private BarrierColliders() {
    }

    public static Set<Cell> placed() {
        return placed;
    }

    /**
     * Places and removes barriers so that exactly the wanted cells are filled, where they are free.
     */
    public static void update(Set<Cell> wanted) {
        boolean changed = false;
        for (Iterator<Cell> iterator = placed.iterator(); iterator.hasNext(); )
        {
            final Cell cell = iterator.next();
            if (wanted.contains(cell)) continue;
            clear(cell);
            iterator.remove();
            changed = true;
        }
        for (Cell cell : wanted)
            changed |= set(cell);
        if (changed) save();
    }

    public static void place(Cell cell) {
        if (set(cell)) save();
    }

    public static void removeAll() {
        update(Set.of());
    }

    /**
     * Removes barriers recorded by a previous run that did not shut down cleanly.
     */
    public static void removeLeftovers() {
        final File file = file();
        if (!file.exists()) return;
        try {
            for (String line : Files.readAllLines(file.toPath()))
            {
                final String[] parts = line.split(";");
                if (parts.length != 4) continue;
                placed.add(new Cell(parts[0],
                        Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3])));
            }
        } catch (IOException | NumberFormatException e) {
            AnimatedPhysics.plugin.getLogger().log(Level.WARNING, "Failed to read " + file, e);
        }
        // Cells in worlds that are not loaded yet are kept for a later start.
        placed.removeIf(cell -> {
            if (Bukkit.getWorld(cell.world()) == null) return false;
            clear(cell);
            return true;
        });
        save();
    }

    private static boolean set(Cell cell) {
        final World world = Bukkit.getWorld(cell.world());
        if (world == null) return false;
        final Block block = world.getBlockAt(cell.x(), cell.y(), cell.z());
        if (!block.getType().isAir()) return false;
        // Also restores a barrier that was cleared by something else, such as a later pass removing the original blocks.
        block.setType(Material.BARRIER, false);
        final boolean added = placed.add(cell);
        if (!added && AnimatedPhysics.isDebugLogging())
            Bukkit.getLogger().info("[AnimatedPhysics/debug] tick=" + Bukkit.getCurrentTick() + " restored " + cell);
        return added;
    }

    private static void clear(Cell cell) {
        final World world = Bukkit.getWorld(cell.world());
        if (world == null) return;
        final Block block = world.getBlockAt(cell.x(), cell.y(), cell.z());
        if (block.getType() == Material.BARRIER)
            block.setType(Material.AIR, false);
    }

    private static File file() {
        return new File(AnimatedPhysics.plugin.getDataFolder(), "active-barriers.txt");
    }

    private static void save() {
        final StringBuilder lines = new StringBuilder();
        for (Cell cell : placed)
            lines.append(cell.world()).append(';').append(cell.x()).append(';')
                    .append(cell.y()).append(';').append(cell.z()).append('\n');
        try {
            Files.writeString(file().toPath(), lines);
        } catch (IOException e) {
            AnimatedPhysics.plugin.getLogger().log(Level.WARNING, "Failed to save barrier positions", e);
        }
    }
}
