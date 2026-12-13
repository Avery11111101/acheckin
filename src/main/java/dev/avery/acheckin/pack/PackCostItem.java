package dev.avery.acheckin.pack;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 禮包購買所需提交物品之資料模型（支援獨立切換僅材質 ID 或精確 NBT 比對）。
 */
public record PackCostItem(
        String id,
        Material material,
        int amount,
        String displayName,
        List<String> lore,
        String itemBase64,
        boolean matchNbt
) {
    public PackCostItem {
        id = id != null ? id : "";
        material = (material != null && material != Material.AIR) ? material : Material.STONE;
        amount = Math.max(1, amount);
        displayName = displayName != null ? displayName : material.name();
        lore = lore != null ? List.copyOf(lore) : List.of();
        itemBase64 = itemBase64 != null ? itemBase64 : "";
    }

    /**
     * 建構供 GUI 預覽或管理員介面顯示的單一圖示（數量限制為 1~64 顯示）。
     */
    public ItemStack buildDisplayItem(MiniMessage mm) {
        ItemStack restored = !itemBase64.isBlank() ? ItemSerializer.fromBase64(itemBase64) : null;
        ItemStack stack;
        if (restored != null && !restored.getType().isAir()) {
            stack = restored.clone();
        } else {
            stack = new ItemStack(material);
            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                if (!displayName.isBlank() && !displayName.equals(material.name())) {
                    meta.displayName(mm.deserialize(displayName).decoration(TextDecoration.ITALIC, false));
                }
                if (!lore.isEmpty()) {
                    List<Component> parsedLore = new ArrayList<>(lore.size());
                    for (String line : lore) {
                        parsedLore.add(mm.deserialize(line).decoration(TextDecoration.ITALIC, false));
                    }
                    meta.lore(parsedLore);
                }
                stack.setItemMeta(meta);
            }
        }
        stack.setAmount(Math.max(1, Math.min(amount, stack.getMaxStackSize())));
        return stack;
    }

    /**
     * 取得供聊天室或 Lore 顯示的物品名稱 Component。
     */
    public Component resolveDisplayComponent(MiniMessage mm) {
        ItemStack restored = !itemBase64.isBlank() ? ItemSerializer.fromBase64(itemBase64) : null;
        if (restored != null && !restored.getType().isAir()) {
            ItemMeta meta = restored.getItemMeta();
            if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
                return meta.displayName().decoration(TextDecoration.ITALIC, false);
            }
        }
        if (!displayName.isBlank() && !displayName.equals(material.name())) {
            return mm.deserialize(displayName).decoration(TextDecoration.ITALIC, false);
        }
        return Component.translatable(material.translationKey()).decoration(TextDecoration.ITALIC, false);
    }

    public PackCostItem withAmount(int newAmount) {
        return new PackCostItem(id, material, Math.max(1, newAmount), displayName, lore, itemBase64, matchNbt);
    }

    public PackCostItem withMatchNbt(boolean newMatchNbt) {
        return new PackCostItem(id, material, amount, displayName, lore, itemBase64, newMatchNbt);
    }
}
