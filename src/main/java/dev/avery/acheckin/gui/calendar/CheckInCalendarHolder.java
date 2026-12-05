package dev.avery.acheckin.gui.calendar;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

/**
 * 玩家簽到日曆與進度總覽 GUI InventoryHolder。
 */
public class CheckInCalendarHolder implements InventoryHolder {
    private final int todaySlot;
    private final boolean todayAvailable;
    private final int shopSlot;
    private final int closeSlot;
    private Inventory inventory;

    public CheckInCalendarHolder(int todaySlot, boolean todayAvailable, int shopSlot, int closeSlot) {
        this.todaySlot = todaySlot;
        this.todayAvailable = todayAvailable;
        this.shopSlot = shopSlot;
        this.closeSlot = closeSlot;
    }

    public int getTodaySlot() {
        return todaySlot;
    }

    public boolean isTodayAvailable() {
        return todayAvailable;
    }

    public int getShopSlot() {
        return shopSlot;
    }

    public int getCloseSlot() {
        return closeSlot;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
