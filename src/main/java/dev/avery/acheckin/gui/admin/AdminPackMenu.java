package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.economy.CurrencyType;
import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.ItemSerializer;
import dev.avery.acheckin.pack.LimitFormulaEvaluator;
import dev.avery.acheckin.pack.PackEntry;
import dev.avery.acheckin.pack.PackMode;
import dev.avery.acheckin.pack.RandomPack;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 禮包與獎勵箱管理面板（列表、設定、預覽模擬、無損 NBT 內容物排序與權重編輯箱）。
 */
public class AdminPackMenu {
    private static final int PAGE_SIZE = 45;
    private static final Pattern SAFE_ID = Pattern.compile("^[a-zA-Z0-9_-]+$");
    private final AdminPanelCoordinator coordinator;
    private final AdminPackCostMenu costMenu;

    public AdminPackMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
        this.costMenu = new AdminPackCostMenu(coordinator);
    }

    public AdminPackCostMenu costMenu() {
        return costMenu;
    }

    public void openList(Player player, int page) {
        MessageManager mm = coordinator.getMessageManager();
        List<RandomPack> all = new ArrayList<>(coordinator.getPackManager().getAllPacks());
        int totalPages = Math.max(1, (int) Math.ceil(all.size() / (double) PAGE_SIZE));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.PACK_LIST, "", "", safePage,
                AdminGuiHolder.ContentEditMode.WEIGHT, safePage, "");
        Inventory inv = Bukkit.createInventory(holder, 54, mm.get("admin-gui.pack-list-title"));
        holder.setInventory(inv);

        boolean isZh = mm.isZh();
        int start = safePage * PAGE_SIZE;
        for (int i = 0; i < PAGE_SIZE && start + i < all.size(); i++) {
            RandomPack pack = all.get(start + i);
            String priceText = pack.price() > 0
                    ? coordinator.getEconomyService().formatPrice(pack.currency(), pack.price(), isZh)
                    : mm.getPlain("admin-gui.pack-not-listed", Map.of());
            Component title = mm.get("admin-gui.pack-list-item-name", Map.of("%id%", pack.id()));
            List<Component> lore = GuiUtils.parseLoreList(mm, "admin-gui.pack-list-item-lore", Map.of(
                    "%mode%", pack.mode().getLabel(isZh),
                    "%entries%", String.valueOf(pack.entries().size()),
                    "%weight%", GuiUtils.formatWeight(pack.totalWeight()),
                    "%price%", priceText
            ), Map.of("%display%", GuiUtils.safeUserComponent(pack.displayName())));
            inv.setItem(i, GuiUtils.button(GuiUtils.buildPackIcon(pack), title, lore));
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
                "admin-gui.pack-create-name", Map.of(),
                "admin-gui.pack-create-lore", Map.of()));
        if (start + PAGE_SIZE < all.size()) {
            inv.setItem(53, GuiUtils.button(Material.ARROW, mm.get("admin-gui.next-page"), List.of()));
        }
        player.openInventory(inv);
    }

    public void openEdit(Player player, String packId) {
        openEdit(player, packId, 0);
    }

    public void openEdit(Player player, String packId, int returnListPage) {
        MessageManager mm = coordinator.getMessageManager();
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null) {
            mm.send(player, "admin-gui.pack-not-found", Map.of("%pack%", packId));
            openList(player, returnListPage);
            return;
        }
        boolean isZh = mm.isZh();
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.PACK_EDIT, packId, "", 0,
                AdminGuiHolder.ContentEditMode.WEIGHT, returnListPage, "");
        Inventory inv = Bukkit.createInventory(holder, 27,
                mm.get("admin-gui.pack-edit-title", Map.of("%pack%", packId)));
        holder.setInventory(inv);
        GuiUtils.fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        inv.setItem(10, GuiUtils.langButton(mm, Material.CHEST,
                "admin-gui.pack-edit-contents-name", Map.of(),
                "admin-gui.pack-edit-contents-lore", Map.of("%count%", String.valueOf(pack.entries().size()))));

        inv.setItem(11, GuiUtils.langButton(mm, Material.NAME_TAG,
                "admin-gui.pack-edit-display-name", Map.of(), Map.of(),
                "admin-gui.pack-edit-display-lore", Map.of(),
                Map.of("%display%", GuiUtils.safeUserComponent(pack.displayName()))));

        boolean hasCustomApp = pack.appearanceItemBase64() != null && !pack.appearanceItemBase64().isBlank();
        String appDesc = hasCustomApp
                ? mm.getPlain("admin-gui.pack-app-custom-nbt", Map.of())
                : pack.appearanceMaterial();
        inv.setItem(12, GuiUtils.button(
                GuiUtils.buildPackIcon(pack),
                mm.get("admin-gui.pack-edit-app-name"),
                GuiUtils.parseLoreList(mm, "admin-gui.pack-edit-app-lore", Map.of("%appearance%", appDesc), Map.of())));

        String expireText = pack.expireHours() <= 0
                ? mm.getPlain("admin-gui.unit-permanent", Map.of())
                : mm.getPlain("admin-gui.unit-hours", Map.of("%value%", String.valueOf(pack.expireHours())));
        inv.setItem(13, GuiUtils.langButton(mm, Material.CLOCK,
                "admin-gui.pack-edit-expire-name", Map.of(),
                "admin-gui.pack-edit-expire-lore", Map.of("%expire%", expireText)));

        inv.setItem(14, GuiUtils.langButton(mm, Material.GOLD_NUGGET,
                "admin-gui.pack-edit-currency-name", Map.of(),
                "admin-gui.pack-edit-currency-lore", Map.of("%currency%", pack.currency().getLabel(isZh))));

        String priceText = pack.price() <= 0
                ? mm.getPlain("admin-gui.pack-price-unlisted", Map.of())
                : coordinator.getEconomyService().formatPrice(pack.currency(), pack.price(), isZh);
        inv.setItem(15, GuiUtils.langButton(mm, Material.EMERALD,
                "admin-gui.pack-edit-price-name", Map.of(),
                "admin-gui.pack-edit-price-lore", Map.of("%price%", priceText)));

        String dailyExpr = pack.effectiveDailyLimitExpression();
        String dailyLim;
        if (!pack.hasDailyLimit()) {
            dailyLim = mm.getPlain("admin-gui.unit-unlimited", Map.of());
        } else if (LimitFormulaEvaluator.isStaticInteger(dailyExpr)) {
            dailyLim = mm.getPlain("admin-gui.unit-times", Map.of("%value%", dailyExpr));
        } else {
            dailyLim = dailyExpr;
        }
        String totalLim = pack.totalLimit() <= 0
                ? mm.getPlain("admin-gui.unit-unlimited", Map.of())
                : mm.getPlain("admin-gui.unit-times", Map.of("%value%", String.valueOf(pack.totalLimit())));
        inv.setItem(16, GuiUtils.langButton(mm, Material.HOPPER,
                "admin-gui.pack-edit-limit-name", Map.of(),
                "admin-gui.pack-edit-limit-lore", Map.of("%daily%", dailyLim, "%total%", totalLim)));

        inv.setItem(19, GuiUtils.langButton(mm, Material.BARREL,
                "admin-gui.pack-edit-cost-items-name", Map.of(),
                "admin-gui.pack-edit-cost-items-lore", Map.of("%count%", String.valueOf(pack.costItems().size()))));

        inv.setItem(20, GuiUtils.langButton(mm, Material.COMPARATOR,
                "admin-gui.pack-edit-mode-name", Map.of(),
                "admin-gui.pack-edit-mode-lore", Map.of("%mode%", pack.mode().getLabel(isZh))));

        inv.setItem(22, GuiUtils.button(Material.OAK_DOOR, mm.get("admin-gui.back-list"), List.of()));

        inv.setItem(23, GuiUtils.langButton(mm, Material.ENDER_EYE,
                "admin-gui.pack-edit-preview-name", Map.of(),
                "admin-gui.pack-edit-preview-lore", Map.of()));

        inv.setItem(25, GuiUtils.langButton(mm, Material.TNT,
                "admin-gui.pack-edit-delete-name", Map.of(),
                "admin-gui.pack-edit-delete-lore", Map.of()));

        player.openInventory(inv);
    }

    public void openContents(Player player, String packId, AdminGuiHolder.ContentEditMode mode) {
        openContents(player, packId, mode, 0);
    }

    public void openContents(Player player, String packId, AdminGuiHolder.ContentEditMode mode, int returnListPage) {
        MessageManager mm = coordinator.getMessageManager();
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null) {
            mm.send(player, "admin-gui.pack-not-found", Map.of("%pack%", packId));
            openList(player, returnListPage);
            return;
        }
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.PACK_CONTENTS, packId, "", 0,
                mode, returnListPage, "");
        Inventory inv = Bukkit.createInventory(holder, 54,
                mm.get("admin-gui.pack-contents-title", Map.of("%pack%", packId)));
        holder.setInventory(inv);

        List<PackEntry> entries = pack.entries();
        for (int i = 0; i < PAGE_SIZE && i < entries.size(); i++) {
            PackEntry entry = entries.get(i);
            ItemStack display = entry.buildItemStack(GuiUtils.MM);
            ItemMeta meta = display.getItemMeta();
            if (meta != null) {
                List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                double pct = pack.totalWeight() > 0 ? (entry.weight() / pack.totalWeight()) * 100.0 : 0.0;
                lore.add(Component.empty());
                if (pack.mode() == PackMode.ALL) {
                    lore.add(GuiUtils.noItalic(mm.get("admin-gui.pack-entry-weight-fixed",
                            Map.of("%weight%", GuiUtils.formatWeight(entry.weight())))));
                } else {
                    lore.add(GuiUtils.noItalic(mm.get("admin-gui.pack-entry-weight-chance",
                            Map.of("%weight%", GuiUtils.formatWeight(entry.weight()),
                                    "%chance%", String.format("%.2f", pct)))));
                }
                lore.add(GuiUtils.noItalic(mm.get("admin-gui.pack-entry-amount-line",
                        Map.of("%amount%", String.valueOf(entry.amount())))));
                if (!entry.commands().isEmpty()) {
                    lore.add(GuiUtils.noItalic(mm.get("admin-gui.pack-entry-cmds-line",
                            Map.of("%count%", String.valueOf(entry.commands().size())))));
                }
                String hintKey = switch (mode) {
                    case WEIGHT -> "admin-gui.pack-mode-hint-weight";
                    case AMOUNT -> "admin-gui.pack-mode-hint-amount";
                    case DETAILS -> "admin-gui.pack-mode-hint-details";
                    case REORDER -> "admin-gui.pack-mode-hint-reorder";
                    case DELETE -> "admin-gui.pack-mode-hint-delete";
                };
                lore.add(GuiUtils.noItalic(mm.get(hintKey)));
                meta.lore(lore);
                display.setItemMeta(meta);
            }
            inv.setItem(i, display);
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        inv.setItem(45, GuiUtils.button(Material.OAK_DOOR, mm.get("admin-gui.back-pack-edit"), List.of()));
        Material modeMat = switch (mode) {
            case WEIGHT -> Material.ANVIL;
            case AMOUNT -> Material.CHEST_MINECART;
            case DETAILS -> Material.WRITABLE_BOOK;
            case REORDER -> Material.PISTON;
            case DELETE -> Material.TNT;
        };
        String modeTitleKey = switch (mode) {
            case WEIGHT -> "admin-gui.pack-mode-title-weight";
            case AMOUNT -> "admin-gui.pack-mode-title-amount";
            case DETAILS -> "admin-gui.pack-mode-title-details";
            case REORDER -> "admin-gui.pack-mode-title-reorder";
            case DELETE -> "admin-gui.pack-mode-title-delete";
        };
        inv.setItem(49, GuiUtils.langButton(mm, modeMat,
                modeTitleKey, Map.of(),
                "admin-gui.pack-mode-switch-lore", Map.of()));
        inv.setItem(51, GuiUtils.langButton(mm, Material.COMMAND_BLOCK,
                "admin-gui.pack-add-cmd-entry-name", Map.of(),
                "admin-gui.pack-add-cmd-entry-lore", Map.of()));
        inv.setItem(53, GuiUtils.langButton(mm, Material.BOOK,
                "admin-gui.pack-stats-name", Map.of(),
                "admin-gui.pack-stats-lore", Map.of(
                        "%count%", String.valueOf(entries.size()),
                        "%weight%", GuiUtils.formatWeight(pack.totalWeight()))));
        player.openInventory(inv);
    }

    public void handleListClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        event.setCancelled(true);
        if (!GuiUtils.isLeftOrRight(event.getClick())) return;

        int slot = event.getRawSlot();
        int page = holder.getPage();
        List<RandomPack> all = new ArrayList<>(coordinator.getPackManager().getAllPacks());
        MessageManager mm = coordinator.getMessageManager();

        if (slot == 45 && page > 0) {
            openList(player, page - 1);
        } else if (slot == 47) {
            coordinator.openMain(player);
        } else if (slot == 51) {
            coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-new-pack-id", Map.of()),
                    input -> {
                        String id = input.trim();
                        if (!SAFE_ID.matcher(id).matches()) {
                            return mm.getPlain("admin-gui.err-invalid-id", Map.of());
                        }
                        if (coordinator.getPackManager().getPack(id) != null) {
                            return mm.getPlain("admin-gui.err-duplicate-id", Map.of("%id%", id));
                        }
                        coordinator.getPackManager().createPack(id);
                        openEdit(player, id, page);
                        return null;
                    },
                    () -> openList(player, page));
        } else if (slot == 53 && (page + 1) * PAGE_SIZE < all.size()) {
            openList(player, page + 1);
        } else if (slot >= 0 && slot < PAGE_SIZE) {
            int idx = page * PAGE_SIZE + slot;
            if (idx < all.size()) {
                openEdit(player, all.get(idx).id(), page);
            }
        }
    }

    public void handleEditClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        int rawSlot = event.getRawSlot();
        if (rawSlot >= 27) {
            if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR || event.isShiftClick()) {
                event.setCancelled(true);
            }
            return;
        }

        event.setCancelled(true);
        ClickType click = event.getClick();
        if (!GuiUtils.isLeftOrRight(click)) return;

        String packId = holder.getTargetId();
        int returnListPage = holder.getReturnListPage();
        MessageManager mm = coordinator.getMessageManager();
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null) {
            mm.send(player, "admin-gui.pack-not-found", Map.of("%pack%", packId));
            openList(player, returnListPage);
            return;
        }

        switch (rawSlot) {
            case 10 -> openContents(player, packId, AdminGuiHolder.ContentEditMode.WEIGHT, returnListPage);
            case 11 -> coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-pack-display", Map.of()),
                    input -> {
                        if (input.trim().isEmpty()) {
                            return mm.getPlain("admin-gui.err-empty-text", Map.of());
                        }
                        RandomPack cur = coordinator.getPackManager().getPack(packId);
                        if (cur != null) {
                            saveUpdatedPack(cur, input, cur.expireHours(), cur.appearanceItemBase64(),
                                    cur.price(), cur.currency(), cur.dailyLimit(), cur.totalLimit(), cur.entries());
                        }
                        openEdit(player, packId, returnListPage);
                        return null;
                    }, () -> openEdit(player, packId, returnListPage));
            case 12 -> {
                ItemStack cursor = event.getCursor();
                if (cursor != null && !cursor.getType().isAir()) {
                    String b64 = ItemSerializer.toBase64(ItemSerializer.cloneWithAmount(cursor, 1));
                    GuiUtils.returnCursorToInventory(player, event);
                    if (b64 != null) {
                        saveUpdatedPack(pack, pack.displayName(), pack.expireHours(), b64,
                                pack.price(), pack.currency(), pack.dailyLimit(), pack.totalLimit(), pack.entries());
                    }
                    openEdit(player, packId, returnListPage);
                } else if (click.isRightClick()) {
                    coordinator.getPackManager().clearAppearanceOverride(packId);
                    openEdit(player, packId, returnListPage);
                } else if (click.isLeftClick()) {
                    coordinator.openPackAppearance(player, packId, returnListPage);
                }
            }
            case 13 -> {
                if (click == ClickType.SHIFT_LEFT) {
                    coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-pack-expire", Map.of()),
                            input -> {
                                long hrs;
                                try {
                                    hrs = Long.parseLong(input.trim());
                                } catch (NumberFormatException e) {
                                    return mm.getPlain("admin-gui.err-invalid-number", Map.of());
                                }
                                if (hrs < 0) {
                                    return mm.getPlain("admin-gui.err-invalid-int-min", Map.of("%min%", "0"));
                                }
                                RandomPack cur = coordinator.getPackManager().getPack(packId);
                                if (cur != null) {
                                    saveUpdatedPack(cur, cur.displayName(), hrs, cur.appearanceItemBase64(),
                                            cur.price(), cur.currency(), cur.dailyLimit(), cur.totalLimit(), cur.entries());
                                }
                                openEdit(player, packId, returnListPage);
                                return null;
                            }, () -> openEdit(player, packId, returnListPage));
                } else {
                    long delta = click.isLeftClick() ? 1 : -1;
                    long next = Math.max(0, pack.expireHours() + delta);
                    saveUpdatedPack(pack, pack.displayName(), next, pack.appearanceItemBase64(),
                            pack.price(), pack.currency(), pack.dailyLimit(), pack.totalLimit(), pack.entries());
                    openEdit(player, packId, returnListPage);
                }
            }
            case 14 -> {
                saveUpdatedPack(pack, pack.displayName(), pack.expireHours(), pack.appearanceItemBase64(),
                        pack.price(), pack.currency().next(), pack.dailyLimit(), pack.totalLimit(), pack.entries());
                openEdit(player, packId, returnListPage);
            }
            case 15 -> {
                if (click == ClickType.SHIFT_LEFT) {
                    coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-pack-price", Map.of()),
                            input -> {
                                double p;
                                try {
                                    p = Double.parseDouble(input.trim());
                                } catch (NumberFormatException e) {
                                    return mm.getPlain("admin-gui.err-invalid-number", Map.of());
                                }
                                if (!Double.isFinite(p) || p < 0.0) {
                                    return mm.getPlain("admin-gui.err-invalid-double-min", Map.of("%min%", "0"));
                                }
                                RandomPack cur = coordinator.getPackManager().getPack(packId);
                                if (cur != null) {
                                    saveUpdatedPack(cur, cur.displayName(), cur.expireHours(), cur.appearanceItemBase64(),
                                            p, cur.currency(), cur.dailyLimit(), cur.totalLimit(), cur.entries());
                                }
                                openEdit(player, packId, returnListPage);
                                return null;
                            }, () -> openEdit(player, packId, returnListPage));
                } else {
                    double delta = click.isLeftClick() ? 10.0 : -10.0;
                    double next = Math.max(0.0, pack.price() + delta);
                    saveUpdatedPack(pack, pack.displayName(), pack.expireHours(), pack.appearanceItemBase64(),
                            next, pack.currency(), pack.dailyLimit(), pack.totalLimit(), pack.entries());
                    openEdit(player, packId, returnListPage);
                }
            }
            case 16 -> {
                boolean editDaily = click.isLeftClick();
                if (editDaily) {
                    coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-pack-daily-limit", Map.of()),
                            input -> {
                                String expr = input.trim();
                                if (!LimitFormulaEvaluator.isValidFormula(expr)) {
                                    return mm.getPlain("admin-gui.err-invalid-formula", Map.of());
                                }
                                RandomPack cur = coordinator.getPackManager().getPack(packId);
                                if (cur != null) {
                                    coordinator.getPackManager().savePack(cur.withDailyLimitFormula(expr));
                                }
                                openEdit(player, packId, returnListPage);
                                return null;
                            }, () -> openEdit(player, packId, returnListPage));
                } else {
                    coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-pack-total-limit", Map.of()),
                            input -> {
                                int val;
                                try {
                                    val = Integer.parseInt(input.trim());
                                } catch (NumberFormatException e) {
                                    return mm.getPlain("admin-gui.err-invalid-number", Map.of());
                                }
                                if (val < 0) {
                                    return mm.getPlain("admin-gui.err-invalid-int-min", Map.of("%min%", "0"));
                                }
                                RandomPack cur = coordinator.getPackManager().getPack(packId);
                                if (cur != null) {
                                    saveUpdatedPack(cur, cur.displayName(), cur.expireHours(), cur.appearanceItemBase64(),
                                            cur.price(), cur.currency(), cur.dailyLimit(), val, cur.entries());
                                }
                                openEdit(player, packId, returnListPage);
                                return null;
                            }, () -> openEdit(player, packId, returnListPage));
                }
            }
            case 19 -> costMenu.open(player, packId, AdminGuiHolder.CostItemEditMode.TOGGLE_MATCH, returnListPage);
            case 20 -> {
                saveUpdatedPack(pack, pack.displayName(), pack.mode().next(), pack.expireHours(), pack.appearanceItemBase64(),
                        pack.price(), pack.currency(), pack.dailyLimit(), pack.totalLimit(), pack.entries());
                openEdit(player, packId, returnListPage);
            }
            case 22 -> openList(player, returnListPage);
            case 23 -> {
                if (click.isRightClick()) {
                    coordinator.getPackManager().openPackDirect(player, packId, false);
                } else {
                    coordinator.getPackManager().openPreview(player, packId);
                }
            }
            case 25 -> coordinator.getPromptManager().promptValidated(player,
                    mm.getPlain("admin-gui.prompt-confirm-delete-pack", Map.of("%pack%", packId)),
                    input -> {
                        if (!"confirm".equalsIgnoreCase(input.trim())) {
                            return mm.getPlain("admin-gui.err-confirm-required", Map.of());
                        }
                        coordinator.getPackManager().deletePack(packId);
                        openList(player, returnListPage);
                        return null;
                    }, () -> openEdit(player, packId, returnListPage));
        }
    }

    public void handleContentsClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        String packId = holder.getTargetId();
        int returnListPage = holder.getReturnListPage();
        MessageManager mm = coordinator.getMessageManager();
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null) {
            event.setCancelled(true);
            mm.send(player, "admin-gui.pack-not-found", Map.of("%pack%", packId));
            openList(player, returnListPage);
            return;
        }

        int rawSlot = event.getRawSlot();
        AdminGuiHolder.ContentEditMode mode = holder.getContentEditMode();

        // 點擊下方玩家背包：允許直接拿取物品，或 Shift+點擊直接放進獎勵箱並依堆疊數量設為權重
        if (rawSlot >= 54) {
            if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
                event.setCancelled(true);
                return;
            }
            if (event.isShiftClick()) {
                event.setCancelled(true);
                ItemStack clicked = event.getCurrentItem();
                if (clicked != null && !clicked.getType().isAir() && pack.entries().size() < PAGE_SIZE) {
                    addEntryFromItem(pack, clicked);
                    event.setCurrentItem(null);
                    openContents(player, packId, mode, returnListPage);
                }
            }
            return;
        }

        event.setCancelled(true);
        ClickType click = event.getClick();
        if (!GuiUtils.isLeftOrRight(click)) return;

        if (rawSlot == 45) {
            openEdit(player, packId, returnListPage);
            return;
        }
        if (rawSlot == 49) {
            AdminGuiHolder.ContentEditMode[] modes = AdminGuiHolder.ContentEditMode.values();
            int step = click.isRightClick() ? -1 : 1;
            int nextOrd = Math.floorMod(mode.ordinal() + step, modes.length);
            openContents(player, packId, modes[nextOrd], returnListPage);
            return;
        }
        if (rawSlot == 51) {
            if (pack.entries().size() < PAGE_SIZE) {
                List<PackEntry> entries = new ArrayList<>(pack.entries());
                String id = "cmd_" + UUID.randomUUID().toString().substring(0, 8);
                entries.add(new PackEntry(id, 10.0, Material.COMMAND_BLOCK, 1,
                        "<gold>自訂指令獎勵</gold>", List.of(), List.of("give %player% minecraft:diamond 1"), ""));
                saveEntries(pack, entries);
                coordinator.openPackEntryEditById(player, packId, id, mode, returnListPage);
            }
            return;
        }
        if (rawSlot < 0 || rawSlot >= PAGE_SIZE) return;

        List<PackEntry> entries = new ArrayList<>(pack.entries());
        ItemStack cursor = event.getCursor();

        if (rawSlot >= entries.size()) {
            if (click.isLeftClick() && cursor != null && !cursor.getType().isAir() && entries.size() < PAGE_SIZE) {
                addEntryFromItem(pack, cursor);
                event.getView().setCursor(null);
                openContents(player, packId, mode, returnListPage);
            }
            return;
        }

        PackEntry target = entries.get(rawSlot);
        String targetEntryId = target.id();

        if (mode == AdminGuiHolder.ContentEditMode.DELETE) {
            coordinator.getPromptManager().promptValidated(player,
                    mm.getPlain("admin-gui.prompt-confirm-delete-entry", Map.of("%entry%", targetEntryId)),
                    input -> {
                        if (!"confirm".equalsIgnoreCase(input.trim())) {
                            return mm.getPlain("admin-gui.err-confirm-required", Map.of());
                        }
                        RandomPack latestPack = coordinator.getPackManager().getPack(packId);
                        if (latestPack == null) {
                            mm.send(player, "admin-gui.pack-not-found", Map.of("%pack%", packId));
                            openList(player, returnListPage);
                            return null;
                        }
                        int idx = findEntryIndex(latestPack, targetEntryId);
                        if (idx < 0) {
                            mm.send(player, "admin-gui.entry-not-found");
                        } else {
                            List<PackEntry> latest = new ArrayList<>(latestPack.entries());
                            latest.remove(idx);
                            saveEntries(latestPack, latest);
                        }
                        openContents(player, packId, mode, returnListPage);
                        return null;
                    }, () -> openContents(player, packId, mode, returnListPage));
            return;
        }

        if (mode == AdminGuiHolder.ContentEditMode.DETAILS) {
            coordinator.openPackEntryEditById(player, packId, targetEntryId, mode, returnListPage);
            return;
        }

        if (mode == AdminGuiHolder.ContentEditMode.REORDER) {
            if (click.isLeftClick() && rawSlot > 0) {
                Collections.swap(entries, rawSlot, rawSlot - 1);
                saveEntries(pack, entries);
                openContents(player, packId, mode, returnListPage);
            } else if (click.isRightClick() && rawSlot < entries.size() - 1) {
                Collections.swap(entries, rawSlot, rawSlot + 1);
                saveEntries(pack, entries);
                openContents(player, packId, mode, returnListPage);
            }
            return;
        }

        if (click == ClickType.SHIFT_LEFT) {
            String promptKey = mode == AdminGuiHolder.ContentEditMode.WEIGHT
                    ? "admin-gui.prompt-entry-weight"
                    : "admin-gui.prompt-entry-amount";
            coordinator.getPromptManager().promptValidated(player, mm.getPlain(promptKey, Map.of()), input -> {
                if (mode == AdminGuiHolder.ContentEditMode.WEIGHT) {
                    double w;
                    try {
                        w = Double.parseDouble(input.trim());
                    } catch (NumberFormatException e) {
                        return mm.getPlain("admin-gui.err-invalid-number", Map.of());
                    }
                    if (!Double.isFinite(w) || w < 0.1) {
                        return mm.getPlain("admin-gui.err-invalid-double-min", Map.of("%min%", "0.1"));
                    }
                    applyEntryUpdateById(player, packId, targetEntryId, cur -> withWeight(cur, GuiUtils.clampWeight(w)), mode, returnListPage);
                } else {
                    int amt;
                    try {
                        amt = Integer.parseInt(input.trim());
                    } catch (NumberFormatException e) {
                        return mm.getPlain("admin-gui.err-invalid-number", Map.of());
                    }
                    if (amt < 1 || amt > 64) {
                        return mm.getPlain("admin-gui.err-invalid-int-range", Map.of("%min%", "1", "%max%", "64"));
                    }
                    applyEntryUpdateById(player, packId, targetEntryId, cur -> withAmount(cur, amt), mode, returnListPage);
                }
                return null;
            }, () -> openContents(player, packId, mode, returnListPage));
            return;
        }

        int delta = click.isLeftClick() ? 1 : -1;
        PackEntry updated = mode == AdminGuiHolder.ContentEditMode.WEIGHT
                ? withWeight(target, GuiUtils.clampWeight(target.weight() + delta))
                : withAmount(target, Math.clamp(target.amount() + delta, 1, 64));
        entries.set(rawSlot, updated);
        saveEntries(pack, entries);
        openContents(player, packId, mode, returnListPage);
    }

    private void applyEntryUpdateById(Player player, String packId, String entryId,
                                      java.util.function.UnaryOperator<PackEntry> updater,
                                      AdminGuiHolder.ContentEditMode mode, int returnListPage) {
        MessageManager mm = coordinator.getMessageManager();
        RandomPack latestPack = coordinator.getPackManager().getPack(packId);
        if (latestPack == null) {
            mm.send(player, "admin-gui.pack-not-found", Map.of("%pack%", packId));
            openList(player, returnListPage);
            return;
        }
        int idx = findEntryIndex(latestPack, entryId);
        if (idx < 0) {
            mm.send(player, "admin-gui.entry-not-found");
            openContents(player, packId, mode, returnListPage);
            return;
        }
        List<PackEntry> latest = new ArrayList<>(latestPack.entries());
        latest.set(idx, updater.apply(latest.get(idx)));
        saveEntries(latestPack, latest);
        openContents(player, packId, mode, returnListPage);
    }

    private int findEntryIndex(RandomPack pack, String entryId) {
        for (int i = 0; i < pack.entries().size(); i++) {
            if (pack.entries().get(i).id().equals(entryId)) {
                return i;
            }
        }
        return -1;
    }

    private void addEntryFromItem(RandomPack pack, ItemStack source) {
        int qty = Math.max(1, source.getAmount());
        ItemStack template = ItemSerializer.cloneWithAmount(source, 1);
        String base64 = ItemSerializer.toBase64(template);
        String id = "item_" + UUID.randomUUID().toString().substring(0, 8);
        PackEntry entry = new PackEntry(
                id,
                qty,
                source.getType(),
                qty,
                ItemSerializer.getDisplayName(source),
                GuiUtils.extractLoreStrings(source),
                List.of(),
                base64
        );
        List<PackEntry> entries = new ArrayList<>(pack.entries());
        entries.add(entry);
        saveEntries(pack, entries);
    }

    private PackEntry withWeight(PackEntry e, double weight) {
        return new PackEntry(e.id(), weight, e.material(), e.amount(), e.displayName(), e.lore(), e.commands(), e.serializedItem());
    }

    private PackEntry withAmount(PackEntry e, int amount) {
        return new PackEntry(e.id(), e.weight(), e.material(), amount, e.displayName(), e.lore(), e.commands(), e.serializedItem());
    }

    private void saveEntries(RandomPack pack, List<PackEntry> entries) {
        saveUpdatedPack(pack, pack.displayName(), pack.expireHours(), pack.appearanceItemBase64(),
                pack.price(), pack.currency(), pack.dailyLimit(), pack.totalLimit(), entries);
    }

    private void saveUpdatedPack(RandomPack pack, String displayName, long expireHours, String appBase64,
                                 double price, CurrencyType currency, int dailyLimit, int totalLimit,
                                 List<PackEntry> entries) {
        saveUpdatedPack(pack, displayName, pack.mode(), expireHours, appBase64, price, currency, dailyLimit, totalLimit, entries);
    }

    private void saveUpdatedPack(RandomPack pack, String displayName, PackMode mode, long expireHours, String appBase64,
                                 double price, CurrencyType currency, int dailyLimit, int totalLimit,
                                 List<PackEntry> entries) {
        double totalWeight = entries.stream().mapToDouble(PackEntry::weight).sum();
        RandomPack updated = new RandomPack(
                pack.id(), displayName, mode, expireHours,
                pack.appearanceMaterial(), pack.skullTexture(), pack.customModelData(), pack.itemModel(),
                appBase64, price, currency, dailyLimit, pack.dailyLimitFormula(), totalLimit,
                pack.costItems(), entries, totalWeight
        );
        coordinator.getPackManager().savePack(updated);
    }
}
