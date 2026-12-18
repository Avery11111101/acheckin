package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.gui.GuiUtils;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.ItemSerializer;
import dev.avery.acheckin.pack.PackEntry;
import dev.avery.acheckin.pack.RandomPack;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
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

/**
 * 禮包外觀詳細設定與單一獎勵項目（名稱、Lore、指令、材質、無損 NBT 保存）編輯面板。
 */
public class AdminPackEntryMenu {
    private static final int LORE_PAGE_SIZE = 45;
    private final AdminPanelCoordinator coordinator;

    private record EntryLookup(RandomPack pack, int index, PackEntry entry) {}

    public AdminPackEntryMenu(AdminPanelCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public void openAppearance(Player player, String packId) {
        openAppearance(player, packId, 0);
    }

    public void openAppearance(Player player, String packId, int returnListPage) {
        MessageManager mm = coordinator.getMessageManager();
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null) {
            mm.send(player, "admin-gui.pack-not-found", Map.of("%pack%", packId));
            coordinator.openPackList(player, returnListPage);
            return;
        }
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.PACK_APPEARANCE, packId, "", 0,
                AdminGuiHolder.ContentEditMode.WEIGHT, returnListPage, "");
        Inventory inv = Bukkit.createInventory(holder, 27,
                mm.get("admin-gui.pack-appearance-title", Map.of("%pack%", packId)));
        holder.setInventory(inv);
        GuiUtils.fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        String notSet = mm.getPlain("admin-gui.not-set", Map.of());
        String configured = mm.getPlain("admin-gui.configured", Map.of());

        boolean hasB64 = pack.appearanceItemBase64() != null && !pack.appearanceItemBase64().isBlank();
        String customStatus = hasB64
                ? mm.getPlain("admin-gui.pack-app-custom-set", Map.of())
                : mm.getPlain("admin-gui.pack-app-custom-unset", Map.of());
        inv.setItem(10, GuiUtils.button(
                hasB64 ? GuiUtils.buildPackIcon(pack) : new ItemStack(Material.ITEM_FRAME),
                mm.get("admin-gui.app-custom-name"),
                GuiUtils.parseLoreList(mm, "admin-gui.app-custom-lore", Map.of("%status%", customStatus), Map.of())));

        inv.setItem(11, GuiUtils.langButton(mm, Material.CHEST,
                "admin-gui.app-mat-name", Map.of(),
                "admin-gui.app-mat-lore", Map.of("%value%", pack.appearanceMaterial())));

        inv.setItem(13, GuiUtils.langButton(mm, Material.PLAYER_HEAD,
                "admin-gui.app-skull-name", Map.of(),
                "admin-gui.app-skull-lore", Map.of("%value%", pack.skullTexture().isEmpty() ? notSet : configured)));

        inv.setItem(14, GuiUtils.langButton(mm, Material.PAINTING,
                "admin-gui.app-cmd-name", Map.of(),
                "admin-gui.app-cmd-lore", Map.of("%value%", String.valueOf(pack.customModelData()))));

        inv.setItem(16, GuiUtils.langButton(mm, Material.GLOW_ITEM_FRAME,
                "admin-gui.app-model-name", Map.of(),
                "admin-gui.app-model-lore", Map.of("%value%", pack.itemModel().isEmpty() ? notSet : pack.itemModel())));

        inv.setItem(22, GuiUtils.button(Material.OAK_DOOR, mm.get("admin-gui.back-pack-edit"), List.of()));
        player.openInventory(inv);
    }

    public void handleAppearanceClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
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
            coordinator.openPackList(player, returnListPage);
            return;
        }

        switch (rawSlot) {
            case 10 -> {
                ItemStack cursor = event.getCursor();
                if (cursor != null && !cursor.getType().isAir()) {
                    String b64 = ItemSerializer.toBase64(ItemSerializer.cloneWithAmount(cursor, 1));
                    GuiUtils.returnCursorToInventory(player, event);
                    if (b64 != null) {
                        savePackAppearance(pack, pack.appearanceMaterial(), pack.skullTexture(), pack.customModelData(), pack.itemModel(), b64);
                    }
                    openAppearance(player, packId, returnListPage);
                } else if (click.isRightClick()) {
                    savePackAppearance(pack, pack.appearanceMaterial(), pack.skullTexture(), pack.customModelData(), pack.itemModel(), "");
                    openAppearance(player, packId, returnListPage);
                }
            }
            case 11 -> coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-app-material", Map.of()), input -> {
                Material mat = Material.matchMaterial(input.trim());
                if (mat == null || mat.isAir() || !mat.isItem()) {
                    return mm.getPlain("admin-gui.err-invalid-material", Map.of());
                }
                RandomPack cur = coordinator.getPackManager().getPack(packId);
                if (cur != null) {
                    savePackAppearance(cur, mat.name(), cur.skullTexture(), cur.customModelData(), cur.itemModel(), cur.appearanceItemBase64());
                }
                openAppearance(player, packId, returnListPage);
                return null;
            }, () -> openAppearance(player, packId, returnListPage));
            case 13 -> {
                if (click.isRightClick()) {
                    savePackAppearance(pack, pack.appearanceMaterial(), "", pack.customModelData(), pack.itemModel(), pack.appearanceItemBase64());
                    openAppearance(player, packId, returnListPage);
                } else {
                    coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-skull-texture", Map.of()), input -> {
                        String trimmed = input.trim();
                        if (trimmed.isEmpty()) {
                            return mm.getPlain("admin-gui.err-empty-text", Map.of());
                        }
                        RandomPack cur = coordinator.getPackManager().getPack(packId);
                        if (cur != null) {
                            savePackAppearance(cur, cur.appearanceMaterial(), trimmed, cur.customModelData(), cur.itemModel(), cur.appearanceItemBase64());
                        }
                        openAppearance(player, packId, returnListPage);
                        return null;
                    }, () -> openAppearance(player, packId, returnListPage));
                }
            }
            case 14 -> {
                if (click == ClickType.SHIFT_LEFT) {
                    coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-cmd", Map.of()), input -> {
                        int cmd;
                        try {
                            cmd = Integer.parseInt(input.trim());
                        } catch (NumberFormatException e) {
                            return mm.getPlain("admin-gui.err-invalid-number", Map.of());
                        }
                        if (cmd < 0) {
                            return mm.getPlain("admin-gui.err-invalid-int-min", Map.of("%min%", "0"));
                        }
                        RandomPack cur = coordinator.getPackManager().getPack(packId);
                        if (cur != null) {
                            savePackAppearance(cur, cur.appearanceMaterial(), cur.skullTexture(), cmd, cur.itemModel(), cur.appearanceItemBase64());
                        }
                        openAppearance(player, packId, returnListPage);
                        return null;
                    }, () -> openAppearance(player, packId, returnListPage));
                } else {
                    int next = Math.max(0, pack.customModelData() + (click.isLeftClick() ? 1 : -1));
                    savePackAppearance(pack, pack.appearanceMaterial(), pack.skullTexture(), next, pack.itemModel(), pack.appearanceItemBase64());
                    openAppearance(player, packId, returnListPage);
                }
            }
            case 16 -> {
                if (click.isRightClick()) {
                    savePackAppearance(pack, pack.appearanceMaterial(), pack.skullTexture(), pack.customModelData(), "", pack.appearanceItemBase64());
                    openAppearance(player, packId, returnListPage);
                } else {
                    coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-item-model", Map.of()), input -> {
                        NamespacedKey key = NamespacedKey.fromString(input.trim());
                        if (key == null) {
                            return mm.getPlain("admin-gui.err-invalid-namespaced-key", Map.of());
                        }
                        RandomPack cur = coordinator.getPackManager().getPack(packId);
                        if (cur != null) {
                            savePackAppearance(cur, cur.appearanceMaterial(), cur.skullTexture(), cur.customModelData(), key.toString(), cur.appearanceItemBase64());
                        }
                        openAppearance(player, packId, returnListPage);
                        return null;
                    }, () -> openAppearance(player, packId, returnListPage));
                }
            }
            case 22 -> coordinator.openPackEdit(player, packId, returnListPage);
        }
    }

    public void openEntryEdit(Player player, String packId, int entryIndex) {
        openEntryEdit(player, packId, entryIndex, AdminGuiHolder.ContentEditMode.WEIGHT, 0);
    }

    public void openEntryEdit(Player player, String packId, int entryIndex,
                              AdminGuiHolder.ContentEditMode returnMode, int returnListPage) {
        MessageManager mm = coordinator.getMessageManager();
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null) {
            mm.send(player, "admin-gui.pack-not-found", Map.of("%pack%", packId));
            coordinator.openPackList(player, returnListPage);
            return;
        }
        if (entryIndex < 0 || entryIndex >= pack.entries().size()) {
            mm.send(player, "admin-gui.entry-not-found");
            coordinator.openPackContents(player, packId, returnMode, returnListPage);
            return;
        }
        renderEntryEdit(player, pack, entryIndex, pack.entries().get(entryIndex), returnMode, returnListPage);
    }

    public void openEntryEditById(Player player, String packId, String entryId,
                                  AdminGuiHolder.ContentEditMode returnMode, int returnListPage) {
        MessageManager mm = coordinator.getMessageManager();
        EntryLookup lookup = findEntry(packId, entryId, "");
        if (lookup == null) {
            if (coordinator.getPackManager().getPack(packId) == null) {
                mm.send(player, "admin-gui.pack-not-found", Map.of("%pack%", packId));
                coordinator.openPackList(player, returnListPage);
            } else {
                mm.send(player, "admin-gui.entry-not-found");
                coordinator.openPackContents(player, packId, returnMode, returnListPage);
            }
            return;
        }
        renderEntryEdit(player, lookup.pack(), lookup.index(), lookup.entry(), returnMode, returnListPage);
    }

    private void renderEntryEdit(Player player, RandomPack pack, int entryIndex, PackEntry entry,
                                 AdminGuiHolder.ContentEditMode returnMode, int returnListPage) {
        MessageManager mm = coordinator.getMessageManager();
        String packId = pack.id();
        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.PACK_ENTRY_EDIT, packId,
                String.valueOf(entryIndex), 0, returnMode, returnListPage, entry.id());
        Inventory inv = Bukkit.createInventory(holder, 27,
                mm.get("admin-gui.pack-entry-edit-title", Map.of("%entry%", entry.id())));
        holder.setInventory(inv);
        GuiUtils.fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        boolean hasB64 = entry.serializedItem() != null && !entry.serializedItem().isBlank();
        ItemStack restored = hasB64 ? ItemSerializer.fromBase64(entry.serializedItem()) : null;
        boolean validNbt = restored != null && !restored.getType().isAir();

        String itemModeStr = mm.getPlain(validNbt ? "admin-gui.entry-mode-nbt" : "admin-gui.entry-mode-simple", Map.of());
        ItemStack slot10Icon = validNbt ? restored : new ItemStack(entry.material());
        inv.setItem(10, GuiUtils.button(slot10Icon,
                mm.get("admin-gui.entry-item-name"),
                GuiUtils.parseLoreList(mm, "admin-gui.entry-item-lore", Map.of(
                        "%material%", entry.material().name(),
                        "%mode%", itemModeStr), Map.of())));

        Component displayComp = validNbt
                ? ItemSerializer.getDisplayComponent(restored)
                : GuiUtils.safeUserComponent(entry.displayName());
        inv.setItem(11, GuiUtils.langButton(mm, Material.NAME_TAG,
                "admin-gui.entry-display-name", Map.of(), Map.of(),
                "admin-gui.entry-display-lore", Map.of(),
                Map.of("%display%", displayComp)));

        List<Component> lorePreview = new ArrayList<>();
        lorePreview.add(GuiUtils.noItalic(mm.get("admin-gui.entry-lore-count",
                Map.of("%count%", String.valueOf(entry.lore().size())))));
        for (int i = 0; i < Math.min(3, entry.lore().size()); i++) {
            lorePreview.add(GuiUtils.noItalic(mm.get("admin-gui.entry-lore-preview-line",
                    Map.of("%index%", String.valueOf(i + 1)),
                    Map.of("%line%", GuiUtils.safeUserComponent(entry.lore().get(i))))));
        }
        lorePreview.add(Component.empty());
        lorePreview.addAll(GuiUtils.parseLoreList(mm, "admin-gui.entry-lore-actions", Map.of(), Map.of()));
        inv.setItem(12, GuiUtils.button(Material.WRITABLE_BOOK, mm.get("admin-gui.entry-lore-name"), lorePreview));

        List<Component> cmdPreview = new ArrayList<>();
        cmdPreview.add(GuiUtils.noItalic(mm.get("admin-gui.entry-cmds-count",
                Map.of("%count%", String.valueOf(entry.commands().size())))));
        for (int i = 0; i < Math.min(3, entry.commands().size()); i++) {
            cmdPreview.add(GuiUtils.noItalic(mm.get("admin-gui.entry-cmd-preview-line",
                    Map.of("%cmd%", entry.commands().get(i)))));
        }
        cmdPreview.add(Component.empty());
        cmdPreview.addAll(GuiUtils.parseLoreList(mm, "admin-gui.entry-cmds-actions", Map.of(), Map.of()));
        inv.setItem(13, GuiUtils.button(Material.COMMAND_BLOCK, mm.get("admin-gui.entry-cmds-name"), cmdPreview));

        inv.setItem(14, GuiUtils.langButton(mm, Material.ANVIL,
                "admin-gui.entry-weight-name", Map.of(),
                "admin-gui.entry-weight-lore", Map.of("%weight%", GuiUtils.formatWeight(entry.weight()))));

        inv.setItem(15, GuiUtils.langButton(mm, Material.CHEST_MINECART,
                "admin-gui.entry-amount-name", Map.of(),
                "admin-gui.entry-amount-lore", Map.of("%amount%", String.valueOf(entry.amount()))));

        inv.setItem(16, GuiUtils.langButton(mm, Material.TNT,
                "admin-gui.entry-delete-name", Map.of(),
                "admin-gui.entry-delete-lore", Map.of()));

        inv.setItem(20, GuiUtils.langButton(mm, Material.FILLED_MAP,
                "admin-gui.entry-makeup-cards-name", Map.of("%amount%", String.valueOf(entry.makeupCards())),
                "admin-gui.entry-makeup-cards-lore", Map.of("%amount%", String.valueOf(entry.makeupCards()))));

        inv.setItem(22, GuiUtils.button(Material.OAK_DOOR, mm.get("admin-gui.back-contents"), List.of()));
        player.openInventory(inv);
    }

    public void handleEntryEditClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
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
        String entryId = holder.getEntryId();
        AdminGuiHolder.ContentEditMode returnMode = holder.getContentEditMode();
        int returnListPage = holder.getReturnListPage();
        MessageManager mm = coordinator.getMessageManager();

        EntryLookup lookup = findEntry(packId, entryId, holder.getSubKey());
        if (lookup == null) {
            if (coordinator.getPackManager().getPack(packId) == null) {
                mm.send(player, "admin-gui.pack-not-found", Map.of("%pack%", packId));
                coordinator.openPackList(player, returnListPage);
            } else {
                mm.send(player, "admin-gui.entry-not-found");
                coordinator.openPackContents(player, packId, returnMode, returnListPage);
            }
            return;
        }

        RandomPack pack = lookup.pack();
        int idx = lookup.index();
        PackEntry entry = lookup.entry();

        switch (rawSlot) {
            case 10 -> {
                ItemStack cursor = event.getCursor();
                if (cursor != null && !cursor.getType().isAir()) {
                    ItemStack template = ItemSerializer.cloneWithAmount(cursor, 1);
                    String b64 = ItemSerializer.toBase64(template);
                    GuiUtils.returnCursorToInventory(player, event);
                    if (b64 != null) {
                        PackEntry updated = new PackEntry(entry.id(), entry.weight(), template.getType(), entry.amount(),
                                ItemSerializer.getDisplayName(template), GuiUtils.extractLoreStrings(template),
                                entry.commands(), b64, entry.makeupCards());
                        updateEntry(pack, idx, updated);
                    }
                    openEntryEditById(player, packId, entry.id(), returnMode, returnListPage);
                } else if (click.isLeftClick()) {
                    coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-entry-material", Map.of()), input -> {
                        Material mat = Material.matchMaterial(input.trim());
                        if (mat == null || mat.isAir() || !mat.isItem()) {
                            return mm.getPlain("admin-gui.err-invalid-material", Map.of());
                        }
                        EntryLookup latest = findEntry(packId, entry.id(), "");
                        if (latest != null) {
                            PackEntry cur = latest.entry();
                            updateEntry(latest.pack(), latest.index(), new PackEntry(cur.id(), cur.weight(), mat, cur.amount(),
                                    cur.displayName(), cur.lore(), cur.commands(), "", cur.makeupCards()));
                        }
                        openEntryEditById(player, packId, entry.id(), returnMode, returnListPage);
                        return null;
                    }, () -> openEntryEditById(player, packId, entry.id(), returnMode, returnListPage));
                }
            }
            case 11 -> coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-entry-display", Map.of()), input -> {
                if (input.trim().isEmpty()) {
                    return mm.getPlain("admin-gui.err-empty-text", Map.of());
                }
                EntryLookup latest = findEntry(packId, entry.id(), "");
                if (latest != null) {
                    PackEntry updated = applyDisplayNamePreservingNbt(latest.entry(), input);
                    updateEntry(latest.pack(), latest.index(), updated);
                }
                openEntryEditById(player, packId, entry.id(), returnMode, returnListPage);
                return null;
            }, () -> openEntryEditById(player, packId, entry.id(), returnMode, returnListPage));
            case 12 -> {
                if (click.isRightClick()) {
                    coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-entry-lore-add", Map.of()), input -> {
                        EntryLookup latest = findEntry(packId, entry.id(), "");
                        if (latest != null) {
                            PackEntry cur = latest.entry();
                            List<String> lore = new ArrayList<>(cur.lore());
                            lore.add(input);
                            updateEntry(latest.pack(), latest.index(), applyLorePreservingNbt(cur, lore));
                        }
                        openEntryEditById(player, packId, entry.id(), returnMode, returnListPage);
                        return null;
                    }, () -> openEntryEditById(player, packId, entry.id(), returnMode, returnListPage));
                } else if (click.isLeftClick()) {
                    openLoreList(player, packId, entry.id(), 0, returnMode, returnListPage);
                }
            }
            case 13 -> {
                if (click.isRightClick()) {
                    coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-add-command", Map.of()), input -> {
                        String clean = normalizeCommand(input);
                        if (clean.isEmpty()) {
                            return mm.getPlain("admin-gui.err-empty-text", Map.of());
                        }
                        EntryLookup latest = findEntry(packId, entry.id(), "");
                        if (latest != null) {
                            PackEntry cur = latest.entry();
                            List<String> cmds = new ArrayList<>(cur.commands());
                            cmds.add(clean);
                            updateEntry(latest.pack(), latest.index(), new PackEntry(cur.id(), cur.weight(), cur.material(),
                                    cur.amount(), cur.displayName(), cur.lore(), cmds, cur.serializedItem(), cur.makeupCards()));
                        }
                        openEntryEditById(player, packId, entry.id(), returnMode, returnListPage);
                        return null;
                    }, () -> openEntryEditById(player, packId, entry.id(), returnMode, returnListPage));
                } else if (click.isLeftClick()) {
                    coordinator.openCommandList(player, "packentry:" + packId + ":" + entry.id(), 0, returnListPage);
                }
            }
            case 14 -> {
                if (click == ClickType.SHIFT_LEFT) {
                    coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-entry-weight", Map.of()), input -> {
                        double w;
                        try {
                            w = Double.parseDouble(input.trim());
                        } catch (NumberFormatException e) {
                            return mm.getPlain("admin-gui.err-invalid-number", Map.of());
                        }
                        if (!Double.isFinite(w) || w < 0.1) {
                            return mm.getPlain("admin-gui.err-invalid-double-min", Map.of("%min%", "0.1"));
                        }
                        EntryLookup latest = findEntry(packId, entry.id(), "");
                        if (latest != null) {
                            PackEntry cur = latest.entry();
                            updateEntry(latest.pack(), latest.index(), new PackEntry(cur.id(), GuiUtils.clampWeight(w),
                                    cur.material(), cur.amount(), cur.displayName(), cur.lore(), cur.commands(), cur.serializedItem(), cur.makeupCards()));
                        }
                        openEntryEditById(player, packId, entry.id(), returnMode, returnListPage);
                        return null;
                    }, () -> openEntryEditById(player, packId, entry.id(), returnMode, returnListPage));
                } else {
                    double next = GuiUtils.clampWeight(entry.weight() + (click.isLeftClick() ? 1.0 : -1.0));
                    updateEntry(pack, idx, new PackEntry(entry.id(), next, entry.material(), entry.amount(),
                            entry.displayName(), entry.lore(), entry.commands(), entry.serializedItem(), entry.makeupCards()));
                    openEntryEditById(player, packId, entry.id(), returnMode, returnListPage);
                }
            }
            case 15 -> {
                if (click == ClickType.SHIFT_LEFT) {
                    coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-entry-amount", Map.of()), input -> {
                        int amt;
                        try {
                            amt = Integer.parseInt(input.trim());
                        } catch (NumberFormatException e) {
                            return mm.getPlain("admin-gui.err-invalid-number", Map.of());
                        }
                        if (amt < 1 || amt > 64) {
                            return mm.getPlain("admin-gui.err-invalid-int-range", Map.of("%min%", "1", "%max%", "64"));
                        }
                        EntryLookup latest = findEntry(packId, entry.id(), "");
                        if (latest != null) {
                            PackEntry cur = latest.entry();
                            updateEntry(latest.pack(), latest.index(), new PackEntry(cur.id(), cur.weight(),
                                    cur.material(), amt, cur.displayName(), cur.lore(), cur.commands(), cur.serializedItem(), cur.makeupCards()));
                        }
                        openEntryEditById(player, packId, entry.id(), returnMode, returnListPage);
                        return null;
                    }, () -> openEntryEditById(player, packId, entry.id(), returnMode, returnListPage));
                } else {
                    int next = Math.clamp(entry.amount() + (click.isLeftClick() ? 1 : -1), 1, 64);
                    updateEntry(pack, idx, new PackEntry(entry.id(), entry.weight(), entry.material(), next,
                            entry.displayName(), entry.lore(), entry.commands(), entry.serializedItem(), entry.makeupCards()));
                    openEntryEditById(player, packId, entry.id(), returnMode, returnListPage);
                }
            }
            case 16 -> coordinator.getPromptManager().promptValidated(player,
                    mm.getPlain("admin-gui.prompt-confirm-delete-entry", Map.of("%entry%", entry.id())),
                    input -> {
                        if (!"confirm".equalsIgnoreCase(input.trim())) {
                            return mm.getPlain("admin-gui.err-confirm-required", Map.of());
                        }
                        EntryLookup latest = findEntry(packId, entry.id(), "");
                        if (latest != null) {
                            List<PackEntry> entries = new ArrayList<>(latest.pack().entries());
                            entries.remove(latest.index());
                            savePackWithEntries(latest.pack(), entries);
                        }
                        coordinator.openPackContents(player, packId, returnMode, returnListPage);
                        return null;
                    }, () -> openEntryEditById(player, packId, entry.id(), returnMode, returnListPage));
            case 20 -> {
                if (click == ClickType.SHIFT_LEFT) {
                    coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-makeup-cards", Map.of()), input -> {
                        int amt;
                        try {
                            amt = Integer.parseInt(input.trim());
                        } catch (NumberFormatException e) {
                            return mm.getPlain("admin-gui.err-invalid-number", Map.of());
                        }
                        if (amt < 0 || amt > 1000) {
                            return mm.getPlain("admin-gui.err-invalid-int-range", Map.of("%min%", "0", "%max%", "1000"));
                        }
                        EntryLookup latest = findEntry(packId, entry.id(), "");
                        if (latest != null) {
                            PackEntry cur = latest.entry();
                            updateEntry(latest.pack(), latest.index(), new PackEntry(cur.id(), cur.weight(),
                                    cur.material(), cur.amount(), cur.displayName(), cur.lore(), cur.commands(), cur.serializedItem(), amt));
                        }
                        openEntryEditById(player, packId, entry.id(), returnMode, returnListPage);
                        return null;
                    }, () -> openEntryEditById(player, packId, entry.id(), returnMode, returnListPage));
                } else {
                    int next = Math.clamp(entry.makeupCards() + (click.isLeftClick() ? 1 : -1), 0, 1000);
                    updateEntry(pack, idx, new PackEntry(entry.id(), entry.weight(), entry.material(), entry.amount(),
                            entry.displayName(), entry.lore(), entry.commands(), entry.serializedItem(), next));
                    openEntryEditById(player, packId, entry.id(), returnMode, returnListPage);
                }
            }
            case 22 -> coordinator.openPackContents(player, packId, returnMode, returnListPage);
        }
    }

    /**
     * 開啟獎勵項目 Lore 逐行管理介面（支援分頁、指定行編輯、上下排序與確認刪除）。
     */
    public void openLoreList(Player player, String packId, String entryId, int page,
                             AdminGuiHolder.ContentEditMode returnMode, int returnListPage) {
        MessageManager mm = coordinator.getMessageManager();
        EntryLookup lookup = findEntry(packId, entryId, "");
        if (lookup == null) {
            if (coordinator.getPackManager().getPack(packId) == null) {
                mm.send(player, "admin-gui.pack-not-found", Map.of("%pack%", packId));
                coordinator.openPackList(player, returnListPage);
            } else {
                mm.send(player, "admin-gui.entry-not-found");
                coordinator.openPackContents(player, packId, returnMode, returnListPage);
            }
            return;
        }
        List<String> loreLines = lookup.entry().lore();
        int totalPages = Math.max(1, (int) Math.ceil(loreLines.size() / (double) LORE_PAGE_SIZE));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        AdminGuiHolder holder = new AdminGuiHolder(AdminGuiHolder.PageType.PACK_ENTRY_LORE, packId, "",
                safePage, returnMode, returnListPage, entryId);
        Inventory inv = Bukkit.createInventory(holder, 54,
                mm.get("admin-gui.entry-lore-list-title", Map.of("%entry%", entryId)));
        holder.setInventory(inv);

        int start = safePage * LORE_PAGE_SIZE;
        for (int i = 0; i < LORE_PAGE_SIZE && start + i < loreLines.size(); i++) {
            int lineIdx = start + i;
            String rawLine = loreLines.get(lineIdx);
            Component title = mm.get("admin-gui.entry-lore-item-name", Map.of("%index%", String.valueOf(lineIdx + 1)));
            List<Component> lore = GuiUtils.parseLoreList(mm, "admin-gui.entry-lore-item-lore", Map.of(),
                    Map.of("%line%", GuiUtils.safeUserComponent(rawLine)));
            inv.setItem(i, GuiUtils.button(Material.PAPER, title, lore));
        }

        GuiUtils.fillRow(inv, 45, Material.GRAY_STAINED_GLASS_PANE);
        if (safePage > 0) {
            inv.setItem(45, GuiUtils.button(Material.ARROW, mm.get("admin-gui.prev-page"), List.of()));
        }
        inv.setItem(47, GuiUtils.button(Material.OAK_DOOR, mm.get("admin-gui.back"), List.of()));
        inv.setItem(49, GuiUtils.langButton(mm, Material.PAPER,
                "admin-gui.page-info", Map.of("%page%", String.valueOf(safePage + 1), "%total%", String.valueOf(totalPages)),
                "admin-gui.page-info-lore", Map.of("%count%", String.valueOf(loreLines.size()))));
        inv.setItem(51, GuiUtils.langButton(mm, Material.EMERALD,
                "admin-gui.entry-lore-add-name", Map.of(),
                "admin-gui.entry-lore-add-lore", Map.of()));
        if (start + LORE_PAGE_SIZE < loreLines.size()) {
            inv.setItem(53, GuiUtils.button(Material.ARROW, mm.get("admin-gui.next-page"), List.of()));
        }
        player.openInventory(inv);
    }

    public void handleLoreListClick(Player player, AdminGuiHolder holder, InventoryClickEvent event) {
        event.setCancelled(true);
        ClickType click = event.getClick();
        if (!GuiUtils.isLeftOrRight(click)) return;

        String packId = holder.getTargetId();
        String entryId = holder.getEntryId();
        int page = holder.getPage();
        AdminGuiHolder.ContentEditMode returnMode = holder.getContentEditMode();
        int returnListPage = holder.getReturnListPage();
        MessageManager mm = coordinator.getMessageManager();

        EntryLookup lookup = findEntry(packId, entryId, "");
        if (lookup == null) {
            if (coordinator.getPackManager().getPack(packId) == null) {
                mm.send(player, "admin-gui.pack-not-found", Map.of("%pack%", packId));
                coordinator.openPackList(player, returnListPage);
            } else {
                mm.send(player, "admin-gui.entry-not-found");
                coordinator.openPackContents(player, packId, returnMode, returnListPage);
            }
            return;
        }

        List<String> lines = new ArrayList<>(lookup.entry().lore());
        int slot = event.getRawSlot();

        if (slot == 45 && page > 0) {
            openLoreList(player, packId, entryId, page - 1, returnMode, returnListPage);
            return;
        }
        if (slot == 47) {
            openEntryEditById(player, packId, entryId, returnMode, returnListPage);
            return;
        }
        if (slot == 51) {
            coordinator.getPromptManager().promptValidated(player, mm.getPlain("admin-gui.prompt-entry-lore-add", Map.of()), input -> {
                EntryLookup latest = findEntry(packId, entryId, "");
                if (latest != null) {
                    PackEntry cur = latest.entry();
                    List<String> updatedLore = new ArrayList<>(cur.lore());
                    updatedLore.add(input);
                    updateEntry(latest.pack(), latest.index(), applyLorePreservingNbt(cur, updatedLore));
                    int lastPage = Math.max(0, (updatedLore.size() - 1) / LORE_PAGE_SIZE);
                    openLoreList(player, packId, entryId, lastPage, returnMode, returnListPage);
                } else {
                    coordinator.openPackContents(player, packId, returnMode, returnListPage);
                }
                return null;
            }, () -> openLoreList(player, packId, entryId, page, returnMode, returnListPage));
            return;
        }
        if (slot == 53 && (page + 1) * LORE_PAGE_SIZE < lines.size()) {
            openLoreList(player, packId, entryId, page + 1, returnMode, returnListPage);
            return;
        }

        if (slot >= 0 && slot < LORE_PAGE_SIZE) {
            int idx = page * LORE_PAGE_SIZE + slot;
            if (idx >= lines.size()) return;
            String expectedLine = lines.get(idx);

            if (click == ClickType.SHIFT_LEFT && idx > 0) {
                Collections.swap(lines, idx, idx - 1);
                updateEntry(lookup.pack(), lookup.index(), applyLorePreservingNbt(lookup.entry(), lines));
                openLoreList(player, packId, entryId, page, returnMode, returnListPage);
            } else if (click == ClickType.SHIFT_RIGHT && idx < lines.size() - 1) {
                Collections.swap(lines, idx, idx + 1);
                updateEntry(lookup.pack(), lookup.index(), applyLorePreservingNbt(lookup.entry(), lines));
                openLoreList(player, packId, entryId, page, returnMode, returnListPage);
            } else if (click.isRightClick()) {
                coordinator.getPromptManager().promptValidated(player,
                        mm.getPlain("admin-gui.prompt-confirm-delete-lore", Map.of("%index%", String.valueOf(idx + 1))),
                        input -> {
                            if (!"confirm".equalsIgnoreCase(input.trim())) {
                                return mm.getPlain("admin-gui.err-confirm-required", Map.of());
                            }
                            EntryLookup latest = findEntry(packId, entryId, "");
                            if (latest != null) {
                                PackEntry cur = latest.entry();
                                List<String> latestLines = new ArrayList<>(cur.lore());
                                if (idx < latestLines.size() && latestLines.get(idx).equals(expectedLine)) {
                                    latestLines.remove(idx);
                                    updateEntry(latest.pack(), latest.index(), applyLorePreservingNbt(cur, latestLines));
                                }
                                int maxPage = Math.max(0, (Math.max(1, latestLines.size()) - 1) / LORE_PAGE_SIZE);
                                openLoreList(player, packId, entryId, Math.min(page, maxPage), returnMode, returnListPage);
                            } else {
                                coordinator.openPackContents(player, packId, returnMode, returnListPage);
                            }
                            return null;
                        }, () -> openLoreList(player, packId, entryId, page, returnMode, returnListPage));
            } else if (click.isLeftClick()) {
                coordinator.getPromptManager().promptValidated(player,
                        mm.getPlain("admin-gui.prompt-entry-lore-edit", Map.of("%index%", String.valueOf(idx + 1))),
                        input -> {
                            EntryLookup latest = findEntry(packId, entryId, "");
                            if (latest != null) {
                                PackEntry cur = latest.entry();
                                List<String> latestLines = new ArrayList<>(cur.lore());
                                if (idx < latestLines.size() && latestLines.get(idx).equals(expectedLine)) {
                                    latestLines.set(idx, input);
                                    updateEntry(latest.pack(), latest.index(), applyLorePreservingNbt(cur, latestLines));
                                }
                                openLoreList(player, packId, entryId, page, returnMode, returnListPage);
                            } else {
                                coordinator.openPackContents(player, packId, returnMode, returnListPage);
                            }
                            return null;
                        }, () -> openLoreList(player, packId, entryId, page, returnMode, returnListPage));
            }
        }
    }

    /**
     * 更新顯示名稱並保留 serializedItem 內的完整附魔、屬性、藥水與 NBT 資料。
     */
    private PackEntry applyDisplayNamePreservingNbt(PackEntry cur, String newDisplayName) {
        String b64 = cur.serializedItem();
        if (b64 == null || b64.isBlank()) {
            return new PackEntry(cur.id(), cur.weight(), cur.material(), cur.amount(),
                    newDisplayName, cur.lore(), cur.commands(), "", cur.makeupCards());
        }
        ItemStack restored = ItemSerializer.fromBase64(b64);
        if (restored == null || restored.getType().isAir()) {
            return new PackEntry(cur.id(), cur.weight(), cur.material(), cur.amount(),
                    newDisplayName, cur.lore(), cur.commands(), b64, cur.makeupCards());
        }
        ItemMeta meta = restored.getItemMeta();
        if (meta != null) {
            meta.displayName(GuiUtils.noItalic(GuiUtils.safeUserComponent(newDisplayName)));
            restored.setItemMeta(meta);
            String reencoded = ItemSerializer.toBase64(restored);
            if (reencoded != null) {
                b64 = reencoded;
            }
        }
        return new PackEntry(cur.id(), cur.weight(), restored.getType(), cur.amount(),
                ItemSerializer.getDisplayName(restored), cur.lore(), cur.commands(), b64, cur.makeupCards());
    }

    /**
     * 更新 Lore 並同步寫回 serializedItem 的 ItemMeta，確保完整 NBT 無損。
     */
    private PackEntry applyLorePreservingNbt(PackEntry cur, List<String> newLore) {
        String b64 = cur.serializedItem();
        if (b64 == null || b64.isBlank()) {
            return new PackEntry(cur.id(), cur.weight(), cur.material(), cur.amount(),
                    cur.displayName(), newLore, cur.commands(), "", cur.makeupCards());
        }
        ItemStack restored = ItemSerializer.fromBase64(b64);
        if (restored == null || restored.getType().isAir()) {
            return new PackEntry(cur.id(), cur.weight(), cur.material(), cur.amount(),
                    cur.displayName(), newLore, cur.commands(), b64, cur.makeupCards());
        }
        ItemMeta meta = restored.getItemMeta();
        if (meta != null) {
            if (newLore == null || newLore.isEmpty()) {
                meta.lore(null);
            } else {
                List<Component> loreComps = new ArrayList<>(newLore.size());
                for (String line : newLore) {
                    loreComps.add(GuiUtils.noItalic(GuiUtils.safeUserComponent(line)));
                }
                meta.lore(loreComps);
            }
            restored.setItemMeta(meta);
            String reencoded = ItemSerializer.toBase64(restored);
            if (reencoded != null) {
                b64 = reencoded;
            }
        }
        return new PackEntry(cur.id(), cur.weight(), restored.getType(), cur.amount(),
                cur.displayName(), newLore != null ? newLore : List.of(), cur.commands(), b64, cur.makeupCards());
    }

    private EntryLookup findEntry(String packId, String entryId, String fallbackIndexStr) {
        RandomPack pack = coordinator.getPackManager().getPack(packId);
        if (pack == null) return null;
        if (entryId != null && !entryId.isEmpty()) {
            for (int i = 0; i < pack.entries().size(); i++) {
                if (pack.entries().get(i).id().equals(entryId)) {
                    return new EntryLookup(pack, i, pack.entries().get(i));
                }
            }
            return null;
        }
        if (fallbackIndexStr != null && !fallbackIndexStr.isEmpty()) {
            try {
                int idx = Integer.parseInt(fallbackIndexStr);
                if (idx >= 0 && idx < pack.entries().size()) {
                    return new EntryLookup(pack, idx, pack.entries().get(idx));
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private String normalizeCommand(String raw) {
        String clean = raw != null ? raw.trim() : "";
        while (clean.startsWith("/")) {
            clean = clean.substring(1).trim();
        }
        return clean;
    }

    private void savePackAppearance(RandomPack pack, String material, String skull, int cmd, String itemModel, String b64) {
        coordinator.getPackManager().savePack(new RandomPack(
                pack.id(), pack.displayName(), pack.mode(), pack.expireHours(),
                material, skull, cmd, itemModel, b64,
                pack.price(), pack.currency(), pack.dailyLimit(), pack.dailyLimitFormula(), pack.totalLimit(),
                pack.costItems(), pack.entries(), pack.totalWeight()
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
                pack.appearanceItemBase64(), pack.price(), pack.currency(), pack.dailyLimit(),
                pack.dailyLimitFormula(), pack.totalLimit(), pack.costItems(),
                entries, totalWeight
        ));
    }
}
