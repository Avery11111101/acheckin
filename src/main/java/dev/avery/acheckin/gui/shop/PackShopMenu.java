package dev.avery.acheckin.gui.shop;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.economy.EconomyService;
import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.ItemSerializer;
import dev.avery.acheckin.pack.PackCostItem;
import dev.avery.acheckin.pack.PackManager;
import dev.avery.acheckin.pack.PackMode;
import dev.avery.acheckin.pack.PackPreviewHolder;
import dev.avery.acheckin.pack.RandomPack;
import dev.avery.acheckin.storage.DatabaseManager;
import dev.avery.acheckin.storage.PlayerCheckInData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 玩家禮包商店箱子介面（支援 Vault 金幣 / PlayerPoints 點數、限購檢查與進度顯示、兩段確認防誤觸與右鍵預覽）。
 */
public class PackShopMenu implements Listener {
    private static final int PAGE_SIZE = 45;
    private static final int SLOT_CONFIRM_TOGGLE = 51;
    private static final long CONFIRM_TIMEOUT_MILLIS = 5_000L;

    private record PendingConfirmation(String packId, long expiresAtMillis) {}

    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final PackManager packManager;
    private final EconomyService economyService;
    private final DatabaseManager databaseManager;
    private final PackConfirmMenu confirmMenu;
    private final Set<UUID> purchasingPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, PendingConfirmation> pendingConfirmations = new ConcurrentHashMap<>();

    public PackShopMenu(JavaPlugin plugin, ConfigManager configManager, MessageManager messageManager,
                        PackManager packManager, EconomyService economyService, DatabaseManager databaseManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.packManager = packManager;
        this.economyService = economyService;
        this.databaseManager = databaseManager;
        this.confirmMenu = new PackConfirmMenu(plugin, messageManager, packManager, economyService, databaseManager, this);
    }

    public PackConfirmMenu getConfirmMenu() {
        return confirmMenu;
    }

    public void open(Player player, int requestedPage) {
        open(player, requestedPage, null);
    }

    public void open(Player player, int requestedPage, Runnable onReturn) {
        List<RandomPack> shopPacks = getShopPacks();
        if (shopPacks.isEmpty()) {
            messageManager.send(player, "shop.empty");
            return;
        }

        int totalPages = Math.max(1, (shopPacks.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.max(0, Math.min(requestedPage, totalPages - 1));
        int start = page * PAGE_SIZE;
        int end = Math.min(start + PAGE_SIZE, shopPacks.size());
        List<RandomPack> pagePacks = new ArrayList<>(shopPacks.subList(start, end));

        UUID uuid = player.getUniqueId();
        String todayUtc = LocalDate.now(ZoneOffset.UTC).toString();
        CompletableFuture<PlayerCheckInData> playerDataFuture = databaseManager.loadPlayer(uuid, player.getName());
        CompletableFuture<String> confirmPrefFuture = databaseManager.getConfirmPreference(uuid);
        Map<String, CompletableFuture<int[]>> statFutures = new LinkedHashMap<>(pagePacks.size());
        for (RandomPack pack : pagePacks) {
            statFutures.put(pack.id(), databaseManager.getPackPurchaseStats(uuid, pack.id(), todayUtc));
        }

        List<CompletableFuture<?>> allFutures = new ArrayList<>(statFutures.values());
        allFutures.add(playerDataFuture);
        allFutures.add(confirmPrefFuture);
        CompletableFuture.allOf(allFutures.toArray(new CompletableFuture[0]))
                .whenComplete((ignored, ex) -> {
                    if (!plugin.isEnabled()) return;

                    PlayerCheckInData checkInData = PlayerCheckInData.empty(uuid, player.getName());
                    try {
                        PlayerCheckInData loaded = playerDataFuture.join();
                        if (loaded != null) {
                            checkInData = loaded;
                        }
                    } catch (Exception pEx) {
                        plugin.getLogger().warning("Failed to load player check-in data for shop (" + uuid + "): " + pEx.getMessage());
                    }

                    ConfirmPreference confirmPref = ConfirmPreference.FOLLOW_GLOBAL;
                    try {
                        confirmPref = ConfirmPreference.fromNullable(confirmPrefFuture.join());
                    } catch (Exception cEx) {
                        plugin.getLogger().warning("Failed to load confirm preference for shop (" + uuid + "): " + cEx.getMessage());
                    }

                    Map<String, int[]> statsMap = new HashMap<>(statFutures.size());
                    int failCount = 0;
                    for (Map.Entry<String, CompletableFuture<int[]>> entry : statFutures.entrySet()) {
                        try {
                            int[] stats = entry.getValue().join();
                            statsMap.put(entry.getKey(), stats != null ? stats : new int[]{0, 0});
                        } catch (Exception qEx) {
                            failCount++;
                            plugin.getLogger().warning("Failed to query pack purchase stats (" + entry.getKey() + ", " + uuid + "): " + qEx.getMessage());
                            statsMap.put(entry.getKey(), new int[]{0, 0});
                        }
                    }

                    if (failCount == statFutures.size()) {
                        runOnPlayer(player, () -> {
                            if (player.isOnline()) {
                                messageManager.send(player, "shop.db-error");
                            }
                        });
                        return;
                    }

                    PlayerCheckInData finalData = checkInData;
                    ConfirmPreference finalConfirmPref = confirmPref;
                    runOnPlayer(player, () -> {
                        if (!player.isOnline() || !plugin.isEnabled()) return;
                        openWithStats(player, page, totalPages, pagePacks, statsMap, finalData, onReturn, finalConfirmPref);
                    });
                });
    }

    private void openWithStats(Player player, int page, int totalPages, List<RandomPack> pagePacks,
                               Map<String, int[]> statsMap, PlayerCheckInData checkInData,
                               Runnable onReturn, ConfirmPreference confirmPref) {
        PackShopHolder holder = new PackShopHolder(page, totalPages, onReturn, confirmPref);
        Component title = messageManager.get("shop.title", Map.of());
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        long now = System.currentTimeMillis();
        PendingConfirmation pending = pendingConfirmations.get(player.getUniqueId());

        for (int i = 0; i < pagePacks.size() && i < PAGE_SIZE; i++) {
            RandomPack pack = pagePacks.get(i);
            int[] stats = statsMap.getOrDefault(pack.id(), new int[]{0, 0});
            int effectiveDailyLimit = pack.resolveEffectiveDailyLimit(checkInData);
            holder.setSlotPackId(i, pack.id());
            holder.setPackStats(pack.id(), stats);
            holder.setEffectiveDailyLimit(pack.id(), effectiveDailyLimit);
            boolean confirmPending = pending != null && pending.packId().equals(pack.id()) && now <= pending.expiresAtMillis();
            inv.setItem(i, buildShopIcon(pack, stats, effectiveDailyLimit, confirmPending));
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        boolean isZh = messageManager.isZh();
        Component pageLore = GuiUtils.MM.deserialize(
                isZh ? "<gray>頁數：<white>第 " + (page + 1) + " / " + totalPages + " 頁</white></gray>"
                        : "<gray>Page: <white>" + (page + 1) + " / " + totalPages + "</white></gray>"
        ).decoration(TextDecoration.ITALIC, false);

        if (page > 0) {
            inv.setItem(45, localizedButton(Material.ARROW, messageManager.get("shop.prev-page"), List.of(pageLore)));
        }
        inv.setItem(47, GuiUtils.button(
                Material.PAPER,
                isZh ? "<aqua>商店頁數：<white>第 " + (page + 1) + " / " + totalPages + " 頁</white></aqua>"
                        : "<aqua>Shop Page: <white>" + (page + 1) + " / " + totalPages + "</white></aqua>",
                List.of()
        ));
        if (onReturn != null) {
            inv.setItem(49, localizedButton(Material.OAK_DOOR, messageManager.get("shop.return-ashop"), List.of()));
        } else {
            inv.setItem(49, localizedButton(Material.BARRIER, messageManager.get("shop.close"), List.of()));
        }
        inv.setItem(SLOT_CONFIRM_TOGGLE, buildConfirmToggleButton(confirmPref));
        if (page + 1 < totalPages) {
            inv.setItem(53, localizedButton(Material.ARROW, messageManager.get("shop.next-page"), List.of(pageLore)));
        }

        player.openInventory(inv);
    }

    private ItemStack buildConfirmToggleButton(ConfirmPreference pref) {
        boolean globalDefault = configManager.isPackConfirmBeforeBuy();
        boolean effective = pref.isEffectiveEnabled(globalDefault);
        String prefKey = switch (pref) {
            case FOLLOW_GLOBAL -> "shop.confirm-pref-follow";
            case ENABLED -> "shop.confirm-pref-on";
            case DISABLED -> "shop.confirm-pref-off";
        };
        String effectiveKey = effective ? "admin-gui.enabled" : "admin-gui.disabled";
        String prefLabel = messageManager.getPlain(prefKey, Map.of());
        String effectiveLabel = messageManager.getPlain(effectiveKey, Map.of());
        return GuiUtils.langButton(
                messageManager,
                effective ? Material.LIME_DYE : Material.GRAY_DYE,
                "shop.confirm-toggle-name", Map.of(),
                "shop.confirm-toggle-lore", Map.of(
                        "%preference%", prefLabel,
                        "%effective%", effectiveLabel
                )
        );
    }

    private ItemStack localizedButton(Material mat, Component name, List<Component> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(name.decoration(TextDecoration.ITALIC, false));
            if (lore != null && !lore.isEmpty()) {
                meta.lore(lore);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack buildShopIcon(RandomPack pack, int[] stats, int effectiveDailyLimit, boolean confirmPending) {
        ItemStack icon = createAppearanceIcon(pack);
        icon.setAmount(1);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            boolean isZh = messageManager.isZh();
            int dailyUsed = stats != null && stats.length > 0 ? stats[0] : 0;
            int totalUsed = stats != null && stats.length > 1 ? stats[1] : 0;

            meta.displayName(GuiUtils.MM.deserialize(pack.displayName()).decoration(TextDecoration.ITALIC, false));
            List<Component> lore = new ArrayList<>();
            lore.add(messageManager.get("shop.lore-mode", Map.of("%mode%", pack.mode().getLabel(isZh)))
                    .decoration(TextDecoration.ITALIC, false));

            if (pack.price() > 0.0) {
                lore.add(messageManager.get("shop.lore-price", Map.of("%price%", economyService.formatPrice(pack.price(), pack.currency(), isZh)))
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(messageManager.get("shop.lore-currency", Map.of("%currency%", pack.currency().getLabel(isZh)))
                        .decoration(TextDecoration.ITALIC, false));
            } else if (!pack.costItems().isEmpty()) {
                lore.add(messageManager.get("shop.lore-price-item-only", Map.of())
                        .decoration(TextDecoration.ITALIC, false));
            }

            if (!pack.costItems().isEmpty()) {
                lore.add(messageManager.get("shop.lore-required-header", Map.of()).decoration(TextDecoration.ITALIC, false));
                for (PackCostItem cost : pack.costItems()) {
                    String matchModeLabel = messageManager.getPlain(
                            cost.matchNbt() ? "shop.match-nbt" : "shop.match-material",
                            Map.of()
                    );
                    lore.add(messageManager.get(
                            "shop.lore-required-item",
                            Map.of("%amount%", String.valueOf(cost.amount()), "%match%", matchModeLabel),
                            Map.of("%item%", cost.resolveDisplayComponent(GuiUtils.MM))
                    ).decoration(TextDecoration.ITALIC, false));
                }
            }

            if (effectiveDailyLimit >= 0) {
                lore.add(messageManager.get("shop.lore-daily-limit", Map.of(
                        "%used%", String.valueOf(dailyUsed),
                        "%limit%", String.valueOf(effectiveDailyLimit)
                )).decoration(TextDecoration.ITALIC, false));
            }
            if (pack.totalLimit() > 0) {
                lore.add(messageManager.get("shop.lore-total-limit", Map.of(
                        "%used%", String.valueOf(totalUsed),
                        "%limit%", String.valueOf(pack.totalLimit())
                )).decoration(TextDecoration.ITALIC, false));
            }
            if (effectiveDailyLimit < 0 && pack.totalLimit() <= 0) {
                lore.add(messageManager.get("shop.lore-unlimited", Map.of()).decoration(TextDecoration.ITALIC, false));
            }

            lore.add(Component.empty());
            if (confirmPending) {
                lore.add(messageManager.get("shop.lore-confirm-buy", Map.of()).decoration(TextDecoration.ITALIC, false));
            } else {
                lore.add(messageManager.get("shop.lore-buy", Map.of()).decoration(TextDecoration.ITALIC, false));
            }
            lore.add(messageManager.get("shop.lore-preview", Map.of()).decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
            icon.setItemMeta(meta);
        }
        return icon;
    }

    private ItemStack createAppearanceIcon(RandomPack pack) {
        ItemStack icon = null;
        if (pack.appearanceItemBase64() != null && !pack.appearanceItemBase64().isBlank()) {
            icon = ItemSerializer.fromBase64(pack.appearanceItemBase64());
        }
        if (icon == null || icon.getType().isAir()) {
            Material mat = pack.appearanceMaterial() != null ? Material.matchMaterial(pack.appearanceMaterial()) : null;
            if (mat == null || mat.isAir()) {
                mat = Material.CHEST;
            }
            icon = new ItemStack(mat);
            ItemMeta baseMeta = icon.getItemMeta();
            if (baseMeta != null) {
                if (mat == Material.PLAYER_HEAD && baseMeta instanceof SkullMeta skullMeta
                        && pack.skullTexture() != null && !pack.skullTexture().isEmpty()) {
                    PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID());
                    profile.setProperty(new ProfileProperty("textures", pack.skullTexture()));
                    skullMeta.setPlayerProfile(profile);
                }
                if (pack.customModelData() > 0) {
                    baseMeta.setCustomModelData(pack.customModelData());
                }
                if (pack.itemModel() != null && !pack.itemModel().isEmpty()) {
                    NamespacedKey modelKey = NamespacedKey.fromString(pack.itemModel());
                    if (modelKey != null) {
                        baseMeta.setItemModel(modelKey);
                    }
                }
                icon.setItemMeta(baseMeta);
            }
        }
        return icon;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof PackShopHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;

        ClickType click = event.getClick();
        if (click != ClickType.LEFT && click != ClickType.SHIFT_LEFT && click != ClickType.RIGHT) {
            return;
        }

        int slot = event.getRawSlot();
        int page = holder.getPage();
        if (slot == 45 && page > 0) {
            open(player, page - 1, holder.getOnReturn());
            return;
        }
        if (slot == 49) {
            if (holder.getOnReturn() != null) {
                holder.getOnReturn().run();
            } else {
                player.closeInventory();
            }
            return;
        }
        if (slot == SLOT_CONFIRM_TOGGLE) {
            ConfirmPreference next = holder.getConfirmPreference().nextCycle();
            holder.setConfirmPreference(next);
            event.getInventory().setItem(SLOT_CONFIRM_TOGGLE, buildConfirmToggleButton(next));
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
            databaseManager.setConfirmPreference(player.getUniqueId(), next.name())
                    .exceptionally(ex -> {
                        plugin.getLogger().warning("Failed to save confirm preference for " + player.getName() + ": " + ex.getMessage());
                        return null;
                    });
            return;
        }
        if (slot == 53) {
            List<RandomPack> packs = getShopPacks();
            if ((page + 1) * PAGE_SIZE < packs.size()) {
                open(player, page + 1, holder.getOnReturn());
            }
            return;
        }
        if (slot < 0 || slot >= PAGE_SIZE) return;

        String packId = holder.getPackIdAt(slot);
        if (packId == null) return;
        RandomPack pack = packManager.getPack(packId);
        if (pack == null || !pack.hasShopListing()) return;

        if (click == ClickType.RIGHT) {
            openPreviewFromShop(player, pack.id(), page, holder.getOnReturn());
            return;
        }

        UUID uuid = player.getUniqueId();
        boolean effectiveConfirm = holder.getConfirmPreference().isEffectiveEnabled(configManager.isPackConfirmBeforeBuy());
        if (effectiveConfirm) {
            pendingConfirmations.remove(uuid);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
            confirmMenu.open(player, pack, event.getCurrentItem(), page, holder.getOnReturn(), holder.getConfirmPreference());
            return;
        }

        long now = System.currentTimeMillis();
        PendingConfirmation pending = pendingConfirmations.get(uuid);
        boolean confirmedMatch = pending != null && pending.packId().equals(pack.id()) && now <= pending.expiresAtMillis();
        int effectiveDailyLimit = holder.getEffectiveDailyLimit(pack.id());

        if (click == ClickType.SHIFT_LEFT && confirmedMatch) {
            pendingConfirmations.remove(uuid);
            event.getInventory().setItem(slot, buildShopIcon(pack, holder.getPackStats(pack.id()), effectiveDailyLimit, false));
            attemptPurchase(player, pack);
            return;
        }

        pendingConfirmations.put(uuid, new PendingConfirmation(pack.id(), now + CONFIRM_TIMEOUT_MILLIS));
        event.getInventory().setItem(slot, buildShopIcon(pack, holder.getPackStats(pack.id()), effectiveDailyLimit, true));
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
        boolean isZh = messageManager.isZh();
        messageManager.send(
                player,
                "shop.confirm-hint",
                Map.of("%price%", formatCostLabel(pack, isZh)),
                Map.of("%pack%", GuiUtils.MM.deserialize(pack.displayName()))
        );
    }

    void executeConfirmedPurchase(Player player, RandomPack pack) {
        attemptPurchase(player, pack);
    }

    private void openPreviewFromShop(Player player, String packId, int shopPage, Runnable onReturn) {
        packManager.openPreview(player, packId);
        Inventory topInv = player.getOpenInventory().getTopInventory();
        if (topInv.getHolder() instanceof PackPreviewHolder previewHolder
                && packId.equals(previewHolder.getPackId())
                && previewHolder.getBoxUuid() == null) {
            int returnSlot = topInv.getSize() - 6;
            previewHolder.setFromShop(true);
            previewHolder.setReturnShopPage(shopPage);
            previewHolder.setReturnSlot(returnSlot);
            previewHolder.setReturnShopCallback(onReturn);
            boolean isZh = messageManager.isZh();
            String label = isZh
                    ? "<yellow>返回商店 <gray>(第 " + (shopPage + 1) + " 頁)</gray></yellow>"
                    : "<yellow>Back to Shop <gray>(Page " + (shopPage + 1) + ")</gray></yellow>";
            topInv.setItem(returnSlot, GuiUtils.button(Material.OAK_DOOR, label, List.of()));
        }
    }

    @EventHandler
    public void onPreviewReturnClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof PackPreviewHolder holder)) return;
        if (!holder.isFromShop()) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;

        ClickType click = event.getClick();
        if (click != ClickType.LEFT && click != ClickType.SHIFT_LEFT && click != ClickType.RIGHT) {
            return;
        }
        if (holder.getReturnSlot() >= 0 && event.getRawSlot() == holder.getReturnSlot()) {
            open(player, Math.max(0, holder.getReturnShopPage()), holder.getReturnShopCallback());
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof PackShopHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        pendingConfirmations.remove(event.getPlayer().getUniqueId());
    }

    private void attemptPurchase(Player player, RandomPack pack) {
        boolean isZh = messageManager.isZh();
        if (pack.price() > 0.0 && !economyService.isAvailable(pack.currency())) {
            messageManager.send(player, "shop.economy-unavailable", Map.of("%currency%", pack.currency().getLabel(isZh)));
            return;
        }

        if (!PackCostMatcher.hasAllRequiredItems(player.getInventory(), pack.costItems(), GuiUtils.MM)) {
            messageManager.send(player, "shop.missing-items", Map.of(),
                    Map.of("%pack%", GuiUtils.MM.deserialize(pack.displayName())));
            return;
        }

        UUID uuid = player.getUniqueId();
        if (!purchasingPlayers.add(uuid)) {
            return;
        }

        String today = LocalDate.now(ZoneOffset.UTC).toString();
        databaseManager.loadPlayer(uuid, player.getName())
                .thenCompose(data -> {
                    int effectiveDailyLimit = pack.resolveEffectiveDailyLimit(data);
                    boolean enforceDaily = effectiveDailyLimit >= 0;
                    if (enforceDaily && effectiveDailyLimit == 0) {
                        return CompletableFuture.completedFuture(new PurchaseReservation(
                                DatabaseManager.PurchaseAttemptStatus.DAILY_LIMIT, 0));
                    }
                    return databaseManager.tryRecordPackPurchase(
                            uuid, pack.id(), today, effectiveDailyLimit, enforceDaily, pack.totalLimit())
                            .thenApply(status -> new PurchaseReservation(status, effectiveDailyLimit));
                })
                .whenComplete((reservation, dbEx) -> {
                    if (dbEx != null || reservation == null || reservation.status() == null) {
                        purchasingPlayers.remove(uuid);
                        plugin.getLogger().severe("Aborted pack purchase due to DB error for " + uuid + ": " + (dbEx != null ? dbEx.getMessage() : "null"));
                        if (plugin.isEnabled()) {
                            runOnPlayer(player, () -> {
                                if (player.isOnline()) {
                                    messageManager.send(player, "shop.db-error");
                                }
                            });
                        }
                        return;
                    }

                    DatabaseManager.PurchaseAttemptStatus status = reservation.status();
                    int effectiveDailyLimit = reservation.effectiveDailyLimit();

                    AtomicBoolean handled = new AtomicBoolean(false);
                    Runnable retiredAction = () -> {
                        if (!handled.compareAndSet(false, true)) return;
                        try {
                            if (status == DatabaseManager.PurchaseAttemptStatus.RESERVED) {
                                rollbackPurchaseAsync(uuid, pack.id(), today);
                            }
                        } finally {
                            purchasingPlayers.remove(uuid);
                        }
                    };

                    if (!plugin.isEnabled()) {
                        retiredAction.run();
                        return;
                    }

                    var scheduledTask = player.getScheduler().run(plugin, task -> {
                        if (!handled.compareAndSet(false, true)) return;
                        try {
                            if (!player.isOnline() || !plugin.isEnabled()) {
                                if (status == DatabaseManager.PurchaseAttemptStatus.RESERVED) {
                                    rollbackPurchaseAsync(uuid, pack.id(), today);
                                }
                                return;
                            }
                            if (status == DatabaseManager.PurchaseAttemptStatus.DAILY_LIMIT) {
                                messageManager.send(player, "shop.limit-daily", Map.of("%limit%", String.valueOf(Math.max(0, effectiveDailyLimit))));
                                return;
                            }
                            if (status == DatabaseManager.PurchaseAttemptStatus.TOTAL_LIMIT) {
                                messageManager.send(player, "shop.limit-total", Map.of("%limit%", String.valueOf(pack.totalLimit())));
                                return;
                            }

                            RandomPack latestPack = packManager.getPack(pack.id());
                            boolean validPack = isValidPurchasablePack(latestPack)
                                    && latestPack.currency() == pack.currency()
                                    && Double.compare(latestPack.price(), pack.price()) == 0
                                    && latestPack.costItems().equals(pack.costItems());
                            if (!validPack) {
                                rollbackPurchaseAsync(uuid, pack.id(), today);
                                messageManager.send(player, "shop.db-error");
                                return;
                            }

                            if (pack.price() > 0.0 && !economyService.withdraw(player, pack.currency(), pack.price())) {
                                rollbackPurchaseAsync(uuid, pack.id(), today);
                                messageManager.send(player, "shop.insufficient-funds", Map.of(
                                        "%price%", economyService.formatPrice(pack.price(), pack.currency(), isZh)
                                ));
                                return;
                            }

                            List<ItemStack> consumedItems = PackCostMatcher.consumeRequiredItems(
                                    player.getInventory(), pack.costItems(), GuiUtils.MM);
                            if (consumedItems == null) {
                                if (pack.price() > 0.0) {
                                    economyService.refund(player, pack.currency(), pack.price());
                                }
                                rollbackPurchaseAsync(uuid, pack.id(), today);
                                messageManager.send(player, "shop.missing-items", Map.of(),
                                        Map.of("%pack%", GuiUtils.MM.deserialize(pack.displayName())));
                                return;
                            }

                            ItemStack giftBox = configManager.isGiftBoxEnabled()
                                    ? packManager.createGiftBox(latestPack.id())
                                    : null;
                            boolean deliveryReady = !configManager.isGiftBoxEnabled()
                                    || (giftBox != null && !giftBox.getType().isAir());

                            if (!deliveryReady) {
                                if (pack.price() > 0.0) {
                                    boolean refunded = economyService.refund(player, pack.currency(), pack.price());
                                    if (!refunded) {
                                        plugin.getLogger().severe("Failed to refund " + pack.price() + " " + pack.currency()
                                                + " to " + player.getName() + " for invalid pack " + pack.id());
                                    }
                                }
                                PackCostMatcher.refundItems(player, consumedItems);
                                rollbackPurchaseAsync(uuid, pack.id(), today);
                                messageManager.send(
                                        player,
                                        "shop.refunded",
                                        Map.of("%price%", formatCostLabel(pack, isZh)),
                                        Map.of("%pack%", GuiUtils.MM.deserialize(latestPack.displayName()))
                                );
                                return;
                            }

                            if (configManager.isGiftBoxEnabled()) {
                                packManager.giveItemSafe(player, giftBox);
                            } else {
                                packManager.openPackAnimated(player, latestPack.id(), false, 0, 0);
                            }

                            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.2f);
                            messageManager.send(
                                    player,
                                    "shop.purchased",
                                    Map.of("%price%", formatCostLabel(pack, isZh)),
                                    Map.of("%pack%", GuiUtils.MM.deserialize(latestPack.displayName()))
                            );

                            if (player.getOpenInventory().getTopInventory().getHolder() instanceof PackShopHolder openHolder) {
                                open(player, openHolder.getPage(), openHolder.getOnReturn());
                            }
                        } finally {
                            purchasingPlayers.remove(uuid);
                        }
                    }, retiredAction);

                    if (scheduledTask == null) {
                        retiredAction.run();
                    }
                });
    }

    private record PurchaseReservation(DatabaseManager.PurchaseAttemptStatus status, int effectiveDailyLimit) {}

    private String formatCostLabel(RandomPack pack, boolean isZh) {
        if (pack.price() > 0.0) {
            return economyService.formatPrice(pack.price(), pack.currency(), isZh);
        }
        return messageManager.getPlain("shop.item-exchange-label", Map.of());
    }

    private boolean isValidPurchasablePack(RandomPack pack) {
        if (pack == null || !pack.hasShopListing() || pack.entries().isEmpty()) {
            return false;
        }
        return pack.mode() == PackMode.ALL
                || pack.entries().stream().anyMatch(e -> Double.isFinite(e.weight()) && e.weight() > 0.0);
    }

    private void rollbackPurchaseAsync(UUID uuid, String packId, String today) {
        databaseManager.rollbackPackPurchase(uuid, packId, today)
                .exceptionally(ex -> {
                    plugin.getLogger().warning("Failed to rollback pack purchase (" + packId + ", " + uuid + "): " + ex.getMessage());
                    return null;
                });
    }

    private void runOnPlayer(Player player, Runnable action) {
        if (!plugin.isEnabled()) return;
        player.getScheduler().run(plugin, task -> action.run(), null);
    }

    private List<RandomPack> getShopPacks() {
        List<RandomPack> list = new ArrayList<>();
        for (RandomPack pack : packManager.getAllPacks()) {
            if (pack.hasShopListing()) {
                list.add(pack);
            }
        }
        return list;
    }
}
