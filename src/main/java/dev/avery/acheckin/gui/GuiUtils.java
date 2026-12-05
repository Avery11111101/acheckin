package dev.avery.acheckin.gui;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.ItemSerializer;
import dev.avery.acheckin.pack.RandomPack;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 箱子 GUI 共用建構輔助工具。
 */
public final class GuiUtils {
    public static final MiniMessage MM = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private GuiUtils() {}

    public static ItemStack button(Material mat, String nameMm, List<String> loreMm) {
        Material safeMat = (mat != null && !mat.isAir() && mat.isItem()) ? mat : Material.STONE;
        ItemStack item = new ItemStack(safeMat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(safeUserComponent(nameMm).decoration(TextDecoration.ITALIC, false));
            if (loreMm != null && !loreMm.isEmpty()) {
                List<Component> lore = new ArrayList<>();
                for (String line : loreMm) {
                    lore.add(safeUserComponent(line).decoration(TextDecoration.ITALIC, false));
                }
                meta.lore(lore);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    /**
     * 使用 Adventure Component 建立按鈕（保留各段獨立樣式並取消預設斜體）。
     */
    public static ItemStack button(Material mat, Component name, List<Component> lore) {
        Material safeMat = (mat != null && !mat.isAir() && mat.isItem()) ? mat : Material.STONE;
        return applyMeta(new ItemStack(safeMat), name, lore);
    }

    /**
     * 以既有物品為基底建立按鈕（保留材質、頭顱貼圖、CustomModelData 與 ItemModel）。
     */
    public static ItemStack button(ItemStack baseItem, Component name, List<Component> lore) {
        ItemStack item = (baseItem != null && !baseItem.getType().isAir() && baseItem.getType().isItem())
                ? baseItem.clone()
                : new ItemStack(Material.CHEST);
        item.setAmount(1);
        return applyMeta(item, name, lore);
    }

    private static ItemStack applyMeta(ItemStack item, Component name, List<Component> lore) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(noItalic(name));
            if (lore != null && !lore.isEmpty()) {
                List<Component> cleaned = new ArrayList<>(lore.size());
                for (Component line : lore) {
                    cleaned.add(noItalic(line));
                }
                meta.lore(cleaned);
            } else {
                meta.lore(null);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    /**
     * 透過 MessageManager 語系鍵建立多語系按鈕。
     */
    public static ItemStack langButton(MessageManager mm, Material mat, String nameKey, String loreKey) {
        return langButton(mm, mat, nameKey, Map.of(), Map.of(), loreKey, Map.of(), Map.of());
    }

    public static ItemStack langButton(MessageManager mm, Material mat,
                                       String nameKey, Map<String, String> namePh,
                                       String loreKey, Map<String, String> lorePh) {
        return langButton(mm, mat, nameKey, namePh, Map.of(), loreKey, lorePh, Map.of());
    }

    public static ItemStack langButton(MessageManager mm, Material mat,
                                       String nameKey, Map<String, String> namePh, Map<String, ? extends ComponentLike> nameCompPh,
                                       String loreKey, Map<String, String> lorePh, Map<String, ? extends ComponentLike> loreCompPh) {
        Component name = mm.get(nameKey, namePh, nameCompPh);
        List<Component> lore = loreKey != null && !loreKey.isBlank()
                ? parseLoreList(mm, loreKey, lorePh, loreCompPh)
                : List.of();
        return button(mat, name, lore);
    }

    /**
     * 解析語系檔中的多行 Lore 並進行 Component 佔位符隔離替換。
     */
    public static List<Component> parseLoreList(MessageManager mm, String loreKey,
                                              Map<String, String> placeholders,
                                              Map<String, ? extends ComponentLike> componentPlaceholders) {
        List<String> rawList = mm.getRawList(loreKey);
        List<Component> result = new ArrayList<>(rawList.size());
        for (String line : rawList) {
            Component comp = mm.parse(line, placeholders);
            if (componentPlaceholders != null && !componentPlaceholders.isEmpty()) {
                for (Map.Entry<String, ? extends ComponentLike> entry : componentPlaceholders.entrySet()) {
                    ComponentLike replacement = entry.getValue() != null ? entry.getValue() : Component.empty();
                    comp = comp.replaceText(b -> b.matchLiteral(entry.getKey()).replacement(replacement));
                }
            }
            result.add(noItalic(comp));
        }
        return result;
    }

    /**
     * 安全解析使用者輸入的 MiniMessage 或 legacy § 格式字串，避免未閉合標籤或 § 造成例外與格式污染。
     */
    public static Component safeUserComponent(String raw) {
        if (raw == null || raw.isEmpty()) {
            return Component.empty();
        }
        if (raw.indexOf('§') >= 0) {
            return LEGACY.deserialize(raw);
        }
        try {
            return MM.deserialize(raw);
        } catch (Exception ignored) {
            return Component.text(raw);
        }
    }

    public static Component noItalic(Component comp) {
        Component safe = comp != null ? comp : Component.empty();
        return safe.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /**
     * 為物品加上附魔光澤覆寫，用於標記已選取狀態。
     */
    public static ItemStack addGlint(ItemStack item) {
        if (item == null) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setEnchantmentGlintOverride(true);
            item.setItemMeta(meta);
        }
        return item;
    }

    /**
     * 依禮包外觀設定建構實際禮物盒圖示（供預覽與選擇器使用）。
     */
    public static ItemStack buildPackIcon(RandomPack pack) {
        if (pack == null) return new ItemStack(Material.CHEST);
        ItemStack item = null;
        if (pack.appearanceItemBase64() != null && !pack.appearanceItemBase64().isBlank()) {
            item = ItemSerializer.fromBase64(pack.appearanceItemBase64());
        }
        if (item == null || item.getType().isAir() || !item.getType().isItem()) {
            Material mat = pack.appearanceMaterial() != null ? Material.matchMaterial(pack.appearanceMaterial()) : null;
            if (mat == null || mat.isAir() || !mat.isItem()) {
                mat = Material.CHEST;
            }
            item = new ItemStack(mat);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                if (mat == Material.PLAYER_HEAD && meta instanceof SkullMeta skullMeta
                        && pack.skullTexture() != null && !pack.skullTexture().isBlank()) {
                    try {
                        PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID());
                        profile.setProperty(new ProfileProperty("textures", pack.skullTexture()));
                        skullMeta.setPlayerProfile(profile);
                    } catch (Exception ignored) {
                    }
                }
                if (pack.customModelData() > 0) {
                    meta.setCustomModelData(pack.customModelData());
                }
                if (pack.itemModel() != null && !pack.itemModel().isBlank()) {
                    NamespacedKey modelKey = NamespacedKey.fromString(pack.itemModel());
                    if (modelKey != null) {
                        meta.setItemModel(modelKey);
                    }
                }
                item.setItemMeta(meta);
            }
        }
        item.setAmount(1);
        return item;
    }

    /**
     * 從 ItemStack 抽取現有 Lore 文字並序列化為 MiniMessage 清單。
     */
    public static List<String> extractLoreStrings(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return List.of();
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasLore() || meta.lore() == null) return List.of();
        List<Component> comps = meta.lore();
        List<String> lines = new ArrayList<>(comps.size());
        for (Component c : comps) {
            lines.add(MM.serialize(c));
        }
        return lines;
    }

    /**
     * 判斷是否為標準左鍵或右鍵點擊（排除中鍵、Q 鍵、數字鍵與副手切換鍵等誤觸）。
     */
    public static boolean isLeftOrRight(ClickType click) {
        return click != null && (click.isLeftClick() || click.isRightClick());
    }

    /**
     * 將游標上的取樣物品安全退回玩家背包（不消耗亦不洗物品），並清空游標。
     */
    public static void returnCursorToInventory(Player player, InventoryClickEvent event) {
        ItemStack cursor = event.getCursor();
        if (cursor == null || cursor.getType().isAir()) return;
        ItemStack copy = cursor.clone();
        event.getView().setCursor(null);
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(copy);
        for (ItemStack leftover : leftovers.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
    }

    /**
     * 將權重四捨五入至小數點後兩位並限制下限為 0.1。
     */
    public static double clampWeight(double weight) {
        if (!Double.isFinite(weight)) return 0.1;
        double rounded = Math.round(weight * 100.0) / 100.0;
        return Math.max(0.1, rounded);
    }

    public static String formatWeight(double weight) {
        double rounded = Math.round(weight * 100.0) / 100.0;
        if (Math.abs(rounded * 10.0 - Math.round(rounded * 10.0)) < 1e-6) {
            return String.format(Locale.ROOT, "%.1f", rounded);
        }
        return String.format(Locale.ROOT, "%.2f", rounded);
    }

    public static void fillRow(Inventory inv, int rowStart, Material mat) {
        ItemStack pane = button(mat, " ", List.of());
        for (int i = rowStart; i < rowStart + 9 && i < inv.getSize(); i++) {
            inv.setItem(i, pane);
        }
    }

    public static void fillBorder(Inventory inv, Material mat) {
        ItemStack pane = button(mat, " ", List.of());
        int size = inv.getSize();
        int rows = size / 9;
        for (int i = 0; i < size; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == rows - 1 || col == 0 || col == 8) {
                inv.setItem(i, pane);
            }
        }
    }
}
