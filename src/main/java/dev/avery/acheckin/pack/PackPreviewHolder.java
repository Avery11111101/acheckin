package dev.avery.acheckin.pack;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

public class PackPreviewHolder implements InventoryHolder {
    private final String packId;
    private Inventory inventory;

    public PackPreviewHolder(String packId) {
        this.packId = packId;
    }

    public String getPackId() {
        return packId;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
