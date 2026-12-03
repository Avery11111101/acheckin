package dev.avery.acheckin.pack;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

public class PackPreviewHolder implements InventoryHolder {
    private final String packId;
    private final String boxUuid;
    private final int openSlot;
    private final int closeSlot;
    private Inventory inventory;

    public PackPreviewHolder(String packId) {
        this(packId, null, -1, 0);
    }

    public PackPreviewHolder(String packId, String boxUuid, int openSlot, int closeSlot) {
        this.packId = packId;
        this.boxUuid = boxUuid;
        this.openSlot = openSlot;
        this.closeSlot = closeSlot;
    }

    public String getPackId() {
        return packId;
    }

    public String getBoxUuid() {
        return boxUuid;
    }

    public int getOpenSlot() {
        return openSlot;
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
