package dev.avery.acheckin.pack;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

public class PackPreviewHolder implements InventoryHolder {
    private final String packId;
    private final String boxUuid;
    private final int openSlot;
    private final int closeSlot;
    private boolean fromShop;
    private int returnShopPage = -1;
    private int returnSlot = -1;
    private Runnable returnShopCallback;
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

    public boolean isFromShop() {
        return fromShop;
    }

    public void setFromShop(boolean fromShop) {
        this.fromShop = fromShop;
    }

    public int getReturnShopPage() {
        return returnShopPage;
    }

    public void setReturnShopPage(int returnShopPage) {
        this.returnShopPage = returnShopPage;
    }

    public int getReturnSlot() {
        return returnSlot;
    }

    public void setReturnSlot(int returnSlot) {
        this.returnSlot = returnSlot;
    }

    public Runnable getReturnShopCallback() {
        return returnShopCallback;
    }

    public void setReturnShopCallback(Runnable returnShopCallback) {
        this.returnShopCallback = returnShopCallback;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
