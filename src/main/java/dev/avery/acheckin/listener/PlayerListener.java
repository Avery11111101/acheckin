package dev.avery.acheckin.listener;

import dev.avery.acheckin.checkin.CheckInManager;
import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.PackManager;
import dev.avery.acheckin.pack.PackPreviewHolder;
import dev.avery.acheckin.storage.DatabaseManager;
import dev.avery.acheckin.updater.GitHubUpdater;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;

public class PlayerListener implements Listener {
    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final DatabaseManager databaseManager;
    private final CheckInManager checkInManager;
    private final PackManager packManager;
    private final GitHubUpdater updater;

    public PlayerListener(JavaPlugin plugin, ConfigManager configManager, MessageManager messageManager,
                          DatabaseManager databaseManager, CheckInManager checkInManager,
                          PackManager packManager, GitHubUpdater updater) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.databaseManager = databaseManager;
        this.checkInManager = checkInManager;
        this.packManager = packManager;
        this.updater = updater;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        if (configManager.isCheckInEnabled() && configManager.isJoinNotifyEnabled()) {
            databaseManager.loadPlayer(player.getUniqueId(), player.getName()).thenAccept(data -> {
                if (checkInManager.canCheckIn(data, System.currentTimeMillis())) {
                    Bukkit.getGlobalRegionScheduler().runDelayed(plugin, task -> {
                        if (player.isOnline()) {
                            messageManager.send(player, "checkin.join-reminder");
                        }
                    }, configManager.getJoinNotifyDelayTicks());
                }
            });
        }

        if (player.hasPermission("acheckin.admin")
                && configManager.getConfig().getBoolean("updater.enabled", true)
                && configManager.getConfig().getBoolean("updater.notify-admin-on-join", true)) {
            updater.fetchRelease(null).thenAccept(info -> {
                if (updater.isNewer(info.tag())) {
                    Bukkit.getGlobalRegionScheduler().runDelayed(plugin, task -> {
                        if (player.isOnline()) {
                            messageManager.sendNoPrefix(player, "updater.available-notify", Map.of(
                                    "%latest%", info.tag(),
                                    "%current%", updater.getCurrentVersion()
                            ));
                        }
                    }, 40L);
                }
            }).exceptionally(ex -> null);
        }
    }

    @EventHandler
    public void onGiftBoxInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = event.getItem();
        if (!packManager.isGiftBox(item)) return;

        event.setCancelled(true);
        Player player = event.getPlayer();

        if (!configManager.isGiftBoxEnabled()) {
            messageManager.send(player, "giftbox.disabled");
            return;
        }

        if (packManager.isGiftBoxExpired(item)) {
            item.setAmount(item.getAmount() - 1);
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 1.0f);
            messageManager.send(player, "giftbox.expired");
            return;
        }

        String packId = packManager.getGiftBoxPackId(item);
        if (player.isSneaking()) {
            packManager.openPreview(player, packId);
        } else {
            item.setAmount(item.getAmount() - 1);
            packManager.openPackDirect(player, packId, true);
        }
    }

    @EventHandler
    public void onPreviewInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof PackPreviewHolder)) return;
        event.setCancelled(true);
        if (event.getRawSlot() == event.getInventory().getSize() - 5) {
            event.getWhoClicked().closeInventory();
        }
    }

    @EventHandler
    public void onGiftBoxDespawn(ItemDespawnEvent event) {
        if (configManager.isGiftBoxPreventDespawn() && packManager.isGiftBox(event.getEntity().getItemStack())) {
            event.setCancelled(true);
        }
    }
}
