package dev.avery.acheckin.gui.shop;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

/**
 * 玩家禮包商店 GUI InventoryHolder。
 */
public class PackShopHolder implements InventoryHolder {
    private final int page;
    private Inventory inventory;

    public PackShopHolder(int page) {
        this.page = page;
    }

    public int getPage() {
        return page;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
