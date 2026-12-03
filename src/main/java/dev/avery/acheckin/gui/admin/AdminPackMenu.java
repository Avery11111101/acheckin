package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.economy.CurrencyType;
import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.pack.ItemSerializer;
import dev.avery.acheckin.pack.PackEntry;
import dev.avery.acheckin.pack.PackMode;
import dev.avery.acheckin.pack.RandomPack;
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
import java.util.UUID;

/**
 * 禮包與獎勵箱管理面板（列表、設定、無損 NBT 內容物與權重編輯箱）。
 */
public class AdminPackMenu {
    private final AdminPanelCoordinator coordinator;

    public AdminPackMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public void openList(Player player, int page) {
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.PACK_LIST, "", "", page, AdminGuiHolder.ContentEditMode.WEIGHT);
        Inventory inv = Bukkit.createInventory(holder, 54, GuiUtils.MM.deserialize("<gold><bold>禮包與獎勵箱列表</bold></gold>"));
        holder.setInventory(inv);

        List<RandomPack> all = new ArrayList<>(coordinator.getPackManager().getAllPacks());
        int pageSize = 45;
        int start = page * pageSize;
        for (int i = 0; i < pageSize && start + i < all.size(); i++) {
            RandomPack pack = all.get(start + i);
            String priceText = pack.price() > 0
                    ? coordinator.getEconomyService().formatPrice(pack.currency(), pack.price())
                    : "<dark_gray>未上架</dark_gray>";
            inv.setItem(i, GuiUtils.button(
                    Material.CHEST,
                    "<gold><bold>" + pack.id() + "</bold></gold>",
                    List.of(
                            "<gray>顯示名稱：" + pack.displayName(),
                            "<gray>發放模式：<aqua>" + pack.mode().getLabel(true) + "</aqua>",
                            "<gray>獎勵項目：<white>" + pack.entries().size() + "</white> 項（總權重：<white>" + String.format("%.1f", pack.totalWeight()) + "</white>）",
                            "<gray>商店售價：<yellow>" + priceText + "</yellow>",
                            "",
                            "<green>點擊編輯此禮包</green>"
                    )
            ));
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        if (page > 0) inv.setItem(45, GuiUtils.button(Material.ARROW, "<yellow>上一頁</yellow>", List.of()));
        inv.setItem(48, GuiUtils.button(Material.OAK_DOOR, "<yellow>返回主面板</yellow>", List.of()));
        inv.setItem(50, GuiUtils.button(Material.EMERALD, "<green><bold>+ 建立新禮包</bold></green>", List.of("<gray>點擊後於聊天室輸入新禮包 ID")));
        if (start + pageSize < all.size()) inv.setItem(53, GuiUtils.button(Material.ARROW, "<yellow>下一頁</yellow>", List.of()));
        player.openInventory(inv);
    }

    public void openEdit(Player player, String packId) {
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null) {
            openList(player, 0);
            return;
        }
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.PACK_EDIT, packId, "", 0, AdminGuiHolder.ContentEditMode.WEIGHT);
        Inventory inv = Bukkit.createInventory(holder, 27, GuiUtils.MM.deserialize("<gold><bold>編輯禮包：" + packId + "</bold></gold>"));
        holder.setInventory(inv);
        GuiUtils.fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        inv.setItem(10, GuiUtils.button(Material.CHEST,
                "<aqua><bold>編輯獎勵箱內容與權重</bold></aqua>",
                List.of(
                        "<gray>目前項目數：<white>" + pack.entries().size() + "</white> 項",
                        "<gray>直接放入物品（含 NBT）即可自動依數量設權重",
                        "",
                        "<green>點擊開啟內容物箱子</green>"
                )));

        inv.setItem(11, GuiUtils.button(Material.NAME_TAG,
                "<yellow>顯示名稱</yellow>",
                List.of(
                        "<gray>目前：" + pack.displayName(),
                        "<gray>支援 MiniMessage 格式",
                        "",
                        "<green>點擊修改名稱</green>"
                )));

        boolean hasCustomApp = pack.appearanceItemBase64() != null && !pack.appearanceItemBase64().isBlank();
        inv.setItem(12, GuiUtils.button(Material.ITEM_FRAME,
                "<light_purple>禮物盒外觀設定</light_purple>",
                List.of(
                        "<gray>目前材質：<white>" + (hasCustomApp ? "自訂 NBT 物品" : pack.appearanceMaterial()) + "</white>",
                        "<aqua>拿物品點擊此格</aqua> <gray>將該物品設為禮物盒外觀</gray>",
                        "<green>空手左鍵</green> <gray>開啟外觀詳細設定</gray>",
                        "<red>右鍵</red> <gray>清除自訂外觀</gray>"
                )));

        inv.setItem(13, GuiUtils.button(Material.CLOCK,
                "<yellow>禮物盒有效期限</yellow>",
                List.of(
                        "<gray>目前：<white>" + (pack.expireHours() <= 0 ? "永久有效" : pack.expireHours() + " 小時") + "</white>",
                        "<aqua>左鍵 +1 小時</aqua>｜<aqua>右鍵 -1 小時</aqua>",
                        "<aqua>Shift + 左鍵</aqua> <gray>輸入精確時數（0 = 永久）</gray>"
                )));

        inv.setItem(14, GuiUtils.button(Material.GOLD_NUGGET,
                "<gold>商店幣別</gold>",
                List.of(
                        "<gray>目前幣別：<yellow>" + pack.currency().getLabel(true) + "</yellow>",
                        "<gray>點擊切換 Vault 金幣 / PlayerPoints 點數"
                )));

        inv.setItem(15, GuiUtils.button(Material.EMERALD,
                "<green>商店購買價格</green>",
                List.of(
                        "<gray>目前價格：<yellow>" + (pack.price() <= 0 ? "0（不上架）" : coordinator.getEconomyService().formatPrice(pack.currency(), pack.price())) + "</yellow>",
                        "<aqua>左鍵 +10</aqua>｜<aqua>右鍵 -10</aqua>",
                        "<aqua>Shift + 左鍵</aqua> <gray>輸入精確價格（0 = 下架）</gray>"
                )));

        inv.setItem(16, GuiUtils.button(Material.HOPPER,
                "<aqua>商店限購次數</aqua>",
                List.of(
                        "<gray>每日限購：<white>" + (pack.dailyLimit() <= 0 ? "不限" : pack.dailyLimit() + " 次") + "</white>",
                        "<gray>總共限購：<white>" + (pack.totalLimit() <= 0 ? "不限" : pack.totalLimit() + " 次") + "</white>",
                        "<aqua>左鍵</aqua> <gray>設定每日限購</gray>｜<aqua>右鍵</aqua> <gray>設定總限購</gray>"
                )));

        inv.setItem(20, GuiUtils.button(Material.COMPARATOR,
                "<aqua>禮包發放模式</aqua>",
                List.of(
                        "<gray>目前模式：<yellow>" + pack.mode().getLabel(true) + "</yellow>",
                        "<dark_gray>• 隨機抽取：依權重隨機抽取 1 項獎勵</dark_gray>",
                        "<dark_gray>• 固定全領：不隨機，發放全部內容物</dark_gray>",
                        "",
                        "<green>點擊切換發放模式</green>"
                )));

        inv.setItem(22, GuiUtils.button(Material.OAK_DOOR, "<yellow>返回禮包列表</yellow>", List.of()));
        inv.setItem(25, GuiUtils.button(Material.TNT, "<red><bold>刪除禮包</bold></red>", List.of("<red>點擊後於聊天室確認永久刪除</red>")));

        player.openInventory(inv);
    }

    public void openContents(Player player, String packId, AdminGuiHolder.ContentEditMode mode) {
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null) {
            openList(player, 0);
            return;
        }
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.PACK_CONTENTS, packId, "", 0, mode);
        Inventory inv = Bukkit.createInventory(holder, 54, GuiUtils.MM.deserialize("<dark_purple><bold>內容物與權重：" + packId + "</bold></dark_purple>"));
        holder.setInventory(inv);

        List<PackEntry> entries = pack.entries();
        for (int i = 0; i < 45 && i < entries.size(); i++) {
            PackEntry entry = entries.get(i);
            ItemStack display = entry.buildItemStack(GuiUtils.MM);
            ItemMeta meta = display.getItemMeta();
            if (meta != null) {
                List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                double pct = pack.totalWeight() > 0 ? (entry.weight() / pack.totalWeight()) * 100.0 : 0.0;
                lore.add(Component.empty());
                if (pack.mode() == PackMode.ALL) {
                    lore.add(GuiUtils.MM.deserialize("<green>固定全領模式（100% 全部發放）</green> <dark_gray>(權重：" + String.format("%.1f", entry.weight()) + ")</dark_gray>").decoration(TextDecoration.ITALIC, false));
                } else {
                    lore.add(GuiUtils.MM.deserialize("<gray>權重：<yellow>" + String.format("%.1f", entry.weight()) + "</yellow> <dark_gray>(" + String.format("%.2f%%", pct) + ")</dark_gray>").decoration(TextDecoration.ITALIC, false));
                }
                lore.add(GuiUtils.MM.deserialize("<gray>抽中發放數量：<aqua>" + entry.amount() + "</aqua> 個").decoration(TextDecoration.ITALIC, false));
                if (!entry.commands().isEmpty()) {
                    lore.add(GuiUtils.MM.deserialize("<gold>指令獎勵：" + entry.commands().size() + " 條</gold>").decoration(TextDecoration.ITALIC, false));
                }
                String hint = switch (mode) {
                    case WEIGHT -> "<dark_gray>左鍵 +1｜右鍵 -1｜Shift+左鍵 輸入｜Q 移除</dark_gray>";
                    case AMOUNT -> "<dark_gray>左鍵 +1｜右鍵 -1｜Shift+左鍵 輸入｜Q 移除</dark_gray>";
                    case DETAILS -> "<green>點擊編輯名稱 / Lore / 指令 / 材質</green>";
                    case DELETE -> "<red>點擊立即移除此項目</red>";
                };
                lore.add(GuiUtils.MM.deserialize(hint).decoration(TextDecoration.ITALIC, false));
                meta.lore(lore);
                display.setItemMeta(meta);
            }
            inv.setItem(i, display);
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        inv.setItem(45, GuiUtils.button(Material.OAK_DOOR, "<yellow>返回禮包設定</yellow>", List.of()));
        Material modeMat = switch (mode) {
            case WEIGHT -> Material.ANVIL;
            case AMOUNT -> Material.CHEST_MINECART;
            case DETAILS -> Material.WRITABLE_BOOK;
            case DELETE -> Material.TNT;
        };
        String modeTitle = switch (mode) {
            case WEIGHT -> "<gold><bold>目前模式：調整權重</bold></gold>";
            case AMOUNT -> "<aqua><bold>目前模式：調整發放數量</bold></aqua>";
            case DETAILS -> "<green><bold>目前模式：編輯項目詳細資訊</bold></green>";
            case DELETE -> "<red><bold>目前模式：點擊移除項目</bold></red>";
        };
        inv.setItem(49, GuiUtils.button(
                modeMat,
                modeTitle,
                List.of(
                        "<gray>從背包放入物品至空位，",
                        "<gray>會自動以<yellow>堆疊數量</yellow>作為初始權重與發放量。",
                        "",
                        "<green>點擊切換：權重 / 數量 / 詳細資訊 / 移除</green>"
                )
        ));
        inv.setItem(51, GuiUtils.button(Material.COMMAND_BLOCK,
                "<green><bold>+ 新增純指令獎勵</bold></green>",
                List.of("<gray>建立一個執行指令的獎勵項目並編輯")));
        inv.setItem(53, GuiUtils.button(Material.BOOK,
                "<yellow>統計資訊</yellow>",
                List.of(
                        "<gray>項目總數：<white>" + entries.size() + "</white> / 45",
                        "<gray>總權重：<yellow>" + String.format("%.1f", pack.totalWeight()) + "</yellow>"
                )));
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
            coordinator.getPromptManager().prompt(player, "請輸入新禮包 ID（僅限英數與底線，輸入 cancel 取消）：",
                    input -> {
                        String id = input.replaceAll("[^a-zA-Z0-9_-]", "");
                        if (id.isEmpty()) {
                            openList(player, page);
                            return;
                        }
                        if (coordinator.getPackManager().getPack(id) == null) {
                            coordinator.getPackManager().createPack(id);
                        }
                        openEdit(player, id);
                    },
                    () -> openList(player, page));
        } else if (slot == 53) {
            openList(player, page + 1);
        } else if (slot >= 0 && slot < 45) {
            List<RandomPack> all = new ArrayList<>(coordinator.getPackManager().getAllPacks());
            int idx = page * 45 + slot;
            if (idx < all.size()) {
                openEdit(player, all.get(idx).id());
            }
        }
    }

    public void handleEditClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        event.setCancelled(true);
        String packId = holder.getTargetId();
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null) {
            openList(player, 0);
            return;
        }
        int slot = event.getRawSlot();
        ClickType click = event.getClick();

        switch (slot) {
            case 10 -> openContents(player, packId, AdminGuiHolder.ContentEditMode.WEIGHT);
            case 11 -> coordinator.getPromptManager().prompt(player, "請輸入新的禮包顯示名稱（支援 MiniMessage）：",
                    input -> {
                        saveUpdatedPack(pack, input, pack.expireHours(), pack.appearanceItemBase64(),
                                pack.price(), pack.currency(), pack.dailyLimit(), pack.totalLimit(), pack.entries());
                        openEdit(player, packId);
                    }, () -> openEdit(player, packId));
            case 12 -> {
                ItemStack cursor = event.getCursor();
                if (cursor != null && !cursor.getType().isAir()) {
                    String b64 = ItemSerializer.toBase64(ItemSerializer.cloneWithAmount(cursor, 1));
                    saveUpdatedPack(pack, pack.displayName(), pack.expireHours(), b64,
                            pack.price(), pack.currency(), pack.dailyLimit(), pack.totalLimit(), pack.entries());
                    openEdit(player, packId);
                } else if (click.isRightClick()) {
                    saveUpdatedPack(pack, pack.displayName(), pack.expireHours(), "",
                            pack.price(), pack.currency(), pack.dailyLimit(), pack.totalLimit(), pack.entries());
                    openEdit(player, packId);
                } else {
                    coordinator.openPackAppearance(player, packId);
                }
            }
            case 13 -> {
                if (click == ClickType.SHIFT_LEFT) {
                    coordinator.getPromptManager().prompt(player, "請輸入禮物盒有效期限小時數（0 = 永久）：",
                            input -> {
                                long hrs = parseLongSafe(input, pack.expireHours(), 0);
                                saveUpdatedPack(pack, pack.displayName(), hrs, pack.appearanceItemBase64(),
                                        pack.price(), pack.currency(), pack.dailyLimit(), pack.totalLimit(), pack.entries());
                                openEdit(player, packId);
                            }, () -> openEdit(player, packId));
                } else {
                    long delta = click.isLeftClick() ? 1 : -1;
                    long next = Math.max(0, pack.expireHours() + delta);
                    saveUpdatedPack(pack, pack.displayName(), next, pack.appearanceItemBase64(),
                            pack.price(), pack.currency(), pack.dailyLimit(), pack.totalLimit(), pack.entries());
                    openEdit(player, packId);
                }
            }
            case 14 -> {
                saveUpdatedPack(pack, pack.displayName(), pack.expireHours(), pack.appearanceItemBase64(),
                        pack.price(), pack.currency().next(), pack.dailyLimit(), pack.totalLimit(), pack.entries());
                openEdit(player, packId);
            }
            case 15 -> {
                if (click == ClickType.SHIFT_LEFT) {
                    coordinator.getPromptManager().prompt(player, "請輸入禮包售價（0 = 下架）：",
                            input -> {
                                double p = parseDoubleSafe(input, pack.price(), 0.0);
                                saveUpdatedPack(pack, pack.displayName(), pack.expireHours(), pack.appearanceItemBase64(),
                                        p, pack.currency(), pack.dailyLimit(), pack.totalLimit(), pack.entries());
                                openEdit(player, packId);
                            }, () -> openEdit(player, packId));
                } else {
                    double delta = click.isLeftClick() ? 10.0 : -10.0;
                    double next = Math.max(0.0, pack.price() + delta);
                    saveUpdatedPack(pack, pack.displayName(), pack.expireHours(), pack.appearanceItemBase64(),
                            next, pack.currency(), pack.dailyLimit(), pack.totalLimit(), pack.entries());
                    openEdit(player, packId);
                }
            }
            case 16 -> {
                boolean editDaily = click.isLeftClick();
                coordinator.getPromptManager().prompt(player, editDaily ? "請輸入每日限購次數（0 = 不限）：" : "請輸入總限購次數（0 = 不限）：",
                        input -> {
                            int val = (int) Math.min(Integer.MAX_VALUE, parseLongSafe(input, editDaily ? pack.dailyLimit() : pack.totalLimit(), 0));
                            saveUpdatedPack(pack, pack.displayName(), pack.expireHours(), pack.appearanceItemBase64(),
                                    pack.price(), pack.currency(),
                                    editDaily ? val : pack.dailyLimit(),
                                    editDaily ? pack.totalLimit() : val,
                                    pack.entries());
                            openEdit(player, packId);
                        }, () -> openEdit(player, packId));
            }
            case 20 -> {
                saveUpdatedPack(pack, pack.displayName(), pack.mode().next(), pack.expireHours(), pack.appearanceItemBase64(),
                        pack.price(), pack.currency(), pack.dailyLimit(), pack.totalLimit(), pack.entries());
                openEdit(player, packId);
            }
            case 22 -> openList(player, 0);
            case 25 -> coordinator.getPromptManager().prompt(player,
                    "請輸入 confirm 確認永久刪除禮包 " + packId + "：",
                    input -> {
                        if ("confirm".equalsIgnoreCase(input.trim())) {
                            coordinator.getPackManager().deletePack(packId);
                            openList(player, 0);
                        } else {
                            openEdit(player, packId);
                        }
                    }, () -> openEdit(player, packId));
        }
    }

    public void handleContentsClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        String packId = holder.getTargetId();
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null) {
            event.setCancelled(true);
            openList(player, 0);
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
                if (clicked != null && !clicked.getType().isAir() && pack.entries().size() < 45) {
                    addEntryFromItem(pack, clicked);
                    event.setCurrentItem(null);
                    openContents(player, packId, mode);
                }
            }
            return;
        }

        event.setCancelled(true);
        if (rawSlot == 45) {
            openEdit(player, packId);
            return;
        }
        if (rawSlot == 49) {
            AdminGuiHolder.ContentEditMode[] modes = AdminGuiHolder.ContentEditMode.values();
            AdminGuiHolder.ContentEditMode nextMode = modes[(mode.ordinal() + 1) % modes.length];
            openContents(player, packId, nextMode);
            return;
        }
        if (rawSlot == 51) {
            if (pack.entries().size() < 45) {
                List<PackEntry> entries = new ArrayList<>(pack.entries());
                String id = "cmd_" + UUID.randomUUID().toString().substring(0, 8);
                entries.add(new PackEntry(id, 10.0, Material.COMMAND_BLOCK, 1,
                        "<gold>自訂指令獎勵</gold>", List.of(), List.of("give %player% minecraft:diamond 1"), ""));
                saveEntries(pack, entries);
                coordinator.openPackEntryEdit(player, packId, entries.size() - 1);
            }
            return;
        }
        if (rawSlot < 0 || rawSlot >= 45) return;

        List<PackEntry> entries = new ArrayList<>(pack.entries());
        ItemStack cursor = event.getCursor();

        // 若點在空白槽位或手持物品放入，則以物品堆疊數量作為初始權重與發放量
        if (rawSlot >= entries.size()) {
            if (cursor != null && !cursor.getType().isAir() && entries.size() < 45) {
                addEntryFromItem(pack, cursor);
                event.getView().setCursor(null);
                openContents(player, packId, mode);
            }
            return;
        }

        PackEntry target = entries.get(rawSlot);
        ClickType click = event.getClick();
        if (mode == AdminGuiHolder.ContentEditMode.DELETE || click == ClickType.DROP || click == ClickType.CONTROL_DROP) {
            entries.remove(rawSlot);
            saveEntries(pack, entries);
            openContents(player, packId, mode);
            return;
        }

        if (mode == AdminGuiHolder.ContentEditMode.DETAILS) {
            coordinator.openPackEntryEdit(player, packId, rawSlot);
            return;
        }

        if (click == ClickType.SHIFT_LEFT) {
            String msg = mode == AdminGuiHolder.ContentEditMode.WEIGHT
                    ? "請輸入此項目的新權重（大於 0）："
                    : "請輸入此項目的實際發放數量（1 ~ 64）：";
            coordinator.getPromptManager().prompt(player, msg, input -> {
                RandomPack latestPack = coordinator.getPackManager().getPack(packId);
                if (latestPack == null) {
                    openList(player, 0);
                    return;
                }
                List<PackEntry> latest = new ArrayList<>(latestPack.entries());
                if (rawSlot < latest.size()) {
                    PackEntry cur = latest.get(rawSlot);
                    PackEntry updated = mode == AdminGuiHolder.ContentEditMode.WEIGHT
                            ? withWeight(cur, Math.max(0.1, parseDoubleSafe(input, cur.weight(), 0.1)))
                            : withAmount(cur, (int) Math.max(1, Math.min(64, parseLongSafe(input, cur.amount(), 1))));
                    latest.set(rawSlot, updated);
                    saveEntries(latestPack, latest);
                }
                openContents(player, packId, mode);
            }, () -> openContents(player, packId, mode));
            return;
        }

        int delta = click.isLeftClick() ? 1 : -1;
        PackEntry updated = mode == AdminGuiHolder.ContentEditMode.WEIGHT
                ? withWeight(target, Math.max(1.0, target.weight() + delta))
                : withAmount(target, Math.max(1, Math.min(64, target.amount() + delta)));
        entries.set(rawSlot, updated);
        saveEntries(pack, entries);
        openContents(player, packId, mode);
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
                List.of(),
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
                appBase64, price, currency, dailyLimit, totalLimit,
                entries, totalWeight
        );
        coordinator.getPackManager().savePack(updated);
    }

    private long parseLongSafe(String raw, long fallback, long min) {
        try {
            return Math.max(min, Long.parseLong(raw.trim()));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private double parseDoubleSafe(String raw, double fallback, double min) {
        try {
            double val = Double.parseDouble(raw.trim());
            if (!Double.isFinite(val)) return fallback;
            return Math.max(min, val);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
