package dev.avery.acheckin.gui.calendar;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.time.LocalDate;
import java.util.Collections;
import java.util.Map;

/**
 * 玩家簽到日曆與進度總覽 GUI InventoryHolder。
 */
public class CheckInCalendarHolder implements InventoryHolder {
    private final int todaySlot;
    private final boolean todayAvailable;
    private final int shopSlot;
    private final int closeSlot;
    private final Map<Integer, LocalDate> makeupSlots;
    private Inventory inventory;

    public CheckInCalendarHolder(int todaySlot, boolean todayAvailable, int shopSlot, int closeSlot) {
        this(todaySlot, todayAvailable, shopSlot, closeSlot, Map.of());
    }

    public CheckInCalendarHolder(int todaySlot, boolean todayAvailable, int shopSlot, int closeSlot,
                                 Map<Integer, LocalDate> makeupSlots) {
        this.todaySlot = todaySlot;
        this.todayAvailable = todayAvailable;
        this.shopSlot = shopSlot;
        this.closeSlot = closeSlot;
        this.makeupSlots = makeupSlots != null ? Collections.unmodifiableMap(makeupSlots) : Map.of();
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

    public LocalDate getMakeupDateAt(int slot) {
        return makeupSlots.get(slot);
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
