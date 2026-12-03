package dev.avery.acheckin.gui.admin;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

/**
 * 統一攔截並分派管理員編輯面板的箱子事件。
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

        switch (holder.getPageType()) {
            case MAIN -> coordinator.mainMenu().handleClick(player, event);
            case CONFIG_MENU -> coordinator.configMenu().handleClick(player, event);
            case PACK_LIST -> coordinator.packMenu().handleListClick(player, holder, event);
            case PACK_EDIT -> coordinator.packMenu().handleEditClick(player, holder, event);
            case PACK_APPEARANCE -> coordinator.packEntryMenu().handleAppearanceClick(player, holder, event);
            case PACK_CONTENTS -> coordinator.packMenu().handleContentsClick(player, holder, event);
            case PACK_ENTRY_EDIT -> coordinator.packEntryMenu().handleEntryEditClick(player, holder, event);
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
        if (event.getWhoClicked() instanceof Player player && !player.hasPermission("acheckin.admin")) {
            event.setCancelled(true);
            player.closeInventory();
            return;
        }
        int topSize = event.getInventory().getSize();
        for (int slot : event.getRawSlots()) {
            if (slot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }
}
