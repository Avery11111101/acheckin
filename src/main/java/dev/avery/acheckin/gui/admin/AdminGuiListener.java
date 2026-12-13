package dev.avery.acheckin.gui.admin;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Map;

/**
 * 統一攔截並分派管理員編輯面板的箱子點擊、拖曳與關閉事件。
 */
public class AdminGuiListener implements Listener {
    private final AdminPanelCoordinator coordinator;

    public AdminGuiListener(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof AdminGuiHolder holder)) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!player.hasPermission("acheckin.admin")) {
            event.setCancelled(true);
            player.closeInventory();
            return;
        }
        if (event.getRawSlot() < 0) {
            event.setCancelled(true);
            return;
        }

        switch (holder.getPageType()) {
            case MAIN -> coordinator.mainMenu().handleClick(player, event);
            case CONFIG_MENU -> coordinator.configMenu().handleClick(player, event);
            case PACK_LIST -> coordinator.packMenu().handleListClick(player, holder, event);
            case PACK_EDIT -> coordinator.packMenu().handleEditClick(player, holder, event);
            case PACK_APPEARANCE -> coordinator.packEntryMenu().handleAppearanceClick(player, holder, event);
            case PACK_CONTENTS -> coordinator.packMenu().handleContentsClick(player, holder, event);
            case PACK_COST_ITEMS -> coordinator.packMenu().costMenu().handleClick(player, holder, event);
            case PACK_ENTRY_EDIT -> coordinator.packEntryMenu().handleEntryEditClick(player, holder, event);
            case PACK_ENTRY_LORE -> coordinator.packEntryMenu().handleLoreListClick(player, holder, event);
            case REWARD_LIST -> coordinator.rewardMenu().handleListClick(player, holder, event);
            case REWARD_EDIT -> coordinator.rewardMenu().handleEditClick(player, holder, event);
            case HOLIDAY_LIST -> coordinator.holidayMenu().handleListClick(player, holder, event);
            case HOLIDAY_EDIT -> coordinator.holidayMenu().handleEditClick(player, holder, event);
            case COMMAND_LIST -> coordinator.commandMenu().handleClick(player, holder, event);
            case SELECTOR -> coordinator.selectorMenu().handleClick(player, holder, event);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getInventory().getHolder() instanceof AdminGuiHolder)) return;
        event.setCancelled(true);
        if (event.getWhoClicked() instanceof Player player && !player.hasPermission("acheckin.admin")) {
            player.closeInventory();
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof AdminGuiHolder)) return;
        if (!(event.getPlayer() instanceof Player player)) return;
        if (event.getReason() == InventoryCloseEvent.Reason.OPEN_NEW) return;

        ItemStack cursor = event.getView().getCursor();
        if (cursor != null && !cursor.getType().isAir()) {
            ItemStack copy = cursor.clone();
            event.getView().setCursor(null);
            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(copy);
            for (ItemStack leftover : leftovers.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), leftover);
            }
        }
    }
}
