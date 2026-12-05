package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.checkin.CheckInManager;
import dev.avery.acheckin.checkin.HolidayEvent;
import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.ItemSerializer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 節日特殊簽到管理面板（列表、日期設定、無損 NBT 節日物品編輯與今日節日全幅推播）。
 */
public class AdminHolidayMenu {
    private static final int LIST_PAGE_SIZE = 45;
    private static final int EDIT_ITEM_SLOTS = 36;
    private static final Pattern SAFE_ID = Pattern.compile("^[a-zA-Z0-9_-]+$");
    private final AdminPanelCoordinator coordinator;

    public AdminHolidayMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public void openList(Player player, int page) {
        MessageManager mm = coordinator.getMessageManager();
        List<HolidayEvent> all = new ArrayList<>(coordinator.getHolidayManager().getAllHolidays());
        int totalPages = Math.max(1, (int) Math.ceil(all.size() / (double) LIST_PAGE_SIZE));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.HOLIDAY_LIST, "", "", safePage,
                AdminGuiHolder.ContentEditMode.WEIGHT, safePage, "");
        Inventory inv = Bukkit.createInventory(holder, 54, mm.get("admin-gui.holiday-list-title"));
        holder.setInventory(inv);

        int start = safePage * LIST_PAGE_SIZE;
        for (int i = 0; i < LIST_PAGE_SIZE && start + i < all.size(); i++) {
            HolidayEvent h = all.get(start + i);
            String modeText = mm.getPlain(h.oncePerEvent() ? "admin-gui.holiday-mode-once" : "admin-gui.holiday-mode-daily", Map.of());
            Component title = mm.get(h.enabled() ? "admin-gui.holiday-list-item-on" : "admin-gui.holiday-list-item-off",
                    Map.of("%id%", h.id()));
            List<Component> lore = GuiUtils.parseLoreList(mm, "admin-gui.holiday-list-item-lore", Map.of(
                    "%start%", h.startDate(),
                    "%end%", h.endDate(),
                    "%mode%", modeText,
                    "%items%", String.valueOf(h.itemsBase64().size()),
                    "%packs%", String.valueOf(h.packs().size()),
                    "%boxes%", String.valueOf(h.giftBoxes().size())
            ), Map.of("%display%", GuiUtils.safeUserComponent(h.displayName())));
            inv.setItem(i, GuiUtils.button(h.enabled() ? Material.FIREWORK_ROCKET : Material.GUNPOWDER, title, lore));
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        if (safePage > 0) {
            inv.setItem(45, GuiUtils.button(Material.ARROW, mm.get("admin-gui.prev-page"), List.of()));
        }
        inv.setItem(47, GuiUtils.button(Material.OAK_DOOR, mm.get("admin-gui.back-main"), List.of()));
        inv.setItem(49, GuiUtils.langButton(mm, Material.PAPER,
                "admin-gui.page-info", Map.of("%page%", String.valueOf(safePage + 1), "%total%", String.valueOf(totalPages)),
                "admin-gui.page-info-lore", Map.of("%count%", String.valueOf(all.size()))));
        inv.setItem(51, GuiUtils.langButton(mm, Material.EMERALD,
                "admin-gui.holiday-create-name", Map.of(),
                "admin-gui.holiday-create-lore", Map.of()));
        if (start + LIST_PAGE_SIZE < all.size()) {
            inv.setItem(53, GuiUtils.button(Material.ARROW, mm.get("admin-gui.next-page"), List.of()));
        }
        player.openInventory(inv);
    }

    public void openEdit(Player player, String holidayId) {
        openEdit(player, holidayId, 0);
    }

    public void openEdit(Player player, String holidayId, int returnListPage) {
        HolidayEvent h = coordinator.getHolidayManager().getHoliday(holidayId);
        if (h == null) {
            openList(player, returnListPage);
            return;
        }
        MessageManager mm = coordinator.getMessageManager();
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.HOLIDAY_EDIT, holidayId, "", 0,
                AdminGuiHolder.ContentEditMode.WEIGHT, returnListPage, "");
        Inventory inv = Bukkit.createInventory(holder, 54,
                mm.get("admin-gui.holiday-edit-title", Map.of("%holiday%", holidayId)));
        holder.setInventory(inv);

        List<String> items = h.itemsBase64();
        for (int i = 0; i < EDIT_ITEM_SLOTS && i < items.size(); i++) {
            ItemStack item = ItemSerializer.fromBase64(items.get(i));
            if (item == null || item.getType().isAir()) {
                inv.setItem(i, GuiUtils.langButton(mm, Material.BARRIER,
                        "admin-gui.invalid-item-title", Map.of(),
                        "admin-gui.invalid-item-lore", Map.of()));
                continue;
            }
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(Component.empty());
                lore.add(GuiUtils.noItalic(mm.get("admin-gui.holiday-item-remove-hint")));
                meta.lore(lore);
                item.setItemMeta(meta);
            }
            inv.setItem(i, item);
        }

        GuiUtils.fillRow(inv, 36, Material.GRAY_STAINED_GLASS_PANE);
        boolean activeToday = h.enabled() && h.isActiveOn(LocalDate.now(ZoneOffset.UTC));
        String activeStatus = mm.getPlain(activeToday ? "admin-gui.holiday-active-today-yes" : "admin-gui.holiday-active-today-no", Map.of());
        inv.setItem(40, GuiUtils.langButton(mm, Material.BELL,
                "admin-gui.holiday-broadcast-name", Map.of(),
                "admin-gui.holiday-broadcast-lore", Map.of("%status%", activeStatus)));
        inv.setItem(44, GuiUtils.langButton(mm, Material.PAPER,
                "admin-gui.holiday-help-name", Map.of(),
                "admin-gui.holiday-help-lore", Map.of()));

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        inv.setItem(45, GuiUtils.button(Material.OAK_DOOR, mm.get("admin-gui.back-list"), List.of()));
        inv.setItem(46, GuiUtils.langButton(mm, h.enabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                h.enabled() ? "admin-gui.holiday-status-on" : "admin-gui.holiday-status-off", Map.of(),
                "admin-gui.click-toggle-lore", Map.of()));
        inv.setItem(47, GuiUtils.langButton(mm, Material.NAME_TAG,
                "admin-gui.holiday-display-name", Map.of(), Map.of(),
                "admin-gui.holiday-display-lore", Map.of(),
                Map.of("%display%", GuiUtils.safeUserComponent(h.displayName()))));
        inv.setItem(48, GuiUtils.langButton(mm, Material.CLOCK,
                "admin-gui.holiday-dates-name", Map.of(),
                "admin-gui.holiday-dates-lore", Map.of("%start%", h.startDate(), "%end%", h.endDate())));
        String modeLabel = mm.getPlain(h.oncePerEvent() ? "admin-gui.holiday-mode-once-detail" : "admin-gui.holiday-mode-daily-detail", Map.of());
        inv.setItem(49, GuiUtils.langButton(mm, Material.REPEATER,
                "admin-gui.holiday-freq-name", Map.of(),
                "admin-gui.holiday-freq-lore", Map.of("%mode%", modeLabel)));
        inv.setItem(50, buildBoundButton(mm, Material.ENDER_CHEST, "admin-gui.bind-packs-name",
                "admin-gui.bind-packs-lore", h.packs()));
        inv.setItem(51, buildBoundButton(mm, Material.CHEST, "admin-gui.bind-boxes-name",
                "admin-gui.bind-boxes-lore", h.giftBoxes()));
        inv.setItem(52, GuiUtils.langButton(mm, Material.COMMAND_BLOCK,
                "admin-gui.edit-commands-name", Map.of("%count%", String.valueOf(h.commands().size())),
                "admin-gui.edit-commands-lore", Map.of()));
        inv.setItem(53, GuiUtils.langButton(mm, Material.TNT,
                "admin-gui.holiday-delete-name", Map.of(),
                "admin-gui.holiday-delete-lore", Map.of()));
        player.openInventory(inv);
    }

    public void handleListClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        event.setCancelled(true);
        if (!GuiUtils.isLeftOrRight(event.getClick())) return;

        int slot = event.getRawSlot();
        int page = holder.getPage();
        List<HolidayEvent> all = new ArrayList<>(coordinator.getHolidayManager().getAllHolidays());
        MessageManager mm = coordinator.getMessageManager();

        if (slot == 45 && page > 0) {
            openList(player, page - 1);
        } else if (slot == 47) {
            coordinator.openMain(player);
        } else if (slot == 51) {
            coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-new-holiday-id", Map.of()), input -> {
                String id = input.trim();
                if (!SAFE_ID.matcher(id).matches()) {
                    return mm.getPlain("admin-gui.err-invalid-id", Map.of());
                }
                if (coordinator.getHolidayManager().getHoliday(id) != null) {
                    return mm.getPlain("admin-gui.err-duplicate-id", Map.of("%id%", id));
                }
                HolidayEvent created = coordinator.getHolidayManager().createHoliday(id);
                coordinator.notifyHolidayIfActiveToday(created);
                openEdit(player, id, page);
                return null;
            }, () -> openList(player, page));
        } else if (slot == 53 && (page + 1) * LIST_PAGE_SIZE < all.size()) {
            openList(player, page + 1);
        } else if (slot >= 0 && slot < LIST_PAGE_SIZE) {
            int idx = page * LIST_PAGE_SIZE + slot;
            if (idx < all.size()) {
                openEdit(player, all.get(idx).id(), page);
            }
        }
    }

    public void handleEditClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        String holidayId = holder.getTargetId();
        int returnListPage = holder.getReturnListPage();
        HolidayEvent h = coordinator.getHolidayManager().getHoliday(holidayId);
        if (h == null) {
            event.setCancelled(true);
            openList(player, returnListPage);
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
                if (clicked != null && !clicked.getType().isAir() && items.size() < EDIT_ITEM_SLOTS) {
                    String b64 = ItemSerializer.toBase64(clicked);
                    if (b64 != null) {
                        items.add(b64);
                        HolidayEvent updated = saveItems(h, items);
                        coordinator.notifyHolidayIfActiveToday(updated);
                        event.setCurrentItem(null);
                        openEdit(player, holidayId, returnListPage);
                    }
                }
            }
            return;
        }

        event.setCancelled(true);
        ClickType click = event.getClick();
        if (!GuiUtils.isLeftOrRight(click)) return;
        MessageManager mm = coordinator.getMessageManager();

        switch (rawSlot) {
            case 40 -> handleManualBroadcast(player, h, click);
            case 45 -> openList(player, returnListPage);
            case 46 -> {
                boolean nextEnabled = !h.enabled();
                HolidayEvent updated = new HolidayEvent(
                        h.id(), nextEnabled, h.displayName(), h.startDate(), h.endDate(), h.oncePerEvent(),
                        h.itemsBase64(), h.packs(), h.giftBoxes(), h.commands());
                coordinator.getHolidayManager().saveHoliday(updated);
                if (nextEnabled) {
                    coordinator.notifyHolidayIfActiveToday(updated);
                }
                openEdit(player, holidayId, returnListPage);
            }
            case 47 -> coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-holiday-display", Map.of()), input -> {
                if (input.trim().isEmpty()) {
                    return mm.getPlain("admin-gui.err-empty-text", Map.of());
                }
                HolidayEvent cur = coordinator.getHolidayManager().getHoliday(holidayId);
                if (cur != null) {
                    coordinator.getHolidayManager().saveHoliday(new HolidayEvent(
                            cur.id(), cur.enabled(), input, cur.startDate(), cur.endDate(), cur.oncePerEvent(),
                            cur.itemsBase64(), cur.packs(), cur.giftBoxes(), cur.commands()));
                }
                openEdit(player, holidayId, returnListPage);
                return null;
            }, () -> openEdit(player, holidayId, returnListPage));
            case 48 -> {
                boolean editStart = click.isLeftClick();
                String promptKey = editStart ? "admin-gui.prompt-holiday-start-date" : "admin-gui.prompt-holiday-end-date";
                coordinator.getPromptManager().promptValidated(player, mm.getPlain(promptKey, Map.of()), input -> {
                    if (HolidayEvent.parseMonthDay(input) == null) {
                        return mm.getPlain("admin-gui.err-invalid-date", Map.of());
                    }
                    HolidayEvent cur = coordinator.getHolidayManager().getHoliday(holidayId);
                    if (cur != null) {
                        HolidayEvent updated = new HolidayEvent(
                                cur.id(), cur.enabled(), cur.displayName(),
                                editStart ? input.trim() : cur.startDate(),
                                editStart ? cur.endDate() : input.trim(),
                                cur.oncePerEvent(), cur.itemsBase64(), cur.packs(), cur.giftBoxes(), cur.commands());
                        coordinator.getHolidayManager().saveHoliday(updated);
                        coordinator.notifyHolidayIfActiveToday(updated);
                    }
                    openEdit(player, holidayId, returnListPage);
                    return null;
                }, () -> openEdit(player, holidayId, returnListPage));
            }
            case 49 -> {
                coordinator.getHolidayManager().saveHoliday(new HolidayEvent(
                        h.id(), h.enabled(), h.displayName(), h.startDate(), h.endDate(), !h.oncePerEvent(),
                        h.itemsBase64(), h.packs(), h.giftBoxes(), h.commands()));
                openEdit(player, holidayId, returnListPage);
            }
            case 50 -> coordinator.openSelector(player, "holiday:" + holidayId, "packs", 0, returnListPage);
            case 51 -> coordinator.openSelector(player, "holiday:" + holidayId, "gift-boxes", 0, returnListPage);
            case 52 -> coordinator.openCommandList(player, "holiday:" + holidayId, 0, returnListPage);
            case 53 -> coordinator.getPromptManager().promptValidated(player,
                    mm.getPlain("admin-gui.prompt-confirm-delete-holiday", Map.of("%holiday%", holidayId)),
                    input -> {
                        if (!"confirm".equalsIgnoreCase(input.trim())) {
                            return mm.getPlain("admin-gui.err-confirm-required", Map.of());
                        }
                        coordinator.getHolidayManager().deleteHoliday(holidayId);
                        openList(player, returnListPage);
                        return null;
                    }, () -> openEdit(player, holidayId, returnListPage));
            default -> {
                if (rawSlot >= 0 && rawSlot < EDIT_ITEM_SLOTS) {
                    List<String> items = new ArrayList<>(h.itemsBase64());
                    if (rawSlot < items.size() && click.isRightClick()) {
                        items.remove(rawSlot);
                        HolidayEvent updated = saveItems(h, items);
                        coordinator.notifyHolidayIfActiveToday(updated);
                        openEdit(player, holidayId, returnListPage);
                    } else if (rawSlot >= items.size() && click.isLeftClick()) {
                        ItemStack cursor = event.getCursor();
                        if (cursor != null && !cursor.getType().isAir() && items.size() < EDIT_ITEM_SLOTS) {
                            String b64 = ItemSerializer.toBase64(cursor);
                            if (b64 != null) {
                                items.add(b64);
                                HolidayEvent updated = saveItems(h, items);
                                coordinator.notifyHolidayIfActiveToday(updated);
                                event.getView().setCursor(null);
                                openEdit(player, holidayId, returnListPage);
                            }
                        }
                    }
                }
            }
        }
    }

    private void handleManualBroadcast(Player player, HolidayEvent h, ClickType click) {
        MessageManager mm = coordinator.getMessageManager();
        CheckInManager checkInManager = coordinator.getCheckInManager();
        if (checkInManager == null) {
            mm.send(player, "admin-gui.holiday-broadcast-unavailable");
            return;
        }
        if (!coordinator.getConfigManager().isCheckInEnabled()) {
            mm.send(player, "admin-gui.holiday-broadcast-checkin-disabled");
            return;
        }
        boolean activeToday = h.enabled() && h.isActiveOn(LocalDate.now(ZoneOffset.UTC));
        if (!activeToday && click != ClickType.SHIFT_LEFT) {
            mm.send(player, "admin-gui.holiday-broadcast-not-active");
            return;
        }
        String titleName = (h.displayName() != null && !h.displayName().isBlank()) ? h.displayName() : h.id();
        checkInManager.broadcastTodayCheckInTitle(titleName);
        mm.send(player, "admin-gui.holiday-broadcast-sent",
                Map.of(),
                Map.of("%holiday%", GuiUtils.safeUserComponent(titleName)));
    }

    private ItemStack buildBoundButton(MessageManager mm, Material mat, String nameKey, String loreKey, List<String> boundIds) {
        Component name = mm.get(nameKey, Map.of("%count%", String.valueOf(boundIds.size())));
        List<Component> lore = new ArrayList<>();
        if (boundIds.isEmpty()) {
            lore.add(GuiUtils.noItalic(mm.get("admin-gui.none-bound")));
        } else {
            int limit = Math.min(3, boundIds.size());
            for (int i = 0; i < limit; i++) {
                lore.add(GuiUtils.noItalic(mm.get("admin-gui.bound-preview-entry", Map.of("%id%", boundIds.get(i)))));
            }
            if (boundIds.size() > 3) {
                lore.add(GuiUtils.noItalic(mm.get("admin-gui.bound-more", Map.of("%count%", String.valueOf(boundIds.size())))));
            }
        }
        lore.add(Component.empty());
        lore.addAll(GuiUtils.parseLoreList(mm, loreKey, Map.of(), Map.of()));
        return GuiUtils.button(mat, name, lore);
    }

    private HolidayEvent saveItems(HolidayEvent h, List<String> items) {
        HolidayEvent updated = new HolidayEvent(
                h.id(), h.enabled(), h.displayName(), h.startDate(), h.endDate(), h.oncePerEvent(),
                items, h.packs(), h.giftBoxes(), h.commands());
        coordinator.getHolidayManager().saveHoliday(updated);
        return updated;
    }
}
