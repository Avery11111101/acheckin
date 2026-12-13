package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.ItemSerializer;
import dev.avery.acheckin.pack.PackCostItem;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 禮包購買所需提交物品管理面板（支援直接放入背包物品、每項獨立切換比對模式與調整數量）。
 */
public class AdminPackCostMenu {
    private static final int PAGE_SIZE = 45;
    private final AdminPanelCoordinator coordinator;

    public AdminPackCostMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public void open(Player player, String packId, AdminGuiHolder.CostItemEditMode mode, int returnListPage) {
        MessageManager mm = coordinator.getMessageManager();
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null) {
            mm.send(player, "admin-gui.pack-not-found", Map.of("%pack%", packId));
            coordinator.packMenu().openList(player, returnListPage);
            return;
        }

        AdminGuiHolder holder = new AdminGuiHolder(
                AdminGuiHolder.PageType.PACK_COST_ITEMS, packId, "", 0,
                AdminGuiHolder.ContentEditMode.WEIGHT, mode, returnListPage, ""
        );
        Inventory inv = Bukkit.createInventory(holder, 54,
                mm.get("admin-gui.pack-cost-title", Map.of("%pack%", packId)));
        holder.setInventory(inv);

        List<PackCostItem> items = pack.costItems();
        for (int i = 0; i < PAGE_SIZE && i < items.size(); i++) {
            PackCostItem cost = items.get(i);
            ItemStack display = cost.buildDisplayItem(GuiUtils.MM);
            ItemMeta meta = display.getItemMeta();
            if (meta != null) {
                List<Component> lore = meta.hasLore() && meta.lore() != null
                        ? new ArrayList<>(meta.lore())
                        : new ArrayList<>();
                lore.add(Component.empty());
                String matchLabel = mm.getPlain(
                        cost.matchNbt() ? "shop.match-nbt" : "shop.match-material",
                        Map.of()
                );
                lore.add(GuiUtils.noItalic(mm.get("admin-gui.pack-cost-match-line", Map.of("%match%", matchLabel))));
                lore.add(GuiUtils.noItalic(mm.get("admin-gui.pack-entry-amount-line",
                        Map.of("%amount%", String.valueOf(cost.amount())))));
                String hintKey = switch (mode) {
                    case TOGGLE_MATCH -> "admin-gui.pack-cost-hint-toggle";
                    case AMOUNT -> "admin-gui.pack-cost-hint-amount";
                    case DELETE -> "admin-gui.pack-cost-hint-delete";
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
            case TOGGLE_MATCH -> Material.COMPARATOR;
            case AMOUNT -> Material.CHEST_MINECART;
            case DELETE -> Material.TNT;
        };
        String modeTitleKey = switch (mode) {
            case TOGGLE_MATCH -> "admin-gui.pack-cost-mode-toggle";
            case AMOUNT -> "admin-gui.pack-cost-mode-amount";
            case DELETE -> "admin-gui.pack-cost-mode-delete";
        };
        inv.setItem(49, GuiUtils.langButton(mm, modeMat,
                modeTitleKey, Map.of(),
                "admin-gui.pack-mode-switch-lore", Map.of()));
        inv.setItem(53, GuiUtils.langButton(mm, Material.BOOK,
                "admin-gui.pack-cost-stats-name", Map.of(),
                "admin-gui.pack-cost-stats-lore", Map.of("%count%", String.valueOf(items.size()))));

        player.openInventory(inv);
    }

    public void handleClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        int rawSlot = event.getRawSlot();
        String packId = holder.getTargetId();
        int returnListPage = holder.getReturnListPage();
        AdminGuiHolder.CostItemEditMode mode = holder.getCostItemEditMode();
        MessageManager mm = coordinator.getMessageManager();

        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null) {
            event.setCancelled(true);
            mm.send(player, "admin-gui.pack-not-found", Map.of("%pack%", packId));
            coordinator.packMenu().openList(player, returnListPage);
            return;
        }

        // 點擊玩家下方背包直接新增所需物品
        if (rawSlot >= 54) {
            event.setCancelled(true);
            if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR) return;
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType().isAir()) return;
            if (pack.costItems().size() >= PAGE_SIZE) {
                mm.send(player, "admin-gui.pack-cost-full", Map.of("%max%", String.valueOf(PAGE_SIZE)));
                return;
            }
            addCostItemFromStack(pack, clicked);
            open(player, packId, mode, returnListPage);
            return;
        }

        event.setCancelled(true);
        ClickType click = event.getClick();
        if (!GuiUtils.isLeftOrRight(click)) return;

        if (rawSlot == 45) {
            coordinator.packMenu().openEdit(player, packId, returnListPage);
            return;
        }
        if (rawSlot == 49) {
            AdminGuiHolder.CostItemEditMode nextMode = switch (mode) {
                case TOGGLE_MATCH -> AdminGuiHolder.CostItemEditMode.AMOUNT;
                case AMOUNT -> AdminGuiHolder.CostItemEditMode.DELETE;
                case DELETE -> AdminGuiHolder.CostItemEditMode.TOGGLE_MATCH;
            };
            open(player, packId, nextMode, returnListPage);
            return;
        }

        if (rawSlot < 0 || rawSlot >= PAGE_SIZE || rawSlot >= pack.costItems().size()) return;
        PackCostItem target = pack.costItems().get(rawSlot);

        switch (mode) {
            case TOGGLE_MATCH -> {
                List<PackCostItem> updated = new ArrayList<>(pack.costItems());
                updated.set(rawSlot, target.withMatchNbt(!target.matchNbt()));
                coordinator.getPackManager().savePack(pack.withCostItems(updated));
                open(player, packId, mode, returnListPage);
            }
            case AMOUNT -> {
                if (click == ClickType.SHIFT_RIGHT) {
                    String itemId = target.id();
                    coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-entry-amount", Map.of()),
                            input -> {
                                int amt;
                                try {
                                    amt = Integer.parseInt(input.trim());
                                } catch (NumberFormatException e) {
                                    return mm.getPlain("admin-gui.err-invalid-number", Map.of());
                                }
                                if (amt < 1) {
                                    return mm.getPlain("admin-gui.err-invalid-int-min", Map.of("%min%", "1"));
                                }
                                RandomPack latest = coordinator.getPackManager().getPack(packId);
                                if (latest != null) {
                                    List<PackCostItem> updated = new ArrayList<>(latest.costItems());
                                    for (int i = 0; i < updated.size(); i++) {
                                        if (updated.get(i).id().equals(itemId)) {
                                            updated.set(i, updated.get(i).withAmount(amt));
                                            break;
                                        }
                                    }
                                    coordinator.getPackManager().savePack(latest.withCostItems(updated));
                                }
                                open(player, packId, mode, returnListPage);
                                return null;
                            }, () -> open(player, packId, mode, returnListPage));
                } else {
                    int delta = switch (click) {
                        case LEFT -> 1;
                        case RIGHT -> -1;
                        case SHIFT_LEFT -> 10;
                        default -> 0;
                    };
                    if (delta == 0) return;
                    List<PackCostItem> updated = new ArrayList<>(pack.costItems());
                    updated.set(rawSlot, target.withAmount(Math.max(1, target.amount() + delta)));
                    coordinator.getPackManager().savePack(pack.withCostItems(updated));
                    open(player, packId, mode, returnListPage);
                }
            }
            case DELETE -> {
                List<PackCostItem> updated = new ArrayList<>(pack.costItems());
                updated.remove(rawSlot);
                coordinator.getPackManager().savePack(pack.withCostItems(updated));
                open(player, packId, mode, returnListPage);
            }
        }
    }

    private void addCostItemFromStack(RandomPack pack, ItemStack source) {
        int qty = Math.max(1, source.getAmount());
        ItemStack template = ItemSerializer.cloneWithAmount(source, 1);
        String base64 = ItemSerializer.toBase64(template);
        String id = "req_" + UUID.randomUUID().toString().substring(0, 8);
        PackCostItem item = new PackCostItem(
                id,
                source.getType(),
                qty,
                ItemSerializer.getDisplayName(source),
                GuiUtils.extractLoreStrings(source),
                base64,
                true
        );
        List<PackCostItem> updated = new ArrayList<>(pack.costItems());
        updated.add(item);
        coordinator.getPackManager().savePack(pack.withCostItems(updated));
    }
}
