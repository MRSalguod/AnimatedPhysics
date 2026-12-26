package net.bonn2.animatedphysics.listeners;

import net.bonn2.animatedphysics.AnimatedPhysics;
import net.bonn2.animatedphysics.colliders.CollisionMode;
import net.bonn2.animatedphysics.colliders.CollisionSettings;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import nl.pim16aap2.animatedarchitecture.core.api.IAnimatedArchitecturePlatform;
import nl.pim16aap2.animatedarchitecture.core.structures.PermissionLevel;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Adds a collision mode button to the top right corner of AnimatedArchitecture's menu for a single structure. That menu
 * has no API for extra buttons, so it is recognized by its layout: a back arrow, a book in the middle of the top row,
 * and the structure's id at the end of its title.
 */
public class MenuListener implements Listener {

    private static final int BACK_SLOT = 0;
    private static final int HEADER_SLOT = 4;
    private static final int BUTTON_SLOT = 8;

    private static final Pattern UID = Pattern.compile("\\((\\d+)\\)\\s*$");

    private final IAnimatedArchitecturePlatform platform;

    public MenuListener(IAnimatedArchitecturePlatform platform) {
        this.platform = platform;
    }

    /**
     * @return The id of the structure whose menu this is, or -1 if it is some other inventory.
     */
    private static long structureOf(InventoryView view) {
        final Inventory inventory = view.getTopInventory();
        final InventoryHolder holder = inventory.getHolder();
        if (holder == null || !holder.getClass().getName().contains("inventorygui.InventoryGui")
                || inventory.getSize() <= BUTTON_SLOT
                || !is(inventory.getItem(BACK_SLOT), Material.ARROW)
                || !is(inventory.getItem(HEADER_SLOT), Material.BOOK))
            return -1;
        final Matcher matcher = UID.matcher(view.getTitle());
        return matcher.find() ? Long.parseLong(matcher.group(1)) : -1;
    }

    private static boolean is(ItemStack item, Material material) {
        return item != null && item.getType() == material;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player) showButtonLater(player);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        final long structure = structureOf(event.getView());
        if (structure < 0) return;
        // AnimatedArchitecture redraws its menu after some buttons are used, which removes ours.
        showButtonLater(player);
        if (event.getRawSlot() != BUTTON_SLOT) return;

        event.setCancelled(true);
        withPermission(player, structure, () -> {
            CollisionSettings.set(structure, CollisionSettings.get(structure).next());
            showButton(player, structure);
        });
    }

    private void showButtonLater(Player player) {
        Bukkit.getScheduler().runTask(AnimatedPhysics.plugin, () -> {
            final long structure = structureOf(player.getOpenInventory());
            if (structure >= 0) withPermission(player, structure, () -> showButton(player, structure));
        });
    }

    /**
     * Runs the action on the main thread if the player created the structure, is one of its admins, or is an operator.
     */
    private void withPermission(Player player, long structure, Runnable action) {
        if (player.isOp()) {
            action.run();
            return;
        }
        platform.getStructureRetrieverFactory().of(structure).getStructure().thenAccept(found -> {
            final boolean allowed = found.flatMap(value -> value.getOwner(player.getUniqueId()))
                    .map(owner -> owner.permission() == PermissionLevel.CREATOR
                            || owner.permission() == PermissionLevel.ADMIN)
                    .orElse(false);
            if (allowed) Bukkit.getScheduler().runTask(AnimatedPhysics.plugin, action);
        });
    }

    private static void showButton(Player player, long structure) {
        // The player may have moved on since this was scheduled.
        if (structureOf(player.getOpenInventory()) != structure) return;

        final CollisionMode mode = CollisionSettings.get(structure);
        final Material icon = switch (mode) {
            case BARRIER -> Material.BARRIER;
            case SHULKER -> Material.SHULKER_SHELL;
            case NONE -> Material.STRUCTURE_VOID;
        };
        final String name = switch (mode) {
            case BARRIER -> "Barrier";
            case SHULKER -> "Shulker";
            case NONE -> "No collision";
        };
        final String description = switch (mode) {
            case BARRIER -> "Steady footing, carries mobs and items.";
            case SHULKER -> "Smooth movement, may shake players.";
            case NONE -> "Everything passes through while it moves.";
        };

        final ItemStack item = new ItemStack(icon);
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(text("Collision: " + name, NamedTextColor.YELLOW));
        meta.lore(List.of(
                text(description, NamedTextColor.GRAY),
                text("Click to change. Applies to the next movement.", NamedTextColor.DARK_GRAY)));
        item.setItemMeta(meta);
        player.getOpenInventory().getTopInventory().setItem(BUTTON_SLOT, item);
    }

    private static Component text(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }
}
