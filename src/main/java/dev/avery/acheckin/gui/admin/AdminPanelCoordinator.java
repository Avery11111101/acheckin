package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.checkin.CheckInManager;
import dev.avery.acheckin.checkin.HolidayEvent;
import dev.avery.acheckin.checkin.HolidayManager;
import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.economy.EconomyService;
import dev.avery.acheckin.gui.ChatPromptManager;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.PackManager;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * 管理員箱子 UI 導航協調器，負責各子面板之間的切換與共用服務存取。
 */
public class AdminPanelCoordinator {
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final PackManager packManager;
    private final HolidayManager holidayManager;
    private final EconomyService economyService;
    private final ChatPromptManager promptManager;
    private volatile CheckInManager checkInManager;

    private final AdminMainMenu mainMenu;
    private final AdminConfigMenu configMenu;
    private final AdminPackMenu packMenu;
    private final AdminPackEntryMenu packEntryMenu;
    private final AdminRewardMenu rewardMenu;
    private final AdminHolidayMenu holidayMenu;
    private final AdminCommandMenu commandMenu;
    private final AdminSelectorMenu selectorMenu;

    public AdminPanelCoordinator(ConfigManager configManager, MessageManager messageManager,
                                 PackManager packManager, HolidayManager holidayManager,
                                 EconomyService economyService, ChatPromptManager promptManager) {
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.packManager = packManager;
        this.holidayManager = holidayManager;
        this.economyService = economyService;
        this.promptManager = promptManager;

        this.mainMenu = new AdminMainMenu(this);
        this.configMenu = new AdminConfigMenu(this);
        this.packMenu = new AdminPackMenu(this);
        this.packEntryMenu = new AdminPackEntryMenu(this);
        this.rewardMenu = new AdminRewardMenu(this);
        this.holidayMenu = new AdminHolidayMenu(this);
        this.commandMenu = new AdminCommandMenu(this);
        this.selectorMenu = new AdminSelectorMenu(this);
    }

    public void setCheckInManager(CheckInManager checkInManager) {
        this.checkInManager = checkInManager;
    }

    public CheckInManager getCheckInManager() {
        return checkInManager;
    }

    /**
     * 若該節日目前為啟用狀態且今天（UTC）落於活動期間內，向今日尚未簽到的線上玩家推播全幅 Title 提示。
     */
    public void notifyHolidayIfActiveToday(HolidayEvent holiday) {
        if (holiday == null || !holiday.enabled()) return;
        if (!holiday.isActiveOn(LocalDate.now(ZoneOffset.UTC))) return;
        CheckInManager manager = this.checkInManager;
        if (manager != null) {
            String titleName = (holiday.displayName() != null && !holiday.displayName().isBlank())
                    ? holiday.displayName()
                    : holiday.id();
            manager.broadcastTodayCheckInTitle(titleName);
        }
    }

    public ConfigManager getConfigManager() { return configManager; }
    public MessageManager getMessageManager() { return messageManager; }
    public PackManager getPackManager() { return packManager; }
    public HolidayManager getHolidayManager() { return holidayManager; }
    public EconomyService getEconomyService() { return economyService; }
    public ChatPromptManager getPromptManager() { return promptManager; }

    public AdminMainMenu mainMenu() { return mainMenu; }
    public AdminConfigMenu configMenu() { return configMenu; }
    public AdminPackMenu packMenu() { return packMenu; }
    public AdminPackEntryMenu packEntryMenu() { return packEntryMenu; }
    public AdminRewardMenu rewardMenu() { return rewardMenu; }
    public AdminHolidayMenu holidayMenu() { return holidayMenu; }
    public AdminCommandMenu commandMenu() { return commandMenu; }
    public AdminSelectorMenu selectorMenu() { return selectorMenu; }

    public void openMain(Player player) { mainMenu.open(player); }
    public void openConfig(Player player) { configMenu.open(player); }
    public void openPackList(Player player, int page) { packMenu.openList(player, page); }
    public void openPackEdit(Player player, String packId) { packMenu.openEdit(player, packId, 0); }
    public void openPackEdit(Player player, String packId, int returnListPage) {
        packMenu.openEdit(player, packId, returnListPage);
    }
    public void openPackAppearance(Player player, String packId) { packEntryMenu.openAppearance(player, packId, 0); }
    public void openPackAppearance(Player player, String packId, int returnListPage) {
        packEntryMenu.openAppearance(player, packId, returnListPage);
    }
    public void openPackContents(Player player, String packId, AdminGuiHolder.ContentEditMode mode) {
        packMenu.openContents(player, packId, mode, 0);
    }
    public void openPackContents(Player player, String packId, AdminGuiHolder.ContentEditMode mode, int returnListPage) {
        packMenu.openContents(player, packId, mode, returnListPage);
    }
    public void openPackEntryEdit(Player player, String packId, int entryIndex) {
        packEntryMenu.openEntryEdit(player, packId, entryIndex, AdminGuiHolder.ContentEditMode.WEIGHT, 0);
    }
    public void openPackEntryEdit(Player player, String packId, int entryIndex,
                                  AdminGuiHolder.ContentEditMode returnMode, int returnListPage) {
        packEntryMenu.openEntryEdit(player, packId, entryIndex, returnMode, returnListPage);
    }
    public void openPackEntryEditById(Player player, String packId, String entryId,
                                      AdminGuiHolder.ContentEditMode returnMode, int returnListPage) {
        packEntryMenu.openEntryEditById(player, packId, entryId, returnMode, returnListPage);
    }
    public void openPackEntryLore(Player player, String packId, String entryId, int page,
                                  AdminGuiHolder.ContentEditMode returnMode, int returnListPage) {
        packEntryMenu.openLoreList(player, packId, entryId, page, returnMode, returnListPage);
    }
    public void openRewardList(Player player, int page) { rewardMenu.openList(player, page); }
    public void openRewardEdit(Player player, String sectionPath) { rewardMenu.openEdit(player, sectionPath, 0); }
    public void openRewardEdit(Player player, String sectionPath, int returnListPage) {
        rewardMenu.openEdit(player, sectionPath, returnListPage);
    }
    public void openHolidayList(Player player, int page) { holidayMenu.openList(player, page); }
    public void openHolidayEdit(Player player, String holidayId) { holidayMenu.openEdit(player, holidayId, 0); }
    public void openHolidayEdit(Player player, String holidayId, int returnListPage) {
        holidayMenu.openEdit(player, holidayId, returnListPage);
    }
    public void openCommandList(Player player, String targetId) { commandMenu.open(player, targetId, 0, 0); }
    public void openCommandList(Player player, String targetId, int page, int returnListPage) {
        commandMenu.open(player, targetId, page, returnListPage);
    }
    public void openSelector(Player player, String targetId, String subKey, int page) {
        selectorMenu.open(player, targetId, subKey, page, 0);
    }
    public void openSelector(Player player, String targetId, String subKey, int page, int returnListPage) {
        selectorMenu.open(player, targetId, subKey, page, returnListPage);
    }
}
