package dev.avery.acheckin.listener;

import dev.avery.acheckin.checkin.CheckInManager;
import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.PackManager;
import dev.avery.acheckin.pack.PackMode;
import dev.avery.acheckin.pack.PackPreviewHolder;
import dev.avery.acheckin.pack.RandomPack;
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
import org.bukkit.event.inventory.InventoryDragEvent;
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
            }).exceptionally(ex -> null);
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
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = event.getItem();
        if (!packManager.isGiftBox(item)) return;

        // 無論主手或副手，先取消互動/方塊放置，避免副手放置導致禮物盒遺失 PDC 標籤
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;

        Player player = event.getPlayer();
        if (!player.hasPermission("acheckin.use")) {
            messageManager.send(player, "admin.no-permission");
            return;
        }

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
        String boxUuid = packManager.getGiftBoxUuid(item);
        if (player.isSneaking()) {
            // Shift + 右鍵：不經預覽介面直接消耗並快速開啟禮包（適用 RANDOM 與 ALL 模式）
            consumeAndOpenGiftBox(player, item, packId, false);
            return;
        }
        packManager.openPreview(player, packId, boxUuid);
    }

    @EventHandler
    public void onPreviewInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof PackPreviewHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;

        int rawSlot = event.getRawSlot();
        if (rawSlot == holder.getCloseSlot()) {
            player.closeInventory();
            return;
        }

        if (holder.getOpenSlot() >= 0 && rawSlot == holder.getOpenSlot()) {
            if (!player.hasPermission("acheckin.use")) {
                messageManager.send(player, "admin.no-permission");
                player.closeInventory();
                return;
            }
            if (!configManager.isGiftBoxEnabled()) {
                messageManager.send(player, "giftbox.disabled");
                player.closeInventory();
                return;
            }
            ItemStack targetBox = findGiftBoxByUuid(player, holder.getBoxUuid());
            if (targetBox == null) {
                player.closeInventory();
                return;
            }
            if (packManager.isGiftBoxExpired(targetBox)) {
                targetBox.setAmount(targetBox.getAmount() - 1);
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 1.0f);
                messageManager.send(player, "giftbox.expired");
                player.closeInventory();
                return;
            }
            consumeAndOpenGiftBox(player, targetBox, holder.getPackId(), true);
        }
    }

    /**
     * 驗證禮包有效性後消耗 1 個禮物盒並直接發放獎勵。
     *
     * @param closeInventory 執行前是否先關閉玩家目前開啟的預覽介面
     */
    private void consumeAndOpenGiftBox(Player player, ItemStack targetBox, String packId, boolean closeInventory) {
        RandomPack pack = packManager.getPack(packId);
        if (pack == null || pack.entries().isEmpty()
                || (pack.mode() == PackMode.RANDOM && pack.totalWeight() <= 0)) {
            messageManager.send(player, "pack.not-found", Map.of("%pack%", packId));
            if (closeInventory) {
                player.closeInventory();
            }
            return;
        }
        targetBox.setAmount(targetBox.getAmount() - 1);
        if (closeInventory) {
            player.closeInventory();
        }
        packManager.openPackDirect(player, packId, true);
    }

    @EventHandler
    public void onPreviewInventoryDrag(InventoryDragEvent event) {
        if (!(event.getInventory().getHolder() instanceof PackPreviewHolder)) return;
        int topSize = event.getInventory().getSize();
        for (int slot : event.getRawSlots()) {
            if (slot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    private ItemStack findGiftBoxByUuid(Player player, String boxUuid) {
        if (boxUuid == null || boxUuid.isBlank()) return null;
        ItemStack mainHand = player.getInventory().getItemInMainHand();
        if (packManager.isGiftBox(mainHand) && boxUuid.equals(packManager.getGiftBoxUuid(mainHand))) {
            return mainHand;
        }
        for (ItemStack item : player.getInventory().getContents()) {
            if (packManager.isGiftBox(item) && boxUuid.equals(packManager.getGiftBoxUuid(item))) {
                return item;
            }
        }
        return null;
    }

    @EventHandler
    public void onGiftBoxDespawn(ItemDespawnEvent event) {
        if (configManager.isGiftBoxPreventDespawn() && packManager.isGiftBox(event.getEntity().getItemStack())) {
            event.setCancelled(true);
        }
    }
}
