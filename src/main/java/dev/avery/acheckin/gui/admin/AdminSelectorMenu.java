package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.checkin.HolidayEvent;
import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.pack.RandomPack;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.List;

/**
 * 共用禮包／禮物盒多選勾選器（供每日獎勵、里程碑與節日簽到綁定使用）。
 * targetId 格式： "reward:<sectionPath>" 或 "holiday:<holidayId>"
 * subKey 格式： "packs" 或 "gift-boxes"
 */
public class AdminSelectorMenu {
    private final AdminPanelCoordinator coordinator;

    public AdminSelectorMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public void open(Player player, String targetId, String subKey, int page) {
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.SELECTOR, targetId, subKey, page, AdminGuiHolder.ContentEditMode.WEIGHT);
        String label = "packs".equals(subKey) ? "直接抽取禮包" : "實體禮物盒";
        Inventory inv = Bukkit.createInventory(holder, 54, GuiUtils.MM.deserialize("<dark_aqua><bold>選擇綁定" + label + "</bold></dark_aqua>"));
        holder.setInventory(inv);

        List<String> selected = getSelectedList(targetId, subKey);
        List<RandomPack> allPacks = new ArrayList<>(coordinator.getPackManager().getAllPacks());

        int pageSize = 45;
        int start = page * pageSize;
        for (int i = 0; i < pageSize && start + i < allPacks.size(); i++) {
            RandomPack pack = allPacks.get(start + i);
            boolean isSelected = selected.contains(pack.id());
            inv.setItem(i, GuiUtils.button(
                    isSelected ? Material.LIME_DYE : Material.GRAY_DYE,
                    (isSelected ? "<green><bold>✔ " : "<gray>") + pack.id(),
                    List.of(
                            "<gray>顯示名稱：" + pack.displayName(),
                            "<gray>內含項目：<white>" + pack.entries().size() + "</white> 項",
                            "",
                            isSelected ? "<yellow>點擊取消綁定</yellow>" : "<green>點擊加入綁定</green>"
                    )
            ));
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        if (page > 0) {
            inv.setItem(45, GuiUtils.button(Material.ARROW, "<yellow>上一頁</yellow>", List.of()));
        }
        inv.setItem(49, GuiUtils.button(Material.OAK_DOOR, "<yellow>返回編輯</yellow>", List.of()));
        if (start + pageSize < allPacks.size()) {
            inv.setItem(53, GuiUtils.button(Material.ARROW, "<yellow>下一頁</yellow>", List.of()));
        }
        player.openInventory(inv);
    }

    public void handleClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        event.setCancelled(true);
        int slot = event.getRawSlot();
        String targetId = holder.getTargetId();
        String subKey = holder.getSubKey();
        int page = holder.getPage();

        if (slot == 45 && page > 0) {
            open(player, targetId, subKey, page - 1);
            return;
        }
        if (slot == 53) {
            open(player, targetId, subKey, page + 1);
            return;
        }
        if (slot == 49) {
            returnToParent(player, targetId);
            return;
        }

        if (slot >= 0 && slot < 45) {
            List<RandomPack> allPacks = new ArrayList<>(coordinator.getPackManager().getAllPacks());
            int index = page * 45 + slot;
            if (index >= allPacks.size()) return;
            String packId = allPacks.get(index).id();
            toggleSelection(targetId, subKey, packId);
            open(player, targetId, subKey, page);
        }
    }

    private void returnToParent(Player player, String targetId) {
        if (targetId.startsWith("reward:")) {
            coordinator.openRewardEdit(player, targetId.substring("reward:".length()));
        } else if (targetId.startsWith("holiday:")) {
            coordinator.openHolidayEdit(player, targetId.substring("holiday:".length()));
        } else {
            coordinator.openMain(player);
        }
    }

    private List<String> getSelectedList(String targetId, String subKey) {
        if (targetId.startsWith("reward:")) {
            String path = targetId.substring("reward:".length());
            return new ArrayList<>(coordinator.getConfigManager().getRewardsConfig().getStringList(path + "." + subKey));
        }
        if (targetId.startsWith("holiday:")) {
            String hId = targetId.substring("holiday:".length());
            HolidayEvent event = coordinator.getHolidayManager().getHoliday(hId);
            if (event == null) return new ArrayList<>();
            return new ArrayList<>("packs".equals(subKey) ? event.packs() : event.giftBoxes());
        }
        return new ArrayList<>();
    }

    private void toggleSelection(String targetId, String subKey, String packId) {
        List<String> list = getSelectedList(targetId, subKey);
        if (list.contains(packId)) {
            list.remove(packId);
        } else {
            list.add(packId);
        }

        if (targetId.startsWith("reward:")) {
            String path = targetId.substring("reward:".length());
            coordinator.getConfigManager().getRewardsConfig().set(path + "." + subKey, list);
            coordinator.getConfigManager().saveRewardsConfig();
        } else if (targetId.startsWith("holiday:")) {
            String hId = targetId.substring("holiday:".length());
            HolidayEvent h = coordinator.getHolidayManager().getHoliday(hId);
            if (h != null) {
                HolidayEvent updated = "packs".equals(subKey)
                        ? new HolidayEvent(h.id(), h.enabled(), h.displayName(), h.startDate(), h.endDate(), h.oncePerEvent(), h.itemsBase64(), list, h.giftBoxes(), h.commands())
                        : new HolidayEvent(h.id(), h.enabled(), h.displayName(), h.startDate(), h.endDate(), h.oncePerEvent(), h.itemsBase64(), h.packs(), list, h.commands());
                coordinator.getHolidayManager().saveHoliday(updated);
            }
        }
    }
}
