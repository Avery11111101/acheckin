package dev.avery.acheckin;

import dev.avery.acheckin.checkin.CheckInManager;
import dev.avery.acheckin.checkin.HolidayManager;
import dev.avery.acheckin.checkin.MakeupCardService;
import dev.avery.acheckin.checkin.RewardManager;
import dev.avery.acheckin.command.ACheckInCommand;
import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.economy.EconomyService;
import dev.avery.acheckin.gui.ChatPromptManager;
import dev.avery.acheckin.gui.admin.AdminGuiListener;
import dev.avery.acheckin.gui.admin.AdminPanelCoordinator;
import dev.avery.acheckin.gui.calendar.CheckInCalendarMenu;
import dev.avery.acheckin.gui.shop.PackShopMenu;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.listener.PlayerListener;
import dev.avery.acheckin.pack.DrawSeedGenerator;
import dev.avery.acheckin.pack.PackDrawAnimationMenu;
import dev.avery.acheckin.pack.PackManager;
import dev.avery.acheckin.placeholder.ACheckInPlaceholderExpansion;
import dev.avery.acheckin.storage.DatabaseManager;
import dev.avery.acheckin.updater.GitHubUpdater;
import dev.avery.acheckin.webhook.DiscordWebhookService;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

public class ACheckInPlugin extends JavaPlugin {
    private DatabaseManager databaseManager;
    private DiscordWebhookService webhookService;
    private GitHubUpdater updater;
    private DrawSeedGenerator drawSeedGenerator;
    private PackDrawAnimationMenu drawAnimationMenu;
    private PackShopMenu packShopMenu;

    @Override
    public void onEnable() {
        ConfigManager configManager = new ConfigManager(this);
        MessageManager messageManager = new MessageManager(this, configManager);

        databaseManager = new DatabaseManager(this);
        try {
            databaseManager.init();
        } catch (SQLException e) {
            getLogger().severe("Failed to initialize SQLite database: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        webhookService = new DiscordWebhookService(this, configManager, messageManager);
        EconomyService economyService = new EconomyService(this);
        PackManager packManager = new PackManager(this, configManager, messageManager, webhookService);
        drawSeedGenerator = new DrawSeedGenerator(getLogger());
        drawAnimationMenu = new PackDrawAnimationMenu(
                this, configManager, messageManager, packManager, drawSeedGenerator, databaseManager
        );
        packManager.setDrawAnimationMenu(drawAnimationMenu);
        HolidayManager holidayManager = new HolidayManager(this, configManager);
        MakeupCardService makeupCardService = new MakeupCardService(this, configManager, databaseManager);
        packManager.setMakeupCardService(makeupCardService);
        RewardManager rewardManager = new RewardManager(this, configManager, messageManager, packManager, databaseManager, holidayManager);
        rewardManager.setMakeupCardService(makeupCardService);
        CheckInManager checkInManager = new CheckInManager(this, configManager, messageManager, databaseManager, rewardManager, webhookService);
        checkInManager.setMakeupCardService(makeupCardService);
        makeupCardService.setCacheUpdater(checkInManager::updateCache);
        updater = new GitHubUpdater(this, configManager);

        ChatPromptManager promptManager = new ChatPromptManager(this, messageManager);
        AdminPanelCoordinator adminPanel = new AdminPanelCoordinator(
                configManager, messageManager, packManager, holidayManager, economyService, promptManager
        );
        adminPanel.setCheckInManager(checkInManager);
        packShopMenu = new PackShopMenu(
                this, configManager, messageManager, packManager, economyService, databaseManager
        );
        CheckInCalendarMenu calendarMenu = new CheckInCalendarMenu(
                this, configManager, messageManager, databaseManager, checkInManager, holidayManager, packManager, packShopMenu
        );
        calendarMenu.setMakeupCardService(makeupCardService);

        PlayerListener playerListener = new PlayerListener(
                this, configManager, messageManager, databaseManager, checkInManager, packManager, holidayManager, updater
        );
        playerListener.setMakeupCardService(makeupCardService);
        playerListener.setCalendarOpener(calendarMenu::open);

        var pm = getServer().getPluginManager();
        pm.registerEvents(playerListener, this);
        pm.registerEvents(promptManager, this);
        pm.registerEvents(new AdminGuiListener(adminPanel), this);
        pm.registerEvents(packShopMenu, this);
        pm.registerEvents(calendarMenu, this);
        pm.registerEvents(drawAnimationMenu, this);

        ACheckInCommand command = new ACheckInCommand(
                this, configManager, messageManager, databaseManager, checkInManager,
                packManager, updater, holidayManager, economyService, adminPanel, packShopMenu, drawAnimationMenu
        );
        command.setMakeupCardService(makeupCardService);
        command.setCalendarOpener(calendarMenu::open);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, commands ->
                commands.registrar().register(command.build().build(), "Daily check-in main command", List.of("checkin"))
        );

        if (pm.isPluginEnabled("PlaceholderAPI")) {
            registerPlaceholderExpansion(checkInManager, packManager, makeupCardService);
        }

        if (pm.getPlugin("ashop") == null && configManager.isAshopMissingNotifyEnabled()) {
            getLogger().info(messageManager.getPlain("integration.ashop-missing-console", Map.of()));
        }

        getLogger().info("ACheckIn enabled (Paper 26.3 - 26.4 / Java 25).");
    }

    /**
     * 供外部插件（如 ashop）開啟禮包商店並帶入返回回呼。
     */
    public void openPackShop(Player player, Runnable onReturn) {
        if (player == null || packShopMenu == null) {
            return;
        }
        packShopMenu.open(player, 0, onReturn);
    }

    private void registerPlaceholderExpansion(CheckInManager checkInManager, PackManager packManager,
                                              MakeupCardService makeupCardService) {
        new ACheckInPlaceholderExpansion(this, checkInManager, packManager, makeupCardService).register();
        getLogger().info("PlaceholderAPI detected; registered %acheckin_*% placeholders.");
    }

    @Override
    public void onDisable() {
        if (drawAnimationMenu != null) {
            try {
                drawAnimationMenu.shutdown();
            } catch (Exception e) {
                getLogger().warning("Failed to shutdown PackDrawAnimationMenu: " + e.getMessage());
            }
        }
        if (drawSeedGenerator != null) {
            try {
                drawSeedGenerator.close();
            } catch (Exception e) {
                getLogger().warning("Failed to close DrawSeedGenerator: " + e.getMessage());
            }
        }
        if (updater != null) {
            try {
                updater.close();
            } catch (Exception e) {
                getLogger().warning("Failed to close GitHubUpdater: " + e.getMessage());
            }
        }
        if (webhookService != null) {
            try {
                webhookService.close();
            } catch (Exception e) {
                getLogger().warning("Failed to close DiscordWebhookService: " + e.getMessage());
            }
        }
        if (databaseManager != null) {
            try {
                databaseManager.close();
            } catch (Exception e) {
                getLogger().warning("Failed to close DatabaseManager: " + e.getMessage());
            }
        }
    }
}
