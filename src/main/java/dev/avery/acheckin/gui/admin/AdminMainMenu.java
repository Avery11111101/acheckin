package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.gui.GuiUtils;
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
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.MAIN);
        Inventory inv = Bukkit.createInventory(holder, 27, GuiUtils.MM.deserialize("<dark_gold><bold>ACheckIn 管理員編輯面板</bold></dark_gold>"));
        holder.setInventory(inv);
        GuiUtils.fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        inv.setItem(10, GuiUtils.button(Material.ENDER_CHEST,
                "<gold><bold>禮包與獎勵箱管理</bold></gold>",
                List.of(
                        "<gray>目前共有禮包：<yellow>" + coordinator.getPackManager().getPackIds().size() + "</yellow> 個",
                        "<gray>編輯禮包內容物（支援完整 NBT）、",
                        "<gray>權重/指令/Lore、禮物盒外觀與商店價格。",
                        "",
                        "<green>點擊進入管理</green>"
                )));

        inv.setItem(12, GuiUtils.button(Material.NETHER_STAR,
                "<aqua><bold>每日與里程碑獎勵</bold></aqua>",
                List.of(
                        "<gray>編輯每日基礎簽到獎勵、",
                        "<gray>連續簽到里程碑與累積簽到里程碑。",
                        "<gray>支援直接放入 NBT 物品、指令與綁定禮包。",
                        "",
                        "<green>點擊進入管理</green>"
                )));

        inv.setItem(14, GuiUtils.button(Material.FIREWORK_ROCKET,
                "<red><bold>節日特殊簽到管理</bold></red>",
                List.of(
                        "<gray>目前共有節日活動：<yellow>" + coordinator.getHolidayManager().getAllHolidays().size() + "</yellow> 個",
                        "<gray>設定聖誕節等特定日期區間活動，",
                        "<gray>活動期間簽到可額外疊加專屬獎勵。",
                        "",
                        "<green>點擊進入管理</green>"
                )));

        inv.setItem(16, GuiUtils.button(Material.COMPARATOR,
                "<light_purple><bold>全域系統設定</bold></light_purple>",
                List.of(
                        "<gray>直接在遊戲內調整 config.yml：",
                        "<gray>語系、簽到模式與冷卻、禮物盒預設外觀、",
                        "<gray>Discord Webhook 與自動更新設定。",
                        "",
                        "<green>點擊進入設定</green>"
                )));

        inv.setItem(22, GuiUtils.button(Material.REPEATER,
                "<yellow>重新載入全部設定</yellow>",
                List.of("<gray>從硬碟重新讀取 YAML 設定與語系檔")));

        inv.setItem(26, GuiUtils.button(Material.BARRIER, "<red>關閉面板</red>", List.of()));
        player.openInventory(inv);
    }

    public void handleClick(Player player, InventoryClickEvent event) {
        event.setCancelled(true);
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
            }
            case 26 -> player.closeInventory();
        }
    }
}
