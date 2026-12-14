package dev.avery.acheckin.gui.shop;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

/**
 * 禮包購買前確認視窗的 InventoryHolder。
 */
public class PackConfirmHolder implements InventoryHolder {
    private final String packId;
    private final int shopPage;
    private final Runnable onReturn;
    private final ConfirmPreference preference;
    private Inventory inventory;

    public PackConfirmHolder(String packId, int shopPage, Runnable onReturn, ConfirmPreference preference) {
        this.packId = packId;
        this.shopPage = shopPage;
        this.onReturn = onReturn;
        this.preference = preference != null ? preference : ConfirmPreference.FOLLOW_GLOBAL;
    }

    public String getPackId() {
        return packId;
    }

    public int getShopPage() {
        return shopPage;
    }

    public Runnable getOnReturn() {
        return onReturn;
    }

    public ConfirmPreference getPreference() {
        return preference;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
