package dev.avery.acheckin.gui.shop;

import dev.avery.acheckin.economy.EconomyService;
import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.i18n.MessageManager;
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
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 禮包購買前確認視窗（顯示購買項目、價格、觸發原因與「以後不再顯示」快捷關閉）。
 */
public class PackConfirmMenu implements Listener {
    private static final int SLOT_PREVIEW = 4;
    private static final int SLOT_CONFIRM = 11;
    private static final int SLOT_REASON = 13;
    private static final int SLOT_CANCEL = 15;
    private static final int SLOT_DONT_SHOW = 22;

    private final JavaPlugin plugin;
    private final MessageManager messageManager;
    private final PackManager packManager;
    private final EconomyService economyService;
    private final DatabaseManager databaseManager;
    private final PackShopMenu packShopMenu;

    public PackConfirmMenu(JavaPlugin plugin, MessageManager messageManager, PackManager packManager,
                           EconomyService economyService, DatabaseManager databaseManager,
                           PackShopMenu packShopMenu) {
        this.plugin = plugin;
        this.messageManager = messageManager;
        this.packManager = packManager;
        this.economyService = economyService;
        this.databaseManager = databaseManager;
        this.packShopMenu = packShopMenu;
    }

    public void open(Player player, RandomPack pack, ItemStack previewIcon, int shopPage,
                     Runnable onReturn, ConfirmPreference preference) {
        PackConfirmHolder holder = new PackConfirmHolder(pack.id(), shopPage, onReturn, preference);
        Inventory inv = Bukkit.createInventory(holder, 27, messageManager.get("shop.confirm-title"));
        holder.setInventory(inv);

        ItemStack filler = GuiUtils.button(Material.GRAY_STAINED_GLASS_PANE, Component.empty(), List.of());
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, filler);
        }

        inv.setItem(SLOT_PREVIEW, buildPreviewItem(pack, previewIcon));
        inv.setItem(SLOT_REASON, buildReasonItem(preference));

        boolean isZh = messageManager.isZh();
        String costLabel = formatCostLabel(pack, isZh);
        Component packComp = GuiUtils.MM.deserialize(pack.displayName()).decoration(TextDecoration.ITALIC, false);

        inv.setItem(SLOT_CONFIRM, GuiUtils.langButton(
                messageManager,
                Material.LIME_WOOL,
                "shop.confirm-buy-btn-name", Map.of(), Map.of(),
                "shop.confirm-buy-btn-lore", Map.of("%price%", costLabel), Map.of("%pack%", packComp)
        ));
        inv.setItem(SLOT_CANCEL, GuiUtils.langButton(
                messageManager,
                Material.RED_WOOL,
                "shop.confirm-cancel-btn-name", Map.of(),
                "shop.confirm-cancel-btn-lore", Map.of()
        ));
        inv.setItem(SLOT_DONT_SHOW, GuiUtils.langButton(
                messageManager,
                Material.BELL,
                "shop.confirm-disable-btn-name", Map.of(),
                "shop.confirm-disable-btn-lore", Map.of()
        ));

        player.openInventory(inv);
    }

    private ItemStack buildPreviewItem(RandomPack pack, ItemStack baseIcon) {
        ItemStack icon = baseIcon != null ? baseIcon.clone() : new ItemStack(Material.CHEST);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            boolean isZh = messageManager.isZh();
            meta.displayName(GuiUtils.MM.deserialize(pack.displayName()).decoration(TextDecoration.ITALIC, false));
            List<Component> lore = new ArrayList<>();
            if (pack.price() > 0.0) {
                lore.add(messageManager.get("shop.lore-price",
                        Map.of("%price%", economyService.formatPrice(pack.price(), pack.currency(), isZh)))
                        .decoration(TextDecoration.ITALIC, false));
            } else if (!pack.costItems().isEmpty()) {
                lore.add(messageManager.get("shop.lore-price-item-only", Map.of())
                        .decoration(TextDecoration.ITALIC, false));
            }
            if (!pack.costItems().isEmpty()) {
                lore.add(messageManager.get("shop.lore-required-header", Map.of())
                        .decoration(TextDecoration.ITALIC, false));
                pack.costItems().forEach(cost -> {
                    String matchModeLabel = messageManager.getPlain(
                            cost.matchNbt() ? "shop.match-nbt" : "shop.match-material", Map.of());
                    lore.add(messageManager.get(
                            "shop.lore-required-item",
                            Map.of("%amount%", String.valueOf(cost.amount()), "%match%", matchModeLabel),
                            Map.of("%item%", cost.resolveDisplayComponent(GuiUtils.MM))
                    ).decoration(TextDecoration.ITALIC, false));
                });
            }
            meta.lore(lore);
            icon.setItemMeta(meta);
        }
        return icon;
    }

    private ItemStack buildReasonItem(ConfirmPreference preference) {
        String reasonKey = preference == ConfirmPreference.ENABLED
                ? "shop.confirm-reason-personal"
                : "shop.confirm-reason-global";
        List<Component> lore = new ArrayList<>();
        lore.add(messageManager.get(reasonKey).decoration(TextDecoration.ITALIC, false));
        lore.addAll(GuiUtils.parseLoreList(messageManager, "shop.confirm-reason-hint", Map.of(), Map.of()));
        return GuiUtils.button(Material.PAPER, messageManager.get("shop.confirm-reason-title"), lore);
    }

    private String formatCostLabel(RandomPack pack, boolean isZh) {
        if (pack.price() > 0.0) {
            return economyService.formatPrice(pack.price(), pack.currency(), isZh);
        }
        return messageManager.getPlain("shop.item-exchange-label", Map.of());
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof PackConfirmHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;

        ClickType click = event.getClick();
        if (click != ClickType.LEFT && click != ClickType.SHIFT_LEFT && click != ClickType.RIGHT) {
            return;
        }

        int slot = event.getRawSlot();
        if (slot == SLOT_CANCEL) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
            packShopMenu.open(player, holder.getShopPage(), holder.getOnReturn());
            return;
        }

        if (slot == SLOT_DONT_SHOW) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
            databaseManager.setConfirmPreference(player.getUniqueId(), ConfirmPreference.DISABLED.name())
                    .exceptionally(ex -> {
                        plugin.getLogger().warning("Failed to save confirm preference for " + player.getName() + ": " + ex.getMessage());
                        return null;
                    });
            messageManager.send(player, "shop.confirm-disabled-hint");
            packShopMenu.open(player, holder.getShopPage(), holder.getOnReturn());
            return;
        }

        if (slot == SLOT_CONFIRM) {
            RandomPack pack = packManager.getPack(holder.getPackId());
            if (pack == null || !pack.hasShopListing()) {
                packShopMenu.open(player, holder.getShopPage(), holder.getOnReturn());
                return;
            }
            packShopMenu.open(player, holder.getShopPage(), holder.getOnReturn());
            packShopMenu.executeConfirmedPurchase(player, pack);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof PackConfirmHolder) {
            event.setCancelled(true);
        }
    }
}
