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
 * 隨機禮包單一獎勵項目，支援完整 NBT Base64 序列化或傳統 YAML 材質欄位。
 */
public record PackEntry(
        String id,
        double weight,
        Material material,
        int amount,
        String displayName,
        List<String> lore,
        List<String> commands,
        String serializedItem
) {
    /**
     * 建構實際發放或預覽用的 ItemStack（優先從 serializedItem 無損還原所有 NBT / DataComponents）。
     */
    public ItemStack buildItemStack(MiniMessage miniMessage) {
        if (serializedItem != null && !serializedItem.isBlank()) {
            ItemStack restored = ItemSerializer.fromBase64(serializedItem);
            if (restored != null && !restored.getType().isAir()) {
                return ItemSerializer.cloneWithAmount(restored, amount);
            }
        }
        ItemStack item = new ItemStack(material, Math.max(1, Math.min(amount, material.getMaxStackSize())));
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(miniMessage.deserialize(displayName).decoration(TextDecoration.ITALIC, false));
            if (lore != null && !lore.isEmpty()) {
                List<Component> loreComps = new ArrayList<>();
                for (String line : lore) {
                    loreComps.add(miniMessage.deserialize(line).decoration(TextDecoration.ITALIC, false));
                }
                meta.lore(loreComps);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    /**
     * 取得可讀顯示名稱（供抽獎公告與 Discord Webhook 使用）。
     */
    public String resolveDisplayLabel(MiniMessage miniMessage) {
        if (serializedItem != null && !serializedItem.isBlank()) {
            ItemStack restored = ItemSerializer.fromBase64(serializedItem);
            if (restored != null) {
                return ItemSerializer.getDisplayName(restored) + (amount > 1 ? " x" + amount : "");
            }
        }
        return displayName;
    }
}
