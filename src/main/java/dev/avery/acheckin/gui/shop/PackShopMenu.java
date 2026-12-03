package dev.avery.acheckin.gui.shop;

import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.economy.EconomyService;
import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.ItemSerializer;
import dev.avery.acheckin.pack.PackManager;
import dev.avery.acheckin.pack.RandomPack;
import dev.avery.acheckin.storage.DatabaseManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 玩家禮包商店箱子介面（支援 Vault 金幣 / PlayerPoints 點數、限購檢查與右鍵預覽）。
 */
public class PackShopMenu implements Listener {
    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final PackManager packManager;
    private final EconomyService economyService;
    private final DatabaseManager databaseManager;

    public PackShopMenu(JavaPlugin plugin, ConfigManager configManager, MessageManager messageManager,
                        PackManager packManager, EconomyService economyService, DatabaseManager databaseManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.packManager = packManager;
        this.economyService = economyService;
        this.databaseManager = databaseManager;
    }

    public void open(Player player, int page) {
        List<RandomPack> shopPacks = getShopPacks();
        if (shopPacks.isEmpty()) {
            messageManager.send(player, "shop.empty");
            return;
        }

        PackShopHolder holder = new PackShopHolder(page);
        Component title = messageManager.get("shop.title", Map.of());
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        int pageSize = 45;
        int start = page * pageSize;
        for (int i = 0; i < pageSize && start + i < shopPacks.size(); i++) {
            RandomPack pack = shopPacks.get(start + i);
            inv.setItem(i, buildShopIcon(pack));
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        if (page > 0) inv.setItem(45, GuiUtils.button(Material.ARROW, "<yellow>上一頁</yellow>", List.of()));
        inv.setItem(49, GuiUtils.button(Material.BARRIER, "<red>關閉商店</red>", List.of()));
        if (start + pageSize < shopPacks.size()) inv.setItem(53, GuiUtils.button(Material.ARROW, "<yellow>下一頁</yellow>", List.of()));

        player.openInventory(inv);
    }

    private ItemStack buildShopIcon(RandomPack pack) {
        ItemStack icon = null;
        if (pack.appearanceItemBase64() != null && !pack.appearanceItemBase64().isBlank()) {
            icon = ItemSerializer.fromBase64(pack.appearanceItemBase64());
        }
        if (icon == null || icon.getType().isAir()) {
            Material mat = Material.matchMaterial(pack.appearanceMaterial());
            icon = new ItemStack(mat != null ? mat : Material.CHEST);
        }
        icon.setAmount(1);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(GuiUtils.MM.deserialize(pack.displayName()).decoration(TextDecoration.ITALIC, false));
            List<Component> lore = new ArrayList<>();
            lore.add(GuiUtils.MM.deserialize("<gray>發放模式：<aqua>" + pack.mode().getLabel(true) + "</aqua>").decoration(TextDecoration.ITALIC, false));
            lore.add(GuiUtils.MM.deserialize("<gray>價格：<gold>" + economyService.formatPrice(pack.currency(), pack.price()) + "</gold>").decoration(TextDecoration.ITALIC, false));
            lore.add(GuiUtils.MM.deserialize("<gray>幣別：<yellow>" + pack.currency().getLabel(true) + "</yellow>").decoration(TextDecoration.ITALIC, false));
            if (pack.dailyLimit() > 0) {
                lore.add(GuiUtils.MM.deserialize("<gray>每日限購：<white>" + pack.dailyLimit() + "</white> 次").decoration(TextDecoration.ITALIC, false));
            }
            if (pack.totalLimit() > 0) {
                lore.add(GuiUtils.MM.deserialize("<gray>總共限購：<white>" + pack.totalLimit() + "</white> 次").decoration(TextDecoration.ITALIC, false));
            }
            lore.add(Component.empty());
            lore.add(GuiUtils.MM.deserialize("<green>左鍵</green> <gray>立即購買</gray>").decoration(TextDecoration.ITALIC, false));
            lore.add(GuiUtils.MM.deserialize("<aqua>右鍵</aqua> <gray>預覽禮包內容與機率</gray>").decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
            icon.setItemMeta(meta);
        }
        return icon;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof PackShopHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;

        int slot = event.getRawSlot();
        int page = holder.getPage();
        if (slot == 45 && page > 0) {
            open(player, page - 1);
            return;
        }
        if (slot == 49) {
            player.closeInventory();
            return;
        }
        if (slot == 53) {
            open(player, page + 1);
            return;
        }
        if (slot < 0 || slot >= 45) return;

        List<RandomPack> shopPacks = getShopPacks();
        int idx = page * 45 + slot;
        if (idx >= shopPacks.size()) return;
        RandomPack pack = shopPacks.get(idx);

        if (event.isRightClick()) {
            packManager.openPreview(player, pack.id());
            return;
        }

        if (event.isLeftClick()) {
            attemptPurchase(player, pack);
        }
    }

    private void attemptPurchase(Player player, RandomPack pack) {
        if (!economyService.isAvailable(pack.currency())) {
            messageManager.send(player, "shop.economy-unavailable", Map.of("%currency%", pack.currency().getLabel(true)));
            return;
        }

        String today = LocalDate.now().toString();
        databaseManager.getPackPurchaseStats(player.getUniqueId(), pack.id(), today).thenAccept(stats ->
                Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                    if (!player.isOnline()) return;
                    int dailyCount = stats[0];
                    int totalCount = stats[1];

                    if (pack.dailyLimit() > 0 && dailyCount >= pack.dailyLimit()) {
                        messageManager.send(player, "shop.limit-daily", Map.of("%limit%", String.valueOf(pack.dailyLimit())));
                        return;
                    }
                    if (pack.totalLimit() > 0 && totalCount >= pack.totalLimit()) {
                        messageManager.send(player, "shop.limit-total", Map.of("%limit%", String.valueOf(pack.totalLimit())));
                        return;
                    }

                    if (!economyService.withdraw(player, pack.currency(), pack.price())) {
                        messageManager.send(player, "shop.insufficient-funds", Map.of(
                                "%price%", economyService.formatPrice(pack.currency(), pack.price())
                        ));
                        return;
                    }

                    databaseManager.recordPackPurchase(player.getUniqueId(), pack.id(), today);
                    if (configManager.isGiftBoxEnabled()) {
                        ItemStack box = packManager.createGiftBox(pack.id());
                        if (box != null) {
                            packManager.giveItemSafe(player, box);
                        }
                    } else {
                        packManager.openPackDirect(player, pack.id(), false);
                    }

                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.2f);
                    messageManager.send(player, "shop.purchased", Map.of(
                            "%pack%", pack.displayName(),
                            "%price%", economyService.formatPrice(pack.currency(), pack.price())
                    ));
                })
        );
    }

    private List<RandomPack> getShopPacks() {
        List<RandomPack> list = new ArrayList<>();
        for (RandomPack pack : packManager.getAllPacks()) {
            if (pack.price() > 0) {
                list.add(pack);
            }
        }
        return list;
    }
}
