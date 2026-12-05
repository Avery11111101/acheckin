package dev.avery.acheckin.pack;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Base64;
import java.util.logging.Logger;

/**
 * Paper 原生 ItemStack 無損 NBT / DataComponents Base64 序列化工具。
 */
public final class ItemSerializer {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final Logger FALLBACK_LOGGER = Logger.getLogger(ItemSerializer.class.getName());

    private ItemSerializer() {}

    /**
     * 將 ItemStack（含完整 NBT / DataComponents）序列化為 Base64 字串。
     */
    public static String toBase64(ItemStack item) {
        if (item == null || item.getType().isAir()) return null;
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    /**
     * 從 Base64 字串反序列化還原完整 ItemStack；失敗時記錄警告並回傳 null。
     */
    public static ItemStack fromBase64(String base64) {
        if (base64 == null || base64.isBlank()) return null;
        try {
            byte[] bytes = Base64.getDecoder().decode(base64);
            return ItemStack.deserializeBytes(bytes);
        } catch (Exception e) {
            logWarning("反序列化 Base64 物品失敗：" + e.getMessage());
            return null;
        }
    }

    private static void logWarning(String message) {
        if (Bukkit.getServer() != null) {
            Bukkit.getLogger().warning("[ACheckIn] " + message);
        } else {
            FALLBACK_LOGGER.warning(message);
        }
    }

    /**
     * 複製 ItemStack 並指定堆疊數量（不超過材質最大堆疊上限）。
     */
    public static ItemStack cloneWithAmount(ItemStack source, int amount) {
        ItemStack copy = source.clone();
        copy.setAmount(Math.max(1, Math.min(amount, copy.getMaxStackSize())));
        return copy;
    }

    /**
     * 取得物品的可讀顯示名稱（優先取自訂 displayName，否則取材質名稱）。
     */
    public static String getDisplayName(ItemStack item) {
        if (item == null) return "AIR";
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            Component comp = meta.displayName();
            if (comp != null) {
                String plain = PLAIN.serialize(comp);
                if (!plain.isBlank()) return plain;
            }
        }
        return item.getType().name();
    }

    /**
     * 取得物品的聊天框顯示 Component：有自訂名稱時保留原樣式，否則回傳 Minecraft 原生翻譯鍵，
     * 讓玩家客戶端自動依本地語言設定顯示（不在插件內建翻譯字典）。
     */
    public static Component getDisplayComponent(ItemStack item) {
        if (item == null) return Component.text("AIR");
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            Component comp = meta.displayName();
            if (comp != null && !PLAIN.serialize(comp).isBlank()) {
                return comp;
            }
        }
        return Component.translatable(item);
    }
}
