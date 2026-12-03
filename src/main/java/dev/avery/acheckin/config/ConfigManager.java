package dev.avery.acheckin.config;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

public class ConfigManager {
    private final JavaPlugin plugin;
    private FileConfiguration rewardsConfig;
    private FileConfiguration packsConfig;

    public ConfigManager(JavaPlugin plugin) {
        this.plugin = plugin;
        reloadAll();
    }

    public void reloadAll() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        saveResourceIfAbsent("rewards.yml");
        saveResourceIfAbsent("packs.yml");
        saveResourceIfAbsent("lang/en_US.yml");
        saveResourceIfAbsent("lang/zh_TW.yml");

        rewardsConfig = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "rewards.yml"));
        packsConfig = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "packs.yml"));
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

    public String getLanguage() {
        return getConfig().getString("language", "en_US");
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
}
