package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.i18n.MessageManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;

import java.util.List;
import java.util.Map;

/**
 * 管理員主控台箱子 UI。
 */
public class AdminMainMenu {
    private final AdminPanelCoordinator coordinator;

    public AdminMainMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public void open(Player player) {
        MessageManager mm = coordinator.getMessageManager();
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.MAIN);
        Inventory inv = Bukkit.createInventory(holder, 27, mm.get("admin-gui.main-title"));
        holder.setInventory(inv);
        GuiUtils.fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        String packCount = String.valueOf(coordinator.getPackManager().getPackIds().size());
        String holidayCount = String.valueOf(coordinator.getHolidayManager().getAllHolidays().size());

        inv.setItem(10, GuiUtils.langButton(mm, Material.ENDER_CHEST,
                "admin-gui.main-packs-name", Map.of(),
                "admin-gui.main-packs-lore", Map.of("%count%", packCount)));

        inv.setItem(12, GuiUtils.langButton(mm, Material.NETHER_STAR,
                "admin-gui.main-rewards-name", Map.of(),
                "admin-gui.main-rewards-lore", Map.of()));

        inv.setItem(14, GuiUtils.langButton(mm, Material.FIREWORK_ROCKET,
                "admin-gui.main-holidays-name", Map.of(),
                "admin-gui.main-holidays-lore", Map.of("%count%", holidayCount)));

        inv.setItem(16, GuiUtils.langButton(mm, Material.COMPARATOR,
                "admin-gui.main-config-name", Map.of(),
                "admin-gui.main-config-lore", Map.of()));

        inv.setItem(22, GuiUtils.langButton(mm, Material.REPEATER,
                "admin-gui.reload", Map.of(),
                "admin-gui.main-reload-lore", Map.of()));

        inv.setItem(26, GuiUtils.button(Material.BARRIER, mm.get("admin-gui.close"), List.of()));
        player.openInventory(inv);
    }

    public void handleClick(Player player, InventoryClickEvent event) {
        event.setCancelled(true);
        if (!GuiUtils.isLeftOrRight(event.getClick())) return;

        switch (event.getRawSlot()) {
            case 10 -> coordinator.openPackList(player, 0);
            case 12 -> coordinator.openRewardList(player, 0);
            case 14 -> coordinator.openHolidayList(player, 0);
            case 16 -> coordinator.openConfig(player);
            case 22 -> {
                coordinator.getConfigManager().reloadAll();
                coordinator.getMessageManager().reload();
                coordinator.getPackManager().reload();
                coordinator.getHolidayManager().reload();
                coordinator.getEconomyService().hook();
                coordinator.getMessageManager().send(player, "admin.reloaded", Map.of());
                open(player);
            }
            case 26 -> player.closeInventory();
        }
    }
}
