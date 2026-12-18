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
        String serializedItem,
        int makeupCards
) {
    public PackEntry(
            String id,
            double weight,
            Material material,
            int amount,
            String displayName,
            List<String> lore,
            List<String> commands,
            String serializedItem
    ) {
        this(id, weight, material, amount, displayName, lore, commands, serializedItem, 0);
    }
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
        Material safeMaterial = (material != null && !material.isAir()) ? material : Material.STONE;
        ItemStack item = new ItemStack(safeMaterial, Math.max(1, Math.min(amount, safeMaterial.getMaxStackSize())));
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (hasCustomDisplayName()) {
                meta.displayName(miniMessage.deserialize(displayName).decoration(TextDecoration.ITALIC, false));
            }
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
     * 判斷此項目是否有明確自訂的顯示名稱（排除僅為材質預設名稱或空白的情況）。
     */
    public boolean hasCustomDisplayName() {
        return displayName != null
                && !displayName.isBlank()
                && (material == null || !displayName.equalsIgnoreCase(material.name()));
    }

    /**
     * 取得可讀顯示名稱（供抽獎公告與 Discord Webhook 使用）。
     */
    public String resolveDisplayLabel(MiniMessage miniMessage) {
        if (serializedItem != null && !serializedItem.isBlank()) {
            ItemStack restored = ItemSerializer.fromBase64(serializedItem);
            if (restored != null && !restored.getType().isAir()) {
                return ItemSerializer.getDisplayName(restored) + (amount > 1 ? " x" + amount : "");
            }
        }
        if (displayName != null && !displayName.isBlank()) {
            return displayName;
        }
        return material != null ? material.name() : id;
    }

    /**
     * 取得聊天框顯示用的 Component：無自訂名稱的物品會回傳原版翻譯鍵，由玩家客戶端依本地語言渲染。
     */
    public Component resolveDisplayComponent(MiniMessage miniMessage) {
        Component base = null;
        if (serializedItem != null && !serializedItem.isBlank()) {
            ItemStack restored = ItemSerializer.fromBase64(serializedItem);
            if (restored != null && !restored.getType().isAir()) {
                base = ItemSerializer.getDisplayComponent(restored);
            }
        }
        if (base == null) {
            if (hasCustomDisplayName() || (commands != null && !commands.isEmpty()) || material == null) {
                base = miniMessage.deserialize(displayName != null ? displayName : id);
            } else {
                base = Component.translatable(material);
            }
        }
        boolean isItemReward = commands == null || commands.isEmpty();
        if (isItemReward && amount > 1) {
            return Component.text()
                    .append(base)
                    .append(Component.text(" x" + amount))
                    .build();
        }
        return base;
    }
}
