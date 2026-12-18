package dev.avery.acheckin.listener;

import dev.avery.acheckin.checkin.CheckInManager;
import dev.avery.acheckin.checkin.HolidayEvent;
import dev.avery.acheckin.checkin.HolidayManager;
import dev.avery.acheckin.checkin.MakeupCardService;
import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.PackManager;
import dev.avery.acheckin.pack.PackMode;
import dev.avery.acheckin.pack.PackPreviewHolder;
import dev.avery.acheckin.pack.RandomPack;
import dev.avery.acheckin.storage.DatabaseManager;
import dev.avery.acheckin.updater.GitHubUpdater;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public class PlayerListener implements Listener {
    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final DatabaseManager databaseManager;
    private final CheckInManager checkInManager;
    private final PackManager packManager;
    private final HolidayManager holidayManager;
    private final GitHubUpdater updater;
    private MakeupCardService makeupCardService;
    private volatile Consumer<Player> calendarOpener;

    public void setMakeupCardService(MakeupCardService makeupCardService) {
        this.makeupCardService = makeupCardService;
    }

    public void setCalendarOpener(Consumer<Player> calendarOpener) {
        this.calendarOpener = calendarOpener;
    }

    public PlayerListener(JavaPlugin plugin, ConfigManager configManager, MessageManager messageManager,
                          DatabaseManager databaseManager, CheckInManager checkInManager,
                          PackManager packManager, GitHubUpdater updater) {
        this(plugin, configManager, messageManager, databaseManager, checkInManager, packManager, null, updater);
    }

    public PlayerListener(JavaPlugin plugin, ConfigManager configManager, MessageManager messageManager,
                          DatabaseManager databaseManager, CheckInManager checkInManager,
                          PackManager packManager, HolidayManager holidayManager, GitHubUpdater updater) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.databaseManager = databaseManager;
        this.checkInManager = checkInManager;
        this.packManager = packManager;
        this.holidayManager = holidayManager;
        this.updater = updater;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        databaseManager.loadPlayer(player.getUniqueId(), player.getName())
                .thenAccept(checkInManager::updateCache);

        if (makeupCardService != null && "SYSTEM".equals(configManager.getMakeupStorageMode())) {
            player.getScheduler().runDelayed(plugin, t -> {
                if (player.isOnline()) {
                    absorbMakeupCardsIfSystemMode(player);
                }
            }, null, 5L);
        }

        if (configManager.isCheckInEnabled()
                && configManager.isJoinNotifyEnabled()
                && player.hasPermission("acheckin.use")) {
            Bukkit.getGlobalRegionScheduler().runDelayed(plugin, delayTask -> {
                if (!player.isOnline() || !plugin.isEnabled()) {
                    return;
                }
                databaseManager.loadPlayer(player.getUniqueId(), player.getName())
                        .thenAccept(data -> {
                            if (!plugin.isEnabled()) return;
                            Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                                if (!player.isOnline()) return;
                                // 延遲結束後於主執行緒重新判定，確保斷線回滾後重登仍能收到提醒，且已簽到者不會誤收
                                if (!checkInManager.canCheckIn(data, System.currentTimeMillis())) {
                                    return;
                                }
                                messageManager.send(player, "checkin.join-reminder");
                                if (configManager.getConfig().getBoolean("check-in.join-notify.title", true)) {
                                    checkInManager.showTodayCheckInTitle(player, resolveTodayHolidayDisplayName());
                                }
                            });
                        })
                        .exceptionally(ex -> {
                            plugin.getLogger().warning("Failed to load check-in status on join for " + player.getName() + ": " + ex.getMessage());
                            return null;
                        });
            }, configManager.getJoinNotifyDelayTicks());
        }

        if (player.hasPermission("acheckin.admin")
                && configManager.getConfig().getBoolean("updater.enabled", true)
                && configManager.getConfig().getBoolean("updater.notify-admin-on-join", true)) {
            updater.fetchRelease(null).thenAccept(info -> {
                if (!plugin.isEnabled()) return;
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
            }).exceptionally(ex -> {
                plugin.getLogger().warning("Failed to check GitHub updates on join: " + ex.getMessage());
                return null;
            });
        }

        if (player.hasPermission("acheckin.admin")
                && configManager.isAshopMissingNotifyEnabled()
                && Bukkit.getPluginManager().getPlugin("ashop") == null) {
            Bukkit.getGlobalRegionScheduler().runDelayed(plugin, task -> {
                if (player.isOnline() && plugin.isEnabled()) {
                    messageManager.sendNoPrefix(player, "integration.ashop-missing-join", Map.of());
                }
            }, 60L);
        }
    }

    private String resolveTodayHolidayDisplayName() {
        if (holidayManager == null) {
            return null;
        }
        List<HolidayEvent> active = holidayManager.getActiveHolidays(checkInManager.getCurrentUtcDate());
        if (active.isEmpty()) {
            return null;
        }
        if (active.size() == 1) {
            return active.get(0).displayName();
        }
        return active.stream()
                .map(HolidayEvent::displayName)
                .collect(Collectors.joining("<gray>、</gray>"));
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        checkInManager.invalidateCache(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onGiftBoxInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = event.getItem();
        if (makeupCardService != null && makeupCardService.isMakeupCard(item)) {
            handleMakeupCardInteract(event, item);
            return;
        }
        if (!packManager.isGiftBox(item)) return;

        // 無論主手或副手，先取消互動/方塊放置，避免副手放置導致禮物盒遺失 PDC 標籤
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (event.getHand() != EquipmentSlot.HAND) {
            if (!packManager.isGiftBox(player.getInventory().getItemInMainHand())) {
                messageManager.send(player, "giftbox.main-hand-only");
            }
            return;
        }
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
            // Shift + 右鍵：不經預覽介面直接消耗並快速開啟禮包（適用 RANDOM 與 ALL 模式，無動畫）
            consumeAndOpenGiftBox(player, item, packId, false, false);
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
            consumeAndOpenGiftBox(player, targetBox, holder.getPackId(), true, true);
        }
    }

    /**
     * 驗證禮包有效性後消耗 1 個禮物盒並發放獎勵（預覽點擊可播放抽獎動畫，Shift+右鍵維持快速開啟）。
     *
     * @param closeInventory 執行前是否先關閉玩家目前開啟的預覽介面
     * @param animated       是否播放 6x9 抽獎動畫
     */
    private void consumeAndOpenGiftBox(
            Player player,
            ItemStack targetBox,
            String packId,
            boolean closeInventory,
            boolean animated
    ) {
        RandomPack pack = packManager.getPack(packId);
        if (pack == null) {
            messageManager.send(player, "pack.not-found", Map.of("%pack%", packId != null ? packId : ""));
            if (closeInventory) {
                player.closeInventory();
            }
            return;
        }
        if (pack.entries().isEmpty() || (pack.mode() == PackMode.RANDOM && pack.totalWeight() <= 0)) {
            messageManager.send(
                    player,
                    "pack.empty",
                    Map.of(),
                    Map.of("%pack%", MiniMessage.miniMessage().deserialize(pack.displayName()))
            );
            if (closeInventory) {
                player.closeInventory();
            }
            return;
        }
        if (animated && packManager.isDrawAnimationActive(player.getUniqueId())) {
            if (closeInventory) {
                player.closeInventory();
            }
            return;
        }
        targetBox.setAmount(targetBox.getAmount() - 1);
        if (closeInventory) {
            player.closeInventory();
        }
        if (animated) {
            packManager.openPackAnimated(player, packId, true, 0, 0);
        } else {
            packManager.openPackDirect(player, packId, true);
        }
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

    private void handleMakeupCardInteract(PlayerInteractEvent event, ItemStack item) {
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!player.hasPermission("acheckin.use")) {
            messageManager.send(player, "admin.no-permission");
            return;
        }
        if (!configManager.isMakeupEnabled()) {
            messageManager.send(player, "makeup.disabled");
            return;
        }
        String storageMode = configManager.getMakeupStorageMode();
        if (player.isSneaking() || "SYSTEM".equals(storageMode)) {
            if ("ITEM".equals(storageMode)) {
                messageManager.send(player, "makeup.deposit-disabled-item-mode");
                return;
            }
            int handAmount = item.getAmount();
            if (handAmount <= 0) return;
            player.getInventory().setItemInMainHand(null);
            makeupCardService.adjustSystemCards(player.getUniqueId(), player.getName(), handAmount)
                    .whenComplete((newBal, ex) -> {
                        if (!plugin.isEnabled()) return;
                        player.getScheduler().run(plugin, t -> {
                            if (!player.isOnline()) return;
                            if (ex != null) {
                                makeupCardService.givePhysicalCards(player, handAmount);
                                messageManager.send(player, "shop.db-error");
                                return;
                            }
                            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
                            messageManager.send(player, "makeup.deposit-success", Map.of(
                                    "%amount%", String.valueOf(handAmount),
                                    "%balance%", String.valueOf(newBal)
                            ));
                        }, null);
                    });
            return;
        }
        Consumer<Player> opener = this.calendarOpener;
        if (opener != null) {
            opener.accept(player);
        }
    }

    @EventHandler
    public void onPlayerPickupMakeupCard(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (makeupCardService == null || !"SYSTEM".equals(configManager.getMakeupStorageMode())) return;
        if (!makeupCardService.isMakeupCard(event.getItem().getItemStack())) return;
        player.getScheduler().runDelayed(plugin, t -> {
            if (player.isOnline()) {
                absorbMakeupCardsIfSystemMode(player);
            }
        }, null, 1L);
    }

    private void absorbMakeupCardsIfSystemMode(Player player) {
        if (makeupCardService == null || !"SYSTEM".equals(configManager.getMakeupStorageMode())) return;
        int count = makeupCardService.countInventoryCards(player);
        if (count <= 0) return;
        makeupCardService.depositInventoryCards(player, count).thenAccept(deposited -> {
            if (deposited > 0 && plugin.isEnabled()) {
                player.getScheduler().run(plugin, t -> {
                    if (player.isOnline()) {
                        messageManager.send(player, "makeup.auto-absorbed", Map.of("%amount%", String.valueOf(deposited)));
                    }
                }, null);
            }
        });
    }

    @EventHandler
    public void onGiftBoxDespawn(ItemDespawnEvent event) {
        if (configManager.isGiftBoxPreventDespawn() && packManager.isGiftBox(event.getEntity().getItemStack())) {
            event.setCancelled(true);
        }
    }
}
