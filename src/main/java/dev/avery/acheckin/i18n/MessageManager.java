package dev.avery.acheckin.i18n;

import dev.avery.acheckin.config.ConfigManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.Map;

public class MessageManager {
    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private FileConfiguration langConfig;
    private FileConfiguration fallbackConfig;

    public MessageManager(JavaPlugin plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        reload();
    }

    public void reload() {
        String lang = configManager.getLanguage();
        File langFile = new File(plugin.getDataFolder(), "lang/" + lang + ".yml");
        File fallbackFile = new File(plugin.getDataFolder(), "lang/en_US.yml");
        fallbackConfig = YamlConfiguration.loadConfiguration(fallbackFile);
        langConfig = langFile.exists() ? YamlConfiguration.loadConfiguration(langFile) : fallbackConfig;
    }

    public String getRaw(String key) {
        String val = langConfig.getString(key);
        if (val == null) {
            val = fallbackConfig.getString(key, "<red>Missing lang key: " + key + "</red>");
        }
        return val;
    }

    public Component parse(String raw, Map<String, String> placeholders) {
        String processed = raw;
        if (placeholders != null) {
            for (Map.Entry<String, String> entry : placeholders.entrySet()) {
                processed = processed.replace(entry.getKey(), entry.getValue());
            }
        }
        return miniMessage.deserialize(processed);
    }

    public Component get(String key, Map<String, String> placeholders) {
        return parse(getRaw(key), placeholders);
    }

    public Component getWithPrefix(String key, Map<String, String> placeholders) {
        return parse(getRaw("prefix") + getRaw(key), placeholders);
    }

    public void send(CommandSender sender, String key) {
        send(sender, key, Map.of());
    }

    public void send(CommandSender sender, String key, Map<String, String> placeholders) {
        sender.sendMessage(getWithPrefix(key, placeholders));
    }

    public void sendNoPrefix(CommandSender sender, String key, Map<String, String> placeholders) {
        sender.sendMessage(get(key, placeholders));
    }
}
