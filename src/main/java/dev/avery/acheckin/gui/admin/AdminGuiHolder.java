package dev.avery.acheckin.gui.admin;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

/**
 * 管理員編輯面板通用 InventoryHolder，記錄當前頁面、目標項目、頁碼、編輯模式與返回頁碼上下文。
 */
public class AdminGuiHolder implements InventoryHolder {
    public enum PageType {
        MAIN,
        CONFIG_MENU,
        PACK_LIST,
        PACK_EDIT,
        PACK_APPEARANCE,
        PACK_CONTENTS,
        PACK_COST_ITEMS,
        PACK_ENTRY_EDIT,
        PACK_ENTRY_LORE,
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
        REORDER,
        DELETE
    }

    public enum CostItemEditMode {
        TOGGLE_MATCH,
        AMOUNT,
        DELETE
    }

    private final PageType pageType;
    private final String targetId;
    private final String subKey;
    private final int page;
    private final ContentEditMode contentEditMode;
    private final CostItemEditMode costItemEditMode;
    private final int returnListPage;
    private final String entryId;
    private Inventory inventory;

    public AdminGuiHolder(PageType pageType, String targetId, String subKey, int page, ContentEditMode contentEditMode) {
        this(pageType, targetId, subKey, page, contentEditMode, CostItemEditMode.TOGGLE_MATCH, 0, "");
    }

    public AdminGuiHolder(PageType pageType, String targetId, String subKey, int page,
                          ContentEditMode contentEditMode, int returnListPage, String entryId) {
        this(pageType, targetId, subKey, page, contentEditMode, CostItemEditMode.TOGGLE_MATCH, returnListPage, entryId);
    }

    public AdminGuiHolder(PageType pageType, String targetId, String subKey, int page,
                          ContentEditMode contentEditMode, CostItemEditMode costItemEditMode,
                          int returnListPage, String entryId) {
        this.pageType = pageType;
        this.targetId = targetId != null ? targetId : "";
        this.subKey = subKey != null ? subKey : "";
        this.page = Math.max(0, page);
        this.contentEditMode = contentEditMode != null ? contentEditMode : ContentEditMode.WEIGHT;
        this.costItemEditMode = costItemEditMode != null ? costItemEditMode : CostItemEditMode.TOGGLE_MATCH;
        this.returnListPage = Math.max(0, returnListPage);
        this.entryId = entryId != null ? entryId : "";
    }

    public AdminGuiHolder(PageType pageType) {
        this(pageType, "", "", 0, ContentEditMode.WEIGHT, 0, "");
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

    public CostItemEditMode getCostItemEditMode() {
        return costItemEditMode;
    }

    public int getReturnListPage() {
        return returnListPage;
    }

    public String getEntryId() {
        return entryId;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
