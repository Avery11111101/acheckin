package dev.avery.acheckin;

import dev.avery.acheckin.checkin.CheckInManager;
import dev.avery.acheckin.checkin.RewardManager;
import dev.avery.acheckin.command.ACheckInCommand;
import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.listener.PlayerListener;
import dev.avery.acheckin.pack.PackManager;
import dev.avery.acheckin.storage.DatabaseManager;
import dev.avery.acheckin.updater.GitHubUpdater;
import dev.avery.acheckin.webhook.DiscordWebhookService;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.util.List;

public class ACheckInPlugin extends JavaPlugin {
    private DatabaseManager databaseManager;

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

        DiscordWebhookService webhookService = new DiscordWebhookService(this, configManager);
        PackManager packManager = new PackManager(this, configManager, messageManager, webhookService);
        RewardManager rewardManager = new RewardManager(configManager, messageManager, packManager);
        CheckInManager checkInManager = new CheckInManager(this, configManager, messageManager, databaseManager, rewardManager, webhookService);
        GitHubUpdater updater = new GitHubUpdater(this, configManager);

        getServer().getPluginManager().registerEvents(
                new PlayerListener(this, configManager, messageManager, databaseManager, checkInManager, packManager, updater),
                this
        );

        ACheckInCommand command = new ACheckInCommand(this, configManager, messageManager, databaseManager, checkInManager, packManager, updater);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, commands ->
                commands.registrar().register(command.build().build(), "Daily check-in main command", List.of("checkin"))
        );

        getLogger().info("ACheckIn enabled (Paper 26.3 / Java 25).");
    }

    @Override
    public void onDisable() {
        if (databaseManager != null) {
            databaseManager.close();
        }
    }
}
