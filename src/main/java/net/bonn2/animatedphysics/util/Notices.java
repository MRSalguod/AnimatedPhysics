package net.bonn2.animatedphysics.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

/**
 * Messages for the people who run the server, each shown once: that a new version is out, and, after a first install,
 * that usage statistics are on.
 * <p>
 * What was already shown is saved in notices.yml, so a restart does not repeat it. Except for the constructor's caller
 * and the version lookup itself, everything here runs on the main thread.
 */
public final class Notices implements Listener {

    private static final long TICKS_PER_HOUR = 20L * 60 * 60;

    /**
     * Joining prints other messages too, so wait a moment to end up below them.
     */
    private static final long JOIN_DELAY_TICKS = 40;

    private static final String BSTATS_PENDING = "bstats-notice-pending";
    private static final String UPDATE_VERSION = "update.version";
    private static final String UPDATE_TOLD = "update.told-operators";

    private final JavaPlugin plugin;
    private final boolean updateChecker;
    private final File file;
    private final YamlConfiguration shown;

    /**
     * The newer version found since the server started, or null.
     */
    private String newVersion;
    private boolean checkFailed;

    /**
     * @param updateChecker Whether to look for new versions.
     */
    public Notices(@NotNull JavaPlugin plugin, boolean updateChecker) {
        this.plugin = plugin;
        this.updateChecker = updateChecker;
        file = new File(plugin.getDataFolder(), "notices.yml");
        shown = YamlConfiguration.loadConfiguration(file);
    }

    /**
     * @param firstInstall Whether the plugin had no settings before this start.
     * @param bstatsOn     Whether usage statistics are being sent.
     */
    public void start(boolean firstInstall, boolean bstatsOn) {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);

        if (firstInstall && bstatsOn) {
            plugin.getLogger().info(bstatsText());
            shown.set(BSTATS_PENDING, true); // Until an operator has seen it in chat
            save();
        } else if (!bstatsOn && shown.contains(BSTATS_PENDING)) {
            shown.set(BSTATS_PENDING, null);
            save();
        }
        plugin.getServer().getOnlinePlayers().forEach(this::tell);

        if (!updateChecker) return;
        // At startup, then twice a day for servers that rarely restart
        plugin.getServer().getScheduler().runTaskTimerAsynchronously(plugin, this::check, 0, 12 * TICKS_PER_HOUR);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!player.isOp()) return;
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> tell(player), JOIN_DELAY_TICKS);
    }

    private void check() {
        try {
            String latest = HangarVersions.latestRelease();
            if (!HangarVersions.isNewer(latest, currentVersion())) return;
            if (plugin.isEnabled())
                plugin.getServer().getScheduler().runTask(plugin, () -> announce(latest));
        } catch (IOException | RuntimeException e) {
            if (!checkFailed) plugin.getLogger().warning("Could not check for updates: " + e);
            checkFailed = true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void announce(String latest) {
        newVersion = latest;
        if (!latest.equals(shown.getString(UPDATE_VERSION))) {
            plugin.getLogger().warning(updateText() + " Download: " + HangarVersions.page(latest));
            shown.set(UPDATE_VERSION, latest);
            shown.set(UPDATE_TOLD, new ArrayList<String>());
            save();
        }
        plugin.getServer().getOnlinePlayers().forEach(this::tell);
    }

    /**
     * Sends an operator the messages they have not had yet.
     */
    private void tell(Player player) {
        if (!player.isOp() || !player.isOnline()) return;

        if (shown.getBoolean(BSTATS_PENDING)) {
            player.sendMessage(prefix().append(Component.text(bstatsText(), NamedTextColor.GRAY)));
            shown.set(BSTATS_PENDING, null);
            save();
        }

        List<String> told = shown.getStringList(UPDATE_TOLD);
        String id = player.getUniqueId().toString();
        if (newVersion == null || told.contains(id)) return;
        String page = HangarVersions.page(newVersion);
        player.sendMessage(prefix()
                .append(Component.text(updateText() + " ", NamedTextColor.YELLOW))
                .append(Component.text("[Open download page]", NamedTextColor.AQUA)
                        .clickEvent(ClickEvent.openUrl(page))
                        .hoverEvent(Component.text(page))));
        told.add(id);
        shown.set(UPDATE_TOLD, told);
        save();
    }

    private Component prefix() {
        return Component.text("[" + plugin.getName() + "] ", NamedTextColor.GOLD);
    }

    private String updateText() {
        return "Version " + newVersion + " is out. This server has " + currentVersion() + ".";
    }

    private String bstatsText() {
        String config = " in plugins/" + plugin.getDataFolder().getName() + "/config.yml and restart.";
        String text = updateChecker
                ? "Anonymous usage statistics (bStats) and the update checker are on. To turn them off, set"
                + " \"bstats: false\" or \"update-checker: false\"" + config
                : "Anonymous usage statistics (bStats) are on. To turn them off, set \"bstats: false\"" + config;
        return text + " This message is only shown once.";
    }

    @SuppressWarnings("deprecation") // Its replacement does not exist on every supported version
    private String currentVersion() {
        return plugin.getDescription().getVersion();
    }

    private void save() {
        try {
            shown.save(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to save " + file + ", so messages may be repeated", e);
        }
    }
}
