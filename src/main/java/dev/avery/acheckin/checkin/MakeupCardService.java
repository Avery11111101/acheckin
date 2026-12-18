package dev.avery.acheckin.checkin;

import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.pack.ItemSerializer;
import dev.avery.acheckin.pack.LimitFormulaEvaluator;
import dev.avery.acheckin.storage.DatabaseManager;
import dev.avery.acheckin.storage.PlayerCheckInData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * 補簽卡核心服務：負責實體補簽卡建構與 PDC 辨識、系統/實體雙軌發放與扣除、
 * 自動吸收至系統額度，以及漸進消耗公式與相鄰補簽天數計算。
 */
public class MakeupCardService {
    public enum DeliveryMode {
        AUTO,
        SYSTEM,
        ITEM
    }

    public record ConsumptionPlan(int fromSystem, int fromInventory) {
        public int total() {
            return fromSystem + fromInventory;
        }
    }

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final DatabaseManager databaseManager;
    private final NamespacedKey makeupCardKey;
    private volatile Consumer<PlayerCheckInData> cacheUpdater;

    public MakeupCardService(JavaPlugin plugin, ConfigManager configManager, DatabaseManager databaseManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.databaseManager = databaseManager;
        this.makeupCardKey = plugin != null ? new NamespacedKey(plugin, "makeup_card") : null;
    }

    public void setCacheUpdater(Consumer<PlayerCheckInData> cacheUpdater) {
        this.cacheUpdater = cacheUpdater;
    }

    public boolean isMakeupCard(ItemStack item) {
        if (item == null || item.getType().isAir() || makeupCardKey == null) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        Byte flag = meta.getPersistentDataContainer().get(makeupCardKey, PersistentDataType.BYTE);
        return flag != null && flag == (byte) 1;
    }

    /**
     * 依 config.yml 的 makeup.item 設定建構指定數量的實體補簽卡物品。
     */
    public ItemStack createMakeupCardItem(int amount) {
        int safeAmount = Math.max(1, amount);
        ConfigurationSection itemSec = configManager.getConfig().getConfigurationSection("makeup.item");
        ItemStack base = null;
        if (itemSec != null) {
            String base64 = itemSec.getString("item-base64", "");
            if (base64 != null && !base64.isBlank()) {
                ItemStack restored = ItemSerializer.fromBase64(base64);
                if (restored != null && !restored.getType().isAir()) {
                    base = restored.clone();
                }
            }
        }
        if (base == null) {
            String matName = itemSec != null ? itemSec.getString("material", "PAPER") : "PAPER";
            Material mat = Material.matchMaterial(matName != null ? matName : "PAPER");
            if (mat == null || mat.isAir()) mat = Material.PAPER;
            base = new ItemStack(mat, 1);
            ItemMeta meta = base.getItemMeta();
            if (meta != null) {
                String name = itemSec != null ? itemSec.getString("name", "<gold><bold>補簽卡</bold></gold>") : "<gold><bold>補簽卡</bold></gold>";
                meta.displayName(MINI.deserialize(name).decoration(TextDecoration.ITALIC, false));
                List<String> loreRaw = itemSec != null ? itemSec.getStringList("lore") : List.of();
                if (!loreRaw.isEmpty()) {
                    List<Component> lore = new ArrayList<>();
                    for (String line : loreRaw) {
                        lore.add(MINI.deserialize(line).decoration(TextDecoration.ITALIC, false));
                    }
                    meta.lore(lore);
                }
                int cmd = itemSec != null ? itemSec.getInt("custom-model-data", 0) : 0;
                if (cmd > 0) {
                    meta.setCustomModelData(cmd);
                }
                String itemModel = itemSec != null ? itemSec.getString("item-model", "") : "";
                if (itemModel != null && !itemModel.isBlank()) {
                    NamespacedKey modelKey = NamespacedKey.fromString(itemModel.trim());
                    if (modelKey != null) {
                        meta.setItemModel(modelKey);
                    }
                }
                boolean glow = itemSec == null || itemSec.getBoolean("glow", true);
                if (glow) {
                    meta.setEnchantmentGlintOverride(true);
                }
                base.setItemMeta(meta);
            }
        }
        ItemMeta meta = base.getItemMeta();
        if (meta != null && makeupCardKey != null) {
            meta.getPersistentDataContainer().set(makeupCardKey, PersistentDataType.BYTE, (byte) 1);
            base.setItemMeta(meta);
        }
        base.setAmount(Math.min(safeAmount, base.getMaxStackSize()));
        return base;
    }

    /**
     * 計算玩家背包內的實體補簽卡總數量。
     */
    public int countInventoryCards(Player player) {
        if (player == null) return 0;
        int total = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (isMakeupCard(item)) {
                total += item.getAmount();
            }
        }
        ItemStack offhand = player.getInventory().getItemInOffHand();
        if (isMakeupCard(offhand)) {
            total += offhand.getAmount();
        }
        return total;
    }

    /**
     * 從玩家背包移除指定數量的實體補簽卡，回傳實際移除的數量。
     */
    public int removeInventoryCards(Player player, int amount) {
        if (player == null || amount <= 0) return 0;
        int remaining = amount;
        PlayerInventory inv = player.getInventory();
        ItemStack[] contents = inv.getStorageContents();
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i];
            if (!isMakeupCard(item)) continue;
            int take = Math.min(remaining, item.getAmount());
            int left = item.getAmount() - take;
            contents[i] = left > 0 ? item.asQuantity(left) : null;
            remaining -= take;
        }
        inv.setStorageContents(contents);

        if (remaining > 0) {
            ItemStack offhand = inv.getItemInOffHand();
            if (isMakeupCard(offhand)) {
                int take = Math.min(remaining, offhand.getAmount());
                int left = offhand.getAmount() - take;
                inv.setItemInOffHand(left > 0 ? offhand.asQuantity(left) : null);
                remaining -= take;
            }
        }
        return amount - remaining;
    }

    /**
     * 發放實體補簽卡物品到玩家背包（滿袋時掉落在腳邊）。
     */
    public void givePhysicalCards(Player player, int amount) {
        if (player == null || amount <= 0) return;
        int remaining = amount;
        while (remaining > 0) {
            ItemStack stack = createMakeupCardItem(remaining);
            int givenNow = stack.getAmount();
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(stack);
            for (ItemStack drop : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), drop);
            }
            remaining -= givenNow;
        }
    }

    /**
     * 依指定 DeliveryMode 或 config.yml 的 storage-mode 發放補簽卡。
     * 回傳實際走系統額度（true）或實體物品（false）。
     */
    public CompletableFuture<Boolean> giveMakeupCards(Player player, int amount, DeliveryMode mode) {
        if (player == null || amount <= 0) {
            return CompletableFuture.completedFuture(false);
        }
        boolean toSystem = resolveToSystem(mode);
        if (toSystem) {
            return adjustSystemCards(player.getUniqueId(), player.getName(), amount)
                    .thenApply(ignored -> true);
        }
        givePhysicalCards(player, amount);
        return CompletableFuture.completedFuture(false);
    }

    public boolean resolveToSystem(DeliveryMode mode) {
        if (mode == DeliveryMode.SYSTEM) return true;
        if (mode == DeliveryMode.ITEM) return false;
        return "SYSTEM".equals(configManager.getMakeupStorageMode());
    }

    /**
     * 增減系統補簽卡額度並同步更新記憶體快取。
     */
    public CompletableFuture<Integer> adjustSystemCards(UUID uuid, String playerName, int delta) {
        return databaseManager.adjustMakeupCards(uuid, playerName, delta).thenApply(newBalance -> {
            refreshCacheAsync(uuid, playerName);
            return newBalance;
        });
    }

    /**
     * 設定系統補簽卡額度並同步更新記憶體快取。
     */
    public CompletableFuture<Integer> setSystemCards(UUID uuid, String playerName, int amount) {
        return databaseManager.setMakeupCards(uuid, playerName, amount).thenApply(newBalance -> {
            refreshCacheAsync(uuid, playerName);
            return newBalance;
        });
    }

    private void refreshCacheAsync(UUID uuid, String playerName) {
        Consumer<PlayerCheckInData> updater = this.cacheUpdater;
        if (updater != null) {
            databaseManager.loadPlayer(uuid, playerName).thenAccept(data -> {
                if (data != null) {
                    updater.accept(data);
                }
            });
        }
    }

    /**
     * 將玩家背包中全部（或指定數量）實體補簽卡吸收轉入系統額度。
     * 回傳實際轉入的張數（CompletableFuture）。
     */
    public CompletableFuture<Integer> depositInventoryCards(Player player, int maxAmount) {
        if (player == null || maxAmount <= 0) {
            return CompletableFuture.completedFuture(0);
        }
        int available = countInventoryCards(player);
        int toDeposit = Math.min(available, maxAmount);
        if (toDeposit <= 0) {
            return CompletableFuture.completedFuture(0);
        }
        int removed = removeInventoryCards(player, toDeposit);
        if (removed <= 0) {
            return CompletableFuture.completedFuture(0);
        }
        return adjustSystemCards(player.getUniqueId(), player.getName(), removed)
                .handle((newBal, ex) -> {
                    if (ex != null) {
                        // DB 寫入失敗時退還實體補簽卡
                        if (plugin != null && plugin.isEnabled() && player.isOnline()) {
                            player.getScheduler().run(plugin, t -> givePhysicalCards(player, removed), null);
                        }
                        throw new RuntimeException(ex);
                    }
                    return removed;
                });
    }

    /**
     * 計算並行模式下的扣款方案（優先扣系統額度，不足再扣背包實體卡）。
     * 若總額不足回傳 null。
     */
    public static ConsumptionPlan planConsumption(String storageMode, int systemBalance, int inventoryCount, int cost) {
        int safeCost = Math.max(1, cost);
        int safeSystem = Math.max(0, systemBalance);
        int safeInv = Math.max(0, inventoryCount);
        String mode = storageMode != null ? storageMode.toUpperCase() : "BOTH";
        return switch (mode) {
            case "SYSTEM" -> safeSystem >= safeCost ? new ConsumptionPlan(safeCost, 0) : null;
            case "ITEM" -> safeInv >= safeCost ? new ConsumptionPlan(0, safeCost) : null;
            default -> {
                if (safeSystem + safeInv < safeCost) {
                    yield null;
                }
                int fromSys = Math.min(safeSystem, safeCost);
                int fromInv = safeCost - fromSys;
                yield new ConsumptionPlan(fromSys, fromInv);
            }
        };
    }

    /**
     * 計算指定目標日期左右相鄰已補簽日（isMakeup == true）的連續總天數。
     * 單獨漏 1 天為 0；與 1 個補簽日相鄰為 1；與 2 個連續補簽日相鄰為 2，以此類推。
     */
    public static int countAdjacentMakeupDays(Set<LocalDate> makeupDates, LocalDate targetDate) {
        if (makeupDates == null || makeupDates.isEmpty() || targetDate == null) {
            return 0;
        }
        int count = 0;
        LocalDate cursor = targetDate.minusDays(1);
        while (makeupDates.contains(cursor)) {
            count++;
            cursor = cursor.minusDays(1);
        }
        cursor = targetDate.plusDays(1);
        while (makeupDates.contains(cursor)) {
            count++;
            cursor = cursor.plusDays(1);
        }
        return count;
    }

    /**
     * 依設定公式計算本次補簽所需張數（最小為 1）。
     */
    public static int computeMakeupCost(String formula, int consecutiveMakeup, int streak, int totalDays) {
        if (formula == null || formula.isBlank()) {
            return 1 + Math.max(0, consecutiveMakeup);
        }
        try {
            int val = LimitFormulaEvaluator.evaluate(formula, Math.max(0, streak), Math.max(0, totalDays), Math.max(0, consecutiveMakeup));
            return Math.max(1, val);
        } catch (IllegalArgumentException e) {
            return 1 + Math.max(0, consecutiveMakeup);
        }
    }
}
