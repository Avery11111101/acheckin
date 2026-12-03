package dev.avery.acheckin.gui.admin;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

/**
 * 管理員編輯面板通用 InventoryHolder，記錄當前頁面與上下文資訊。
 */
public class AdminGuiHolder implements InventoryHolder {
    public enum PageType {
        MAIN,
        CONFIG_MENU,
        PACK_LIST,
        PACK_EDIT,
        PACK_APPEARANCE,
        PACK_CONTENTS,
        PACK_ENTRY_EDIT,
        REWARD_LIST,
        REWARD_EDIT,
        HOLIDAY_LIST,
        HOLIDAY_EDIT,
        COMMAND_LIST,
        SELECTOR
    }

    public enum ContentEditMode {
        WEIGHT,
        AMOUNT,
        DETAILS,
        DELETE
    }

    private final PageType pageType;
    private final String targetId;
    private final String subKey;
    private final int page;
    private final ContentEditMode contentEditMode;
    private Inventory inventory;

    public AdminGuiHolder(PageType pageType, String targetId, String subKey, int page, ContentEditMode contentEditMode) {
        this.pageType = pageType;
        this.targetId = targetId;
        this.subKey = subKey;
        this.page = page;
        this.contentEditMode = contentEditMode;
    }

    public AdminGuiHolder(PageType pageType) {
        this(pageType, "", "", 0, ContentEditMode.WEIGHT);
    }

    public PageType getPageType() {
        return pageType;
    }

    public String getTargetId() {
        return targetId;
    }

    public String getSubKey() {
        return subKey;
    }

    public int getPage() {
        return page;
    }

    public ContentEditMode getContentEditMode() {
        return contentEditMode;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
