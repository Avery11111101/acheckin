package dev.avery.acheckin.gui.shop;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;

/**
 * 玩家禮包商店 GUI InventoryHolder。
 */
public class PackShopHolder implements InventoryHolder {
    private final int page;
    private final int totalPages;
    private final Runnable onReturn;
    private final Map<Integer, String> slotPackIds = new HashMap<>();
    private final Map<String, int[]> packStats = new HashMap<>();
    private final Map<String, Integer> effectiveDailyLimits = new HashMap<>();
    private Inventory inventory;

    public PackShopHolder(int page) {
        this(page, 1, null);
    }

    public PackShopHolder(int page, int totalPages) {
        this(page, totalPages, null);
    }

    public PackShopHolder(int page, int totalPages, Runnable onReturn) {
        this.page = page;
        this.totalPages = Math.max(1, totalPages);
        this.onReturn = onReturn;
    }

    public Runnable getOnReturn() {
        return onReturn;
    }

    public int getPage() {
        return page;
    }

    public int getTotalPages() {
        return totalPages;
    }

    public void setSlotPackId(int slot, String packId) {
        slotPackIds.put(slot, packId);
    }

    public String getPackIdAt(int slot) {
        return slotPackIds.get(slot);
    }

    public void setPackStats(String packId, int[] stats) {
        if (packId != null && stats != null) {
            packStats.put(packId, stats);
        }
    }

    public int[] getPackStats(String packId) {
        return packStats.getOrDefault(packId, new int[]{0, 0});
    }

    public void setEffectiveDailyLimit(String packId, int limit) {
        if (packId != null) {
            effectiveDailyLimits.put(packId, limit);
        }
    }

    public int getEffectiveDailyLimit(String packId) {
        return effectiveDailyLimits.getOrDefault(packId, -1);
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
