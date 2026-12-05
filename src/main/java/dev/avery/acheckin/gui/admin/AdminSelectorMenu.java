package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.checkin.HolidayEvent;
import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.RandomPack;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 共用禮包／禮物盒多選勾選器（供每日獎勵、里程碑與節日簽到綁定使用，保留禮包實際圖示並以光澤標記選取）。
 * targetId 格式： "reward:&lt;sectionPath&gt;" 或 "holiday:&lt;holidayId&gt;"
 * subKey 格式： "packs" 或 "gift-boxes"
 */
public class AdminSelectorMenu {
    private static final int PAGE_SIZE = 45;
    private final AdminPanelCoordinator coordinator;

    public AdminSelectorMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public void open(Player player, String targetId, String subKey, int page) {
        open(player, targetId, subKey, page, 0);
    }

    public void open(Player player, String targetId, String subKey, int page, int returnListPage) {
        MessageManager mm = coordinator.getMessageManager();
        List<RandomPack> allPacks = new ArrayList<>(coordinator.getPackManager().getAllPacks());
        int totalPages = Math.max(1, (int) Math.ceil(allPacks.size() / (double) PAGE_SIZE));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.SELECTOR, targetId, subKey,
                safePage, AdminGuiHolder.ContentEditMode.WEIGHT, returnListPage, "");
        String typeLabel = mm.getPlain("packs".equals(subKey)
                ? "admin-gui.selector-type-packs"
                : "admin-gui.selector-type-boxes", Map.of());
        Inventory inv = Bukkit.createInventory(holder, 54,
                mm.get("admin-gui.selector-title-typed", Map.of("%type%", typeLabel)));
        holder.setInventory(inv);

        List<String> selected = getSelectedList(targetId, subKey);
        int start = safePage * PAGE_SIZE;
        for (int i = 0; i < PAGE_SIZE && start + i < allPacks.size(); i++) {
            RandomPack pack = allPacks.get(start + i);
            boolean isSelected = selected.contains(pack.id());
            Component name = mm.get(isSelected ? "admin-gui.selector-item-selected" : "admin-gui.selector-item-unselected",
                    Map.of("%id%", pack.id()));
            String actionHint = mm.getPlain(isSelected ? "admin-gui.selector-action-unselect" : "admin-gui.selector-action-select", Map.of());
            List<Component> lore = GuiUtils.parseLoreList(mm, "admin-gui.selector-item-lore", Map.of(
                    "%entries%", String.valueOf(pack.entries().size()),
                    "%action%", actionHint
            ), Map.of("%display%", GuiUtils.safeUserComponent(pack.displayName())));

            ItemStack icon = GuiUtils.button(GuiUtils.buildPackIcon(pack), name, lore);
            if (isSelected) {
                GuiUtils.addGlint(icon);
            }
            inv.setItem(i, icon);
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        if (safePage > 0) {
            inv.setItem(45, GuiUtils.button(Material.ARROW, mm.get("admin-gui.prev-page"), List.of()));
        }
        inv.setItem(47, GuiUtils.button(Material.OAK_DOOR, mm.get("admin-gui.back"), List.of()));
        inv.setItem(49, GuiUtils.langButton(mm, Material.PAPER,
                "admin-gui.page-info", Map.of("%page%", String.valueOf(safePage + 1), "%total%", String.valueOf(totalPages)),
                "admin-gui.page-info-lore", Map.of("%count%", String.valueOf(allPacks.size()))));
        if (start + PAGE_SIZE < allPacks.size()) {
            inv.setItem(53, GuiUtils.button(Material.ARROW, mm.get("admin-gui.next-page"), List.of()));
        }
        player.openInventory(inv);
    }

    public void handleClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        event.setCancelled(true);
        if (!GuiUtils.isLeftOrRight(event.getClick())) return;

        int slot = event.getRawSlot();
        String targetId = holder.getTargetId();
        String subKey = holder.getSubKey();
        int page = holder.getPage();
        int returnListPage = holder.getReturnListPage();
        List<RandomPack> allPacks = new ArrayList<>(coordinator.getPackManager().getAllPacks());

        if (slot == 45 && page > 0) {
            open(player, targetId, subKey, page - 1, returnListPage);
            return;
        }
        if (slot == 47) {
            returnToParent(player, targetId, returnListPage);
            return;
        }
        if (slot == 53 && (page + 1) * PAGE_SIZE < allPacks.size()) {
            open(player, targetId, subKey, page + 1, returnListPage);
            return;
        }

        if (slot >= 0 && slot < PAGE_SIZE) {
            int index = page * PAGE_SIZE + slot;
            if (index >= allPacks.size()) return;
            String packId = allPacks.get(index).id();
            toggleSelection(targetId, subKey, packId);
            open(player, targetId, subKey, page, returnListPage);
        }
    }

    private void returnToParent(Player player, String targetId, int returnListPage) {
        if (targetId.startsWith("reward:")) {
            coordinator.openRewardEdit(player, targetId.substring("reward:".length()), returnListPage);
        } else if (targetId.startsWith("holiday:")) {
            coordinator.openHolidayEdit(player, targetId.substring("holiday:".length()), returnListPage);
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
                coordinator.notifyHolidayIfActiveToday(updated);
            }
        }
    }
}
