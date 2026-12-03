package dev.avery.acheckin.gui.admin;

import dev.avery.acheckin.checkin.HolidayManager;
import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.economy.EconomyService;
import dev.avery.acheckin.gui.ChatPromptManager;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.PackManager;
import org.bukkit.entity.Player;

/**
 * 管理員箱子 UI 導航協調器，負責各子面板之間的切換。
 */
public class AdminPanelCoordinator {
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final PackManager packManager;
    private final HolidayManager holidayManager;
    private final EconomyService economyService;
    private final ChatPromptManager promptManager;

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
    public void openPackEdit(Player player, String packId) { packMenu.openEdit(player, packId); }
    public void openPackAppearance(Player player, String packId) { packEntryMenu.openAppearance(player, packId); }
    public void openPackContents(Player player, String packId, AdminGuiHolder.ContentEditMode mode) {
        packMenu.openContents(player, packId, mode);
    }
    public void openPackEntryEdit(Player player, String packId, int entryIndex) {
        packEntryMenu.openEntryEdit(player, packId, entryIndex);
    }
    public void openRewardList(Player player, int page) { rewardMenu.openList(player, page); }
    public void openRewardEdit(Player player, String sectionPath) { rewardMenu.openEdit(player, sectionPath); }
    public void openHolidayList(Player player, int page) { holidayMenu.openList(player, page); }
    public void openHolidayEdit(Player player, String holidayId) { holidayMenu.openEdit(player, holidayId); }
    public void openCommandList(Player player, String targetId) { commandMenu.open(player, targetId); }
    public void openSelector(Player player, String targetId, String subKey, int page) {
        selectorMenu.open(player, targetId, subKey, page);
    }
}
