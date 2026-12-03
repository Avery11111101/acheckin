package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.checkin.HolidayEvent;
import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.pack.ItemSerializer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 節日特殊簽到管理面板（列表、日期設定、無損 NBT 節日物品編輯）。
 */
public class AdminHolidayMenu {
    private final AdminPanelCoordinator coordinator;

    public AdminHolidayMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public void openList(Player player, int page) {
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.HOLIDAY_LIST, "", "", page, AdminGuiHolder.ContentEditMode.WEIGHT);
        Inventory inv = Bukkit.createInventory(holder, 54, GuiUtils.MM.deserialize("<red><bold>節日特殊簽到列表</bold></red>"));
        holder.setInventory(inv);

        List<HolidayEvent> all = new ArrayList<>(coordinator.getHolidayManager().getAllHolidays());
        int pageSize = 45;
        int start = page * pageSize;
        for (int i = 0; i < pageSize && start + i < all.size(); i++) {
            HolidayEvent h = all.get(start + i);
            inv.setItem(i, GuiUtils.button(
                    h.enabled() ? Material.FIREWORK_ROCKET : Material.GUNPOWDER,
                    (h.enabled() ? "<green>✔ " : "<gray>✘ ") + h.id(),
                    List.of(
                            "<gray>顯示名稱：" + h.displayName(),
                            "<gray>活動日期：<yellow>" + h.startDate() + " ~ " + h.endDate() + "</yellow>",
                            "<gray>領取模式：<white>" + (h.oncePerEvent() ? "活動期間限領一次" : "活動期間每日可領") + "</white>",
                            "<gray>物品：" + h.itemsBase64().size() + "｜禮包：" + h.packs().size() + "｜禮物盒：" + h.giftBoxes().size(),
                            "",
                            "<green>點擊編輯此節日</green>"
                    )
            ));
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        if (page > 0) inv.setItem(45, GuiUtils.button(Material.ARROW, "<yellow>上一頁</yellow>", List.of()));
        inv.setItem(48, GuiUtils.button(Material.OAK_DOOR, "<yellow>返回主面板</yellow>", List.of()));
        inv.setItem(50, GuiUtils.button(Material.EMERALD, "<green><bold>+ 建立新節日活動</bold></green>", List.of("<gray>輸入節日 ID（例如 christmas）")));
        if (start + pageSize < all.size()) inv.setItem(53, GuiUtils.button(Material.ARROW, "<yellow>下一頁</yellow>", List.of()));
        player.openInventory(inv);
    }

    public void openEdit(Player player, String holidayId) {
        HolidayEvent h = coordinator.getHolidayManager().getHoliday(holidayId);
        if (h == null) {
            openList(player, 0);
            return;
        }
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.HOLIDAY_EDIT, holidayId, "", 0, AdminGuiHolder.ContentEditMode.WEIGHT);
        Inventory inv = Bukkit.createInventory(holder, 54, GuiUtils.MM.deserialize("<red><bold>編輯節日：" + holidayId + "</bold></red>"));
        holder.setInventory(inv);

        List<String> items = h.itemsBase64();
        for (int i = 0; i < 45 && i < items.size(); i++) {
            ItemStack item = ItemSerializer.fromBase64(items.get(i));
            if (item == null) continue;
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(Component.empty());
                lore.add(GuiUtils.MM.deserialize("<red>右鍵 移除此節日獎勵物品</red>").decoration(TextDecoration.ITALIC, false));
                meta.lore(lore);
                item.setItemMeta(meta);
            }
            inv.setItem(i, item);
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        inv.setItem(45, GuiUtils.button(Material.OAK_DOOR, "<yellow>返回節日列表</yellow>", List.of()));
        inv.setItem(46, GuiUtils.button(h.enabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                h.enabled() ? "<green>狀態：已啟用</green>" : "<red>狀態：已停用</red>",
                List.of("<gray>點擊切換啟用狀態")));
        inv.setItem(47, GuiUtils.button(Material.NAME_TAG, "<yellow>節日顯示名稱</yellow>",
                List.of("<gray>目前：" + h.displayName(), "<green>點擊修改</green>")));
        inv.setItem(48, GuiUtils.button(Material.CLOCK, "<aqua>活動日期區間</aqua>",
                List.of(
                        "<gray>開始日期：<yellow>" + h.startDate() + "</yellow>",
                        "<gray>結束日期：<yellow>" + h.endDate() + "</yellow>",
                        "<aqua>左鍵</aqua> <gray>設定開始日期 (MM-dd)</gray>",
                        "<aqua>右鍵</aqua> <gray>設定結束日期 (MM-dd)</gray>"
                )));
        inv.setItem(49, GuiUtils.button(Material.REPEATER, "<gold>領取頻率模式</gold>",
                List.of(
                        "<gray>目前：<white>" + (h.oncePerEvent() ? "整個活動限領一次" : "活動期間每日可領") + "</white>",
                        "<gray>點擊切換"
                )));
        inv.setItem(50, GuiUtils.button(Material.ENDER_CHEST, "<gold>綁定禮包 (" + h.packs().size() + ")</gold>",
                List.of("<gray>點擊開啟禮包勾選器")));
        inv.setItem(51, GuiUtils.button(Material.CHEST, "<light_purple>綁定禮物盒 (" + h.giftBoxes().size() + ")</light_purple>",
                List.of("<gray>點擊開啟禮物盒勾選器")));
        inv.setItem(52, GuiUtils.button(Material.COMMAND_BLOCK, "<gold>指令獎勵編輯 (" + h.commands().size() + ")</gold>",
                List.of("<gray>點擊管理此節日的執行指令")));
        inv.setItem(53, GuiUtils.button(Material.TNT, "<red>刪除此節日</red>", List.of("<red>點擊後於聊天室確認刪除</red>")));
        player.openInventory(inv);
    }

    public void handleListClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        event.setCancelled(true);
        int slot = event.getRawSlot();
        int page = holder.getPage();

        if (slot == 45 && page > 0) {
            openList(player, page - 1);
        } else if (slot == 48) {
            coordinator.openMain(player);
        } else if (slot == 50) {
            coordinator.getPromptManager().prompt(player, "請輸入新節日 ID（僅限英數與底線，例如 christmas）：", input -> {
                String id = input.replaceAll("[^a-zA-Z0-9_-]", "");
                if (id.isEmpty()) {
                    openList(player, page);
                    return;
                }
                if (coordinator.getHolidayManager().getHoliday(id) == null) {
                    coordinator.getHolidayManager().createHoliday(id);
                }
                openEdit(player, id);
            }, () -> openList(player, page));
        } else if (slot == 53) {
            openList(player, page + 1);
        } else if (slot >= 0 && slot < 45) {
            List<HolidayEvent> all = new ArrayList<>(coordinator.getHolidayManager().getAllHolidays());
            int idx = page * 45 + slot;
            if (idx < all.size()) {
                openEdit(player, all.get(idx).id());
            }
        }
    }

    public void handleEditClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        String holidayId = holder.getTargetId();
        HolidayEvent h = coordinator.getHolidayManager().getHoliday(holidayId);
        if (h == null) {
            event.setCancelled(true);
            openList(player, 0);
            return;
        }

        int rawSlot = event.getRawSlot();
        if (rawSlot >= 54) {
            if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
                event.setCancelled(true);
                return;
            }
            if (event.isShiftClick()) {
                event.setCancelled(true);
                ItemStack clicked = event.getCurrentItem();
                List<String> items = new ArrayList<>(h.itemsBase64());
                if (clicked != null && !clicked.getType().isAir() && items.size() < 45) {
                    String b64 = ItemSerializer.toBase64(clicked);
                    if (b64 != null) {
                        items.add(b64);
                        saveItems(h, items);
                        event.setCurrentItem(null);
                        openEdit(player, holidayId);
                    }
                }
            }
            return;
        }

        event.setCancelled(true);
        switch (rawSlot) {
            case 45 -> openList(player, 0);
            case 46 -> {
                coordinator.getHolidayManager().saveHoliday(new HolidayEvent(
                        h.id(), !h.enabled(), h.displayName(), h.startDate(), h.endDate(), h.oncePerEvent(),
                        h.itemsBase64(), h.packs(), h.giftBoxes(), h.commands()));
                openEdit(player, holidayId);
            }
            case 47 -> coordinator.getPromptManager().prompt(player, "請輸入節日顯示名稱（支援 MiniMessage）：", input -> {
                HolidayEvent cur = coordinator.getHolidayManager().getHoliday(holidayId);
                if (cur != null) {
                    coordinator.getHolidayManager().saveHoliday(new HolidayEvent(
                            cur.id(), cur.enabled(), input, cur.startDate(), cur.endDate(), cur.oncePerEvent(),
                            cur.itemsBase64(), cur.packs(), cur.giftBoxes(), cur.commands()));
                }
                openEdit(player, holidayId);
            }, () -> openEdit(player, holidayId));
            case 48 -> {
                boolean editStart = event.isLeftClick();
                coordinator.getPromptManager().prompt(player, editStart ? "請輸入開始日期（格式 MM-dd，如 12-24）：" : "請輸入結束日期（格式 MM-dd，如 12-26）：", input -> {
                    HolidayEvent cur = coordinator.getHolidayManager().getHoliday(holidayId);
                    if (cur != null && HolidayEvent.parseMonthDay(input) != null) {
                        coordinator.getHolidayManager().saveHoliday(new HolidayEvent(
                                cur.id(), cur.enabled(), cur.displayName(),
                                editStart ? input.trim() : cur.startDate(),
                                editStart ? cur.endDate() : input.trim(),
                                cur.oncePerEvent(), cur.itemsBase64(), cur.packs(), cur.giftBoxes(), cur.commands()));
                    }
                    openEdit(player, holidayId);
                }, () -> openEdit(player, holidayId));
            }
            case 49 -> {
                coordinator.getHolidayManager().saveHoliday(new HolidayEvent(
                        h.id(), h.enabled(), h.displayName(), h.startDate(), h.endDate(), !h.oncePerEvent(),
                        h.itemsBase64(), h.packs(), h.giftBoxes(), h.commands()));
                openEdit(player, holidayId);
            }
            case 50 -> coordinator.openSelector(player, "holiday:" + holidayId, "packs", 0);
            case 51 -> coordinator.openSelector(player, "holiday:" + holidayId, "gift-boxes", 0);
            case 52 -> coordinator.openCommandList(player, "holiday:" + holidayId);
            case 53 -> coordinator.getPromptManager().prompt(player, "請輸入 confirm 確認刪除此節日活動：", input -> {
                if ("confirm".equalsIgnoreCase(input.trim())) {
                    coordinator.getHolidayManager().deleteHoliday(holidayId);
                    openList(player, 0);
                } else {
                    openEdit(player, holidayId);
                }
            }, () -> openEdit(player, holidayId));
            default -> {
                if (rawSlot >= 0 && rawSlot < 45) {
                    List<String> items = new ArrayList<>(h.itemsBase64());
                    if (rawSlot < items.size() && event.isRightClick()) {
                        items.remove(rawSlot);
                        saveItems(h, items);
                        openEdit(player, holidayId);
                    } else if (rawSlot >= items.size()) {
                        ItemStack cursor = event.getCursor();
                        if (cursor != null && !cursor.getType().isAir() && items.size() < 45) {
                            String b64 = ItemSerializer.toBase64(cursor);
                            if (b64 != null) {
                                items.add(b64);
                                saveItems(h, items);
                                event.getView().setCursor(null);
                                openEdit(player, holidayId);
                            }
                        }
                    }
                }
            }
        }
    }

    private void saveItems(HolidayEvent h, List<String> items) {
        coordinator.getHolidayManager().saveHoliday(new HolidayEvent(
                h.id(), h.enabled(), h.displayName(), h.startDate(), h.endDate(), h.oncePerEvent(),
                items, h.packs(), h.giftBoxes(), h.commands()));
    }
}
