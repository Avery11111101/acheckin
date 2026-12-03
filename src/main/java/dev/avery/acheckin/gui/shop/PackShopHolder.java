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
    private final Map<Integer, String> slotPackIds = new HashMap<>();
    private Inventory inventory;

    public PackShopHolder(int page) {
        this.page = page;
    }

    public int getPage() {
        return page;
    }

    public void setSlotPackId(int slot, String packId) {
        slotPackIds.put(slot, packId);
    }

    public String getPackIdAt(int slot) {
        return slotPackIds.get(slot);
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
