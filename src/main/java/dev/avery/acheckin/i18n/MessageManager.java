package dev.avery.acheckin.i18n;

import dev.avery.acheckin.config.ConfigManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public class MessageManager {
    private static final Pattern SAFE_LANG_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]+$");
    private static final Set<String> UNTRUSTED_PLACEHOLDERS = Set.of(
            "%player%", "%admin%", "%error%", "%latest%", "%current%", "%tag%"
    );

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
        String lang = sanitizeLanguageCode(configManager.getLanguage());
        Path langDir = plugin.getDataFolder().toPath().resolve("lang").toAbsolutePath().normalize();
        Path langPath = langDir.resolve(lang + ".yml").normalize();
        if (!langPath.startsWith(langDir)) {
            langPath = langDir.resolve("en_US.yml").normalize();
        }
        File langFile = langPath.toFile();
        File fallbackFile = langDir.resolve("en_US.yml").toFile();
        fallbackConfig = YamlConfiguration.loadConfiguration(fallbackFile);
        langConfig = langFile.exists() ? YamlConfiguration.loadConfiguration(langFile) : fallbackConfig;
    }

    static String sanitizeLanguageCode(String lang) {
        if (lang == null || !SAFE_LANG_PATTERN.matcher(lang).matches()) {
            return "en_US";
        }
        return lang;
    }

    public String getRaw(String key) {
        String val = langConfig.getString(key);
        if (val == null) {
            val = fallbackConfig.getString(key, "<red>Missing lang key: " + key + "</red>");
        }
        return val;
    }

    public Component parse(String raw, Map<String, String> placeholders) {
        return miniMessage.deserialize(applyPlaceholders(raw, placeholders, true));
    }

    /**
     * 取得套用佔位符後的純文字訊息（保留原始字串中的 Markdown，不經 MiniMessage 解析）。
     */
    public String getPlain(String key, Map<String, String> placeholders) {
        return applyPlaceholders(getRaw(key), placeholders, false);
    }

    /**
     * 移除字串中的 MiniMessage 標籤，供外部純文字或 Discord Webhook 使用。
     */
    public String stripMiniMessageTags(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return miniMessage.stripTags(text);
    }

    private String applyPlaceholders(String raw, Map<String, String> placeholders, boolean escapeUntrusted) {
        String processed = raw;
        if (placeholders != null) {
            for (Map.Entry<String, String> entry : placeholders.entrySet()) {
                String value = entry.getValue() != null ? entry.getValue() : "";
                if (escapeUntrusted && UNTRUSTED_PLACEHOLDERS.contains(entry.getKey())) {
                    value = miniMessage.escapeTags(value);
                }
                processed = processed.replace(entry.getKey(), value);
            }
        }
        return processed;
    }

    public Component get(String key, Map<String, String> placeholders) {
        return parse(getRaw(key), placeholders);
    }

    public Component getWithPrefix(String key, Map<String, String> placeholders) {
        return parse(getRaw("prefix") + getRaw(key), placeholders);
    }

    /**
     * 取得含前綴的訊息 Component，並將指定的 Component 佔位符替換進去（保留外層樣式與翻譯鍵）。
     */
    public Component getWithPrefix(String key, Map<String, String> placeholders,
                                   Map<String, ? extends ComponentLike> componentPlaceholders) {
        Component result = getWithPrefix(key, placeholders);
        if (componentPlaceholders != null) {
            for (Map.Entry<String, ? extends ComponentLike> entry : componentPlaceholders.entrySet()) {
                ComponentLike replacement = entry.getValue() != null ? entry.getValue() : Component.empty();
                result = result.replaceText(builder -> builder.matchLiteral(entry.getKey()).replacement(replacement));
            }
        }
        return result;
    }

    public void send(CommandSender sender, String key) {
        send(sender, key, Map.of());
    }

    public void send(CommandSender sender, String key, Map<String, String> placeholders) {
        sender.sendMessage(getWithPrefix(key, placeholders));
    }

    public void send(CommandSender sender, String key, Map<String, String> placeholders,
                     Map<String, ? extends ComponentLike> componentPlaceholders) {
        sender.sendMessage(getWithPrefix(key, placeholders, componentPlaceholders));
    }

    public void sendNoPrefix(CommandSender sender, String key, Map<String, String> placeholders) {
        sender.sendMessage(get(key, placeholders));
    }
}
