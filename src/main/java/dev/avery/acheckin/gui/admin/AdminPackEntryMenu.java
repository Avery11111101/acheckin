package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.pack.ItemSerializer;
import dev.avery.acheckin.pack.PackEntry;
import dev.avery.acheckin.pack.RandomPack;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 禮包外觀詳細設定與單一獎勵項目（名稱、Lore、指令、材質）編輯面板。
 */
public class AdminPackEntryMenu {
    private final AdminPanelCoordinator coordinator;

    public AdminPackEntryMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public void openAppearance(Player player, String packId) {
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null) {
            coordinator.openPackList(player, 0);
            return;
        }
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.PACK_APPEARANCE, packId, "", 0, AdminGuiHolder.ContentEditMode.WEIGHT);
        Inventory inv = Bukkit.createInventory(holder, 27, GuiUtils.MM.deserialize("<light_purple><bold>禮物盒外觀：" + packId + "</bold></light_purple>"));
        holder.setInventory(inv);
        GuiUtils.fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        boolean hasB64 = pack.appearanceItemBase64() != null && !pack.appearanceItemBase64().isBlank();
        inv.setItem(10, GuiUtils.button(Material.ITEM_FRAME, "<gold>自訂 NBT 物品外觀</gold>",
                List.of("<gray>目前：<white>" + (hasB64 ? "已設定自訂物品" : "未設定（使用下方參數）") + "</white>",
                        "<aqua>拿物品點擊此格</aqua> <gray>設為自訂外觀</gray>",
                        "<red>右鍵</red> <gray>清除自訂物品</gray>")));

        inv.setItem(11, GuiUtils.button(Material.CHEST, "<yellow>基礎材質 (Material)</yellow>",
                List.of("<gray>目前：<white>" + pack.appearanceMaterial() + "</white>",
                        "<green>點擊輸入材質名稱</green>")));

        inv.setItem(13, GuiUtils.button(Material.PLAYER_HEAD, "<aqua>頭顱貼圖 (Skull Texture)</aqua>",
                List.of("<gray>目前：<white>" + (pack.skullTexture().isEmpty() ? "未設定" : "已設定") + "</white>",
                        "<aqua>左鍵</aqua> <gray>輸入 Base64</gray>｜<red>右鍵</red> <gray>清除</gray>")));

        inv.setItem(14, GuiUtils.button(Material.PAINTING, "<aqua>CustomModelData</aqua>",
                List.of("<gray>目前：<yellow>" + pack.customModelData() + "</yellow>",
                        "<aqua>左鍵 +1</aqua>｜<aqua>右鍵 -1</aqua>｜<aqua>Shift+左鍵 輸入</aqua>")));

        inv.setItem(16, GuiUtils.button(Material.GLOW_ITEM_FRAME, "<light_purple>ItemModel 鍵值</light_purple>",
                List.of("<gray>目前：<white>" + (pack.itemModel().isEmpty() ? "未設定" : pack.itemModel()) + "</white>",
                        "<aqua>左鍵</aqua> <gray>輸入 namespace:key</gray>｜<red>右鍵</red> <gray>清除</gray>")));

        inv.setItem(22, GuiUtils.button(Material.OAK_DOOR, "<yellow>返回禮包設定</yellow>", List.of()));
        player.openInventory(inv);
    }

    public void handleAppearanceClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        event.setCancelled(true);
        String packId = holder.getTargetId();
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null) {
            coordinator.openPackList(player, 0);
            return;
        }
        int slot = event.getRawSlot();
        ClickType click = event.getClick();

        switch (slot) {
            case 10 -> {
                ItemStack cursor = event.getCursor();
                if (click.isRightClick()) {
                    savePackAppearance(pack, pack.appearanceMaterial(), pack.skullTexture(), pack.customModelData(), pack.itemModel(), "");
                    openAppearance(player, packId);
                } else if (cursor != null && !cursor.getType().isAir()) {
                    String b64 = ItemSerializer.toBase64(ItemSerializer.cloneWithAmount(cursor, 1));
                    savePackAppearance(pack, pack.appearanceMaterial(), pack.skullTexture(), pack.customModelData(), pack.itemModel(), b64);
                    openAppearance(player, packId);
                }
            }
            case 11 -> coordinator.getPromptManager().prompt(player, "請輸入禮物盒材質 Material（例如 CHEST、PLAYER_HEAD）：", input -> {
                RandomPack cur = coordinator.getPackManager().getPack(packId);
                Material mat = Material.matchMaterial(input.trim());
                if (cur != null && mat != null && !mat.isAir()) {
                    savePackAppearance(cur, mat.name(), cur.skullTexture(), cur.customModelData(), cur.itemModel(), cur.appearanceItemBase64());
                }
                openAppearance(player, packId);
            }, () -> openAppearance(player, packId));
            case 13 -> {
                if (click.isRightClick()) {
                    savePackAppearance(pack, pack.appearanceMaterial(), "", pack.customModelData(), pack.itemModel(), pack.appearanceItemBase64());
                    openAppearance(player, packId);
                } else {
                    coordinator.getPromptManager().prompt(player, "請輸入頭顱 Base64 貼圖字串：", input -> {
                        RandomPack cur = coordinator.getPackManager().getPack(packId);
                        if (cur != null) {
                            savePackAppearance(cur, cur.appearanceMaterial(), input.trim(), cur.customModelData(), cur.itemModel(), cur.appearanceItemBase64());
                        }
                        openAppearance(player, packId);
                    }, () -> openAppearance(player, packId));
                }
            }
            case 14 -> {
                if (click == ClickType.SHIFT_LEFT) {
                    coordinator.getPromptManager().prompt(player, "請輸入 CustomModelData（0 = 不使用）：", input -> {
                        RandomPack cur = coordinator.getPackManager().getPack(packId);
                        if (cur != null) {
                            try {
                                int cmd = Math.max(0, Integer.parseInt(input.trim()));
                                savePackAppearance(cur, cur.appearanceMaterial(), cur.skullTexture(), cmd, cur.itemModel(), cur.appearanceItemBase64());
                            } catch (NumberFormatException ignored) {
                            }
                        }
                        openAppearance(player, packId);
                    }, () -> openAppearance(player, packId));
                } else {
                    int next = Math.max(0, pack.customModelData() + (click.isLeftClick() ? 1 : -1));
                    savePackAppearance(pack, pack.appearanceMaterial(), pack.skullTexture(), next, pack.itemModel(), pack.appearanceItemBase64());
                    openAppearance(player, packId);
                }
            }
            case 16 -> {
                if (click.isRightClick()) {
                    savePackAppearance(pack, pack.appearanceMaterial(), pack.skullTexture(), pack.customModelData(), "", pack.appearanceItemBase64());
                    openAppearance(player, packId);
                } else {
                    coordinator.getPromptManager().prompt(player, "請輸入 ItemModel（例如 minecraft:bundle）：", input -> {
                        RandomPack cur = coordinator.getPackManager().getPack(packId);
                        NamespacedKey key = NamespacedKey.fromString(input.trim());
                        if (cur != null && key != null) {
                            savePackAppearance(cur, cur.appearanceMaterial(), cur.skullTexture(), cur.customModelData(), key.toString(), cur.appearanceItemBase64());
                        }
                        openAppearance(player, packId);
                    }, () -> openAppearance(player, packId));
                }
            }
            case 22 -> coordinator.openPackEdit(player, packId);
        }
    }

    public void openEntryEdit(Player player, String packId, int entryIndex) {
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null || entryIndex < 0 || entryIndex >= pack.entries().size()) {
            coordinator.openPackContents(player, packId, AdminGuiHolder.ContentEditMode.WEIGHT);
            return;
        }
        PackEntry entry = pack.entries().get(entryIndex);
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.PACK_ENTRY_EDIT, packId,
                String.valueOf(entryIndex), 0, AdminGuiHolder.ContentEditMode.DETAILS);
        Inventory inv = Bukkit.createInventory(holder, 27, GuiUtils.MM.deserialize("<aqua><bold>編輯獎勵項目：" + entry.id() + "</bold></aqua>"));
        holder.setInventory(inv);
        GuiUtils.fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        boolean hasB64 = entry.serializedItem() != null && !entry.serializedItem().isBlank();
        inv.setItem(10, GuiUtils.button(entry.material(), "<yellow>物品與材質</yellow>",
                List.of("<gray>目前材質：<white>" + entry.material().name() + "</white>",
                        "<gray>模式：<white>" + (hasB64 ? "無損 NBT 物品" : "簡易材質/名稱") + "</white>",
                        "<aqua>拿物品點擊</aqua> <gray>替換為該 NBT 物品</gray>",
                        "<green>空手左鍵</green> <gray>輸入材質並轉為簡易設定</gray>")));

        inv.setItem(11, GuiUtils.button(Material.NAME_TAG, "<yellow>顯示名稱</yellow>",
                List.of("<gray>目前：" + entry.displayName(), "<green>點擊修改（支援 MiniMessage）</green>")));

        List<String> lorePreview = new ArrayList<>();
        lorePreview.add("<gray>目前行數：<white>" + entry.lore().size() + "</white>");
        for (int i = 0; i < Math.min(3, entry.lore().size()); i++) {
            lorePreview.add("<dark_gray>- " + entry.lore().get(i));
        }
        lorePreview.add("");
        lorePreview.add("<aqua>左鍵</aqua> <gray>新增一行 Lore</gray>");
        lorePreview.add("<red>右鍵</red> <gray>移除最後一行 Lore</gray>");
        inv.setItem(12, GuiUtils.button(Material.WRITABLE_BOOK, "<aqua>說明文字 (Lore)</aqua>", lorePreview));

        List<String> cmdPreview = new ArrayList<>();
        cmdPreview.add("<gray>目前指令數：<white>" + entry.commands().size() + "</white>（有指令時不發物品）");
        for (int i = 0; i < Math.min(3, entry.commands().size()); i++) {
            cmdPreview.add("<dark_gray>/" + entry.commands().get(i));
        }
        cmdPreview.add("");
        cmdPreview.add("<aqua>左鍵</aqua> <gray>新增指令（可用 %player%）</gray>");
        cmdPreview.add("<red>右鍵</red> <gray>移除最後一條指令</gray>");
        inv.setItem(13, GuiUtils.button(Material.COMMAND_BLOCK, "<gold>執行指令 (Commands)</gold>", cmdPreview));

        inv.setItem(14, GuiUtils.button(Material.ANVIL, "<gold>抽取權重</gold>",
                List.of("<gray>目前：<yellow>" + String.format("%.1f", entry.weight()) + "</yellow>",
                        "<aqua>左鍵 +1</aqua>｜<aqua>右鍵 -1</aqua>｜<aqua>Shift+左鍵 輸入</aqua>")));

        inv.setItem(15, GuiUtils.button(Material.CHEST_MINECART, "<aqua>發放數量</aqua>",
                List.of("<gray>目前：<yellow>" + entry.amount() + "</yellow>",
                        "<aqua>左鍵 +1</aqua>｜<aqua>右鍵 -1</aqua>｜<aqua>Shift+左鍵 輸入</aqua>")));

        inv.setItem(16, GuiUtils.button(Material.TNT, "<red>刪除此項目</red>",
                List.of("<red>點擊後於聊天室確認刪除</red>")));

        inv.setItem(22, GuiUtils.button(Material.OAK_DOOR, "<yellow>返回內容物列表</yellow>", List.of()));
        player.openInventory(inv);
    }

    public void handleEntryEditClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        event.setCancelled(true);
        String packId = holder.getTargetId();
        int idx;
        try {
            idx = Integer.parseInt(holder.getSubKey());
        } catch (NumberFormatException e) {
            coordinator.openPackContents(player, packId, AdminGuiHolder.ContentEditMode.WEIGHT);
            return;
        }
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null || idx < 0 || idx >= pack.entries().size()) {
            coordinator.openPackContents(player, packId, AdminGuiHolder.ContentEditMode.WEIGHT);
            return;
        }
        PackEntry entry = pack.entries().get(idx);
        ClickType click = event.getClick();
        int slot = event.getRawSlot();

        switch (slot) {
            case 10 -> {
                ItemStack cursor = event.getCursor();
                if (cursor != null && !cursor.getType().isAir()) {
                    String b64 = ItemSerializer.toBase64(ItemSerializer.cloneWithAmount(cursor, 1));
                    PackEntry updated = new PackEntry(entry.id(), entry.weight(), cursor.getType(), entry.amount(),
                            ItemSerializer.getDisplayName(cursor), entry.lore(), entry.commands(), b64);
                    updateEntry(pack, idx, updated);
                    openEntryEdit(player, packId, idx);
                } else {
                    coordinator.getPromptManager().prompt(player, "請輸入新的材質 Material（例如 DIAMOND）：", input -> {
                        Material mat = Material.matchMaterial(input.trim());
                        RandomPack curPack = coordinator.getPackManager().getPack(packId);
                        if (curPack != null && idx < curPack.entries().size() && mat != null && !mat.isAir()) {
                            PackEntry cur = curPack.entries().get(idx);
                            PackEntry updated = new PackEntry(cur.id(), cur.weight(), mat, cur.amount(),
                                    cur.displayName(), cur.lore(), cur.commands(), "");
                            updateEntry(curPack, idx, updated);
                        }
                        openEntryEdit(player, packId, idx);
                    }, () -> openEntryEdit(player, packId, idx));
                }
            }
            case 11 -> coordinator.getPromptManager().prompt(player, "請輸入顯示名稱（支援 MiniMessage）：", input -> {
                RandomPack curPack = coordinator.getPackManager().getPack(packId);
                if (curPack != null && idx < curPack.entries().size()) {
                    PackEntry cur = curPack.entries().get(idx);
                    updateEntry(curPack, idx, new PackEntry(cur.id(), cur.weight(), cur.material(), cur.amount(),
                            input, cur.lore(), cur.commands(), ""));
                }
                openEntryEdit(player, packId, idx);
            }, () -> openEntryEdit(player, packId, idx));
            case 12 -> {
                if (click.isRightClick()) {
                    List<String> lore = new ArrayList<>(entry.lore());
                    if (!lore.isEmpty()) lore.remove(lore.size() - 1);
                    updateEntry(pack, idx, new PackEntry(entry.id(), entry.weight(), entry.material(), entry.amount(),
                            entry.displayName(), lore, entry.commands(), entry.serializedItem()));
                    openEntryEdit(player, packId, idx);
                } else {
                    coordinator.getPromptManager().prompt(player, "請輸入要新增的 Lore 文字（支援 MiniMessage）：", input -> {
                        RandomPack curPack = coordinator.getPackManager().getPack(packId);
                        if (curPack != null && idx < curPack.entries().size()) {
                            PackEntry cur = curPack.entries().get(idx);
                            List<String> lore = new ArrayList<>(cur.lore());
                            lore.add(input);
                            updateEntry(curPack, idx, new PackEntry(cur.id(), cur.weight(), cur.material(), cur.amount(),
                                    cur.displayName(), lore, cur.commands(), ""));
                        }
                        openEntryEdit(player, packId, idx);
                    }, () -> openEntryEdit(player, packId, idx));
                }
            }
            case 13 -> {
                if (click.isRightClick()) {
                    List<String> cmds = new ArrayList<>(entry.commands());
                    if (!cmds.isEmpty()) cmds.remove(cmds.size() - 1);
                    updateEntry(pack, idx, new PackEntry(entry.id(), entry.weight(), entry.material(), entry.amount(),
                            entry.displayName(), entry.lore(), cmds, entry.serializedItem()));
                    openEntryEdit(player, packId, idx);
                } else {
                    coordinator.getPromptManager().prompt(player, "請輸入指令（免加 /，可用 %player%）：", input -> {
                        RandomPack curPack = coordinator.getPackManager().getPack(packId);
                        if (curPack != null && idx < curPack.entries().size()) {
                            PackEntry cur = curPack.entries().get(idx);
                            List<String> cmds = new ArrayList<>(cur.commands());
                            String clean = input.trim();
                            if (clean.startsWith("/")) clean = clean.substring(1).trim();
                            if (!clean.isEmpty()) cmds.add(clean);
                            updateEntry(curPack, idx, new PackEntry(cur.id(), cur.weight(), cur.material(), cur.amount(),
                                    cur.displayName(), cur.lore(), cmds, cur.serializedItem()));
                        }
                        openEntryEdit(player, packId, idx);
                    }, () -> openEntryEdit(player, packId, idx));
                }
            }
            case 14 -> {
                if (click == ClickType.SHIFT_LEFT) {
                    coordinator.getPromptManager().prompt(player, "請輸入新權重（> 0）：", input -> {
                        RandomPack curPack = coordinator.getPackManager().getPack(packId);
                        if (curPack != null && idx < curPack.entries().size()) {
                            PackEntry cur = curPack.entries().get(idx);
                            try {
                                double w = Double.parseDouble(input.trim());
                                if (Double.isFinite(w)) {
                                    w = Math.max(0.1, w);
                                    updateEntry(curPack, idx, new PackEntry(cur.id(), w, cur.material(), cur.amount(),
                                            cur.displayName(), cur.lore(), cur.commands(), cur.serializedItem()));
                                }
                            } catch (NumberFormatException ignored) {
                            }
                        }
                        openEntryEdit(player, packId, idx);
                    }, () -> openEntryEdit(player, packId, idx));
                } else {
                    double next = Math.max(1.0, entry.weight() + (click.isLeftClick() ? 1.0 : -1.0));
                    updateEntry(pack, idx, new PackEntry(entry.id(), next, entry.material(), entry.amount(),
                            entry.displayName(), entry.lore(), entry.commands(), entry.serializedItem()));
                    openEntryEdit(player, packId, idx);
                }
            }
            case 15 -> {
                if (click == ClickType.SHIFT_LEFT) {
                    coordinator.getPromptManager().prompt(player, "請輸入發放數量（1 ~ 64）：", input -> {
                        RandomPack curPack = coordinator.getPackManager().getPack(packId);
                        if (curPack != null && idx < curPack.entries().size()) {
                            PackEntry cur = curPack.entries().get(idx);
                            try {
                                int amt = Math.max(1, Math.min(64, Integer.parseInt(input.trim())));
                                updateEntry(curPack, idx, new PackEntry(cur.id(), cur.weight(), cur.material(), amt,
                                        cur.displayName(), cur.lore(), cur.commands(), cur.serializedItem()));
                            } catch (NumberFormatException ignored) {
                            }
                        }
                        openEntryEdit(player, packId, idx);
                    }, () -> openEntryEdit(player, packId, idx));
                } else {
                    int next = Math.max(1, Math.min(64, entry.amount() + (click.isLeftClick() ? 1 : -1)));
                    updateEntry(pack, idx, new PackEntry(entry.id(), entry.weight(), entry.material(), next,
                            entry.displayName(), entry.lore(), entry.commands(), entry.serializedItem()));
                    openEntryEdit(player, packId, idx);
                }
            }
            case 16 -> coordinator.getPromptManager().prompt(player, "請輸入 confirm 確認刪除此獎勵項目：", input -> {
                RandomPack curPack = coordinator.getPackManager().getPack(packId);
                if (curPack != null && idx < curPack.entries().size() && "confirm".equalsIgnoreCase(input.trim())) {
                    List<PackEntry> entries = new ArrayList<>(curPack.entries());
                    entries.remove(idx);
                    savePackWithEntries(curPack, entries);
                    coordinator.openPackContents(player, packId, AdminGuiHolder.ContentEditMode.WEIGHT);
                } else {
                    openEntryEdit(player, packId, idx);
                }
            }, () -> openEntryEdit(player, packId, idx));
            case 22 -> coordinator.openPackContents(player, packId, AdminGuiHolder.ContentEditMode.WEIGHT);
        }
    }

    private void savePackAppearance(RandomPack pack, String material, String skull, int cmd, String itemModel, String b64) {
        coordinator.getPackManager().savePack(new RandomPack(
                pack.id(), pack.displayName(), pack.mode(), pack.expireHours(),
                material, skull, cmd, itemModel, b64,
                pack.price(), pack.currency(), pack.dailyLimit(), pack.totalLimit(),
                pack.entries(), pack.totalWeight()
        ));
    }

    private void updateEntry(RandomPack pack, int idx, PackEntry updated) {
        List<PackEntry> entries = new ArrayList<>(pack.entries());
        entries.set(idx, updated);
        savePackWithEntries(pack, entries);
    }

    private void savePackWithEntries(RandomPack pack, List<PackEntry> entries) {
        double totalWeight = entries.stream().mapToDouble(PackEntry::weight).sum();
        coordinator.getPackManager().savePack(new RandomPack(
                pack.id(), pack.displayName(), pack.mode(), pack.expireHours(),
                pack.appearanceMaterial(), pack.skullTexture(), pack.customModelData(), pack.itemModel(),
                pack.appearanceItemBase64(), pack.price(), pack.currency(), pack.dailyLimit(), pack.totalLimit(),
                entries, totalWeight
        ));
    }
}
