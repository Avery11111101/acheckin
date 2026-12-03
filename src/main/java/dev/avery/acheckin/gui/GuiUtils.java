package dev.avery.acheckin.gui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 箱子 GUI 共用建構輔助工具。
 */
public final class GuiUtils {
    public static final MiniMessage MM = MiniMessage.miniMessage();

    private GuiUtils() {}

    public static ItemStack button(Material mat, String nameMm, List<String> loreMm) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(MM.deserialize(nameMm).decoration(TextDecoration.ITALIC, false));
            if (loreMm != null && !loreMm.isEmpty()) {
                List<Component> lore = new ArrayList<>();
                for (String line : loreMm) {
                    lore.add(MM.deserialize(line).decoration(TextDecoration.ITALIC, false));
                }
                meta.lore(lore);
            }
            item.setItemMeta(meta);
        }
        return item;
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
