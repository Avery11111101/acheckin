package dev.avery.acheckin.config;

import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

public class ConfigManager {
    private final JavaPlugin plugin;
    private File rewardsFile;
    private File packsFile;
    private File holidaysFile;
    private FileConfiguration rewardsConfig;
    private FileConfiguration packsConfig;
    private FileConfiguration holidaysConfig;

    public ConfigManager(JavaPlugin plugin) {
        this.plugin = plugin;
        reloadAll();
    }

    public void reloadAll() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration cfg = plugin.getConfig();
        Configuration defaults = cfg.getDefaults();
        boolean hasMissingDefaults = false;
        if (defaults != null) {
            for (String key : defaults.getKeys(true)) {
                if (!defaults.isConfigurationSection(key) && !cfg.isSet(key)) {
                    hasMissingDefaults = true;
                    break;
                }
            }
        }
        cfg.options().copyDefaults(true);
        if (hasMissingDefaults) {
            plugin.saveConfig();
        }

        saveResourceIfAbsent("rewards.yml");
        saveResourceIfAbsent("packs.yml");
        saveResourceIfAbsent("holidays.yml");
        saveResourceIfAbsent("lang/en_US.yml");
        saveResourceIfAbsent("lang/zh_TW.yml");

        rewardsFile = new File(plugin.getDataFolder(), "rewards.yml");
        packsFile = new File(plugin.getDataFolder(), "packs.yml");
        holidaysFile = new File(plugin.getDataFolder(), "holidays.yml");

        rewardsConfig = YamlConfiguration.loadConfiguration(rewardsFile);
        packsConfig = YamlConfiguration.loadConfiguration(packsFile);
        holidaysConfig = YamlConfiguration.loadConfiguration(holidaysFile);
    }

    public void saveMainConfig() {
        plugin.saveConfig();
    }

    public void saveRewardsConfig() {
        saveYaml(rewardsConfig, rewardsFile, "rewards.yml");
    }

    public void savePacksConfig() {
        saveYaml(packsConfig, packsFile, "packs.yml");
    }

    public void saveHolidaysConfig() {
        saveYaml(holidaysConfig, holidaysFile, "holidays.yml");
    }

    private void saveYaml(FileConfiguration config, File file, String name) {
        if (config == null || file == null) return;
        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("儲存 " + name + " 失敗：" + e.getMessage());
        }
    }

    private void saveResourceIfAbsent(String path) {
        File file = new File(plugin.getDataFolder(), path);
        if (!file.exists()) {
            plugin.saveResource(path, false);
        }
    }

    public FileConfiguration getConfig() {
        return plugin.getConfig();
    }

    public FileConfiguration getRewardsConfig() {
        return rewardsConfig;
    }

    public FileConfiguration getPacksConfig() {
        return packsConfig;
    }

    public FileConfiguration getHolidaysConfig() {
        return holidaysConfig;
    }

    public String getLanguage() {
        return getConfig().getString("language", "zh_TW");
    }

    public boolean isCheckInEnabled() {
        return getConfig().getBoolean("check-in.enabled", true);
    }

    public String getCheckInMode() {
        return getConfig().getString("check-in.mode", "UTC_DAILY").toUpperCase();
    }

    public LocalTime getUtcResetTime() {
        String raw = getConfig().getString("check-in.utc-reset-time", "00:00");
        try {
            return LocalTime.parse(raw, DateTimeFormatter.ofPattern("HH:mm"));
        } catch (Exception e) {
            return LocalTime.MIDNIGHT;
        }
    }

    public long getCooldownHours() {
        return Math.max(1L, getConfig().getLong("check-in.cooldown-hours", 24L));
    }

    public long getGraceHours() {
        return Math.max(0L, getConfig().getLong("check-in.grace-hours", 24L));
    }

    public boolean isStreakMilestoneCycleEnabled() {
        return getConfig().getBoolean("check-in.milestone-cycle.streak", false);
    }

    public boolean isCumulativeMilestoneCycleEnabled() {
        return getConfig().getBoolean("check-in.milestone-cycle.cumulative", false);
    }

    public boolean isJoinNotifyEnabled() {
        return getConfig().getBoolean("check-in.join-notify.enabled", true);
    }

    public long getJoinNotifyDelayTicks() {
        return Math.max(1L, getConfig().getLong("check-in.join-notify.delay-ticks", 20L));
    }

    public boolean isGiftBoxEnabled() {
        return getConfig().getBoolean("gift-box.enabled", true);
    }

    public long getDefaultGiftBoxExpireHours() {
        return getConfig().getLong("gift-box.default-expire-hours", 24L);
    }

    public boolean isGiftBoxPreventDespawn() {
        return getConfig().getBoolean("gift-box.prevent-despawn", false);
    }

    public boolean isAshopMissingNotifyEnabled() {
        return getConfig().getBoolean("integration.ashop.notify-missing", true);
    }

    public boolean isMakeupEnabled() {
        return getConfig().getBoolean("makeup.enabled", true);
    }

    public String getMakeupStorageMode() {
        String raw = getConfig().getString("makeup.storage-mode", "BOTH");
        if (raw == null) return "BOTH";
        String upper = raw.trim().toUpperCase();
        return switch (upper) {
            case "SYSTEM", "ITEM", "BOTH" -> upper;
            default -> "BOTH";
        };
    }

    public boolean isMakeupGrantRewards() {
        return getConfig().getBoolean("makeup.grant-rewards", true);
    }

    public int getMaxMakeupDays() {
        return Math.max(0, getConfig().getInt("makeup.max-makeup-days", 0));
    }

    public String getMakeupCostFormula() {
        String formula = getConfig().getString("makeup.cost-formula", "1 + {consecutive_makeup}");
        return (formula == null || formula.isBlank()) ? "1 + {consecutive_makeup}" : formula.trim();
    }
}
