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
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public class MessageManager {
    private static final Pattern SAFE_LANG_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]+$");
    private static final Set<String> UNTRUSTED_PLACEHOLDERS = Set.of(
            "%player%", "%admin%", "%error%", "%latest%", "%current%", "%tag%", "%pack%"
    );

    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private volatile String activeLanguage = "zh_TW";
    private FileConfiguration langConfig;
    private FileConfiguration fallbackConfig;

    public MessageManager(JavaPlugin plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        reload();
    }

    public void reload() {
        String lang = sanitizeLanguageCode(configManager.getLanguage());
        this.activeLanguage = lang;
        Path langDir = plugin.getDataFolder().toPath().resolve("lang").toAbsolutePath().normalize();
        Path langPath = langDir.resolve(lang + ".yml").normalize();
        if (!langPath.startsWith(langDir)) {
            lang = "en_US";
            this.activeLanguage = lang;
            langPath = langDir.resolve("en_US.yml").normalize();
        }

        YamlConfiguration jarEnDefaults = loadJarDefaults("lang/en_US.yml");
        File fallbackFile = langDir.resolve("en_US.yml").toFile();
        YamlConfiguration enConfig = fallbackFile.exists()
                ? YamlConfiguration.loadConfiguration(fallbackFile)
                : new YamlConfiguration();
        if (jarEnDefaults != null) {
            enConfig.setDefaults(jarEnDefaults);
        }
        this.fallbackConfig = enConfig;

        YamlConfiguration jarLangDefaults = "en_US".equals(lang)
                ? jarEnDefaults
                : loadJarDefaults("lang/" + lang + ".yml");
        File langFile = langPath.toFile();
        if (langFile.exists()) {
            YamlConfiguration loaded = YamlConfiguration.loadConfiguration(langFile);
            if (jarLangDefaults != null) {
                loaded.setDefaults(jarLangDefaults);
            }
            this.langConfig = loaded;
        } else if (jarLangDefaults != null) {
            this.langConfig = jarLangDefaults;
        } else {
            this.langConfig = fallbackConfig;
        }
    }

    private YamlConfiguration loadJarDefaults(String resourcePath) {
        try (InputStream stream = plugin.getResource(resourcePath)) {
            if (stream == null) return null;
            try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                return YamlConfiguration.loadConfiguration(reader);
            }
        } catch (IOException e) {
            plugin.getLogger().warning("讀取內建語系預設值失敗 (" + resourcePath + ")：" + e.getMessage());
            return null;
        }
    }

    public String getActiveLanguage() {
        return activeLanguage;
    }

    /**
     * 目前啟用語系是否為中文系（例如 zh_TW、zh_CN）。
     */
    public boolean isZh() {
        return activeLanguage != null && activeLanguage.toLowerCase(Locale.ROOT).startsWith("zh");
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

    public Component get(String key) {
        return get(key, Map.of());
    }

    public Component get(String key, Map<String, String> placeholders) {
        return parse(getRaw(key), placeholders);
    }

    /**
     * 取得不含前綴的訊息 Component，並替換指定的 Component 佔位符。
     */
    public Component get(String key, Map<String, String> placeholders,
                         Map<String, ? extends ComponentLike> componentPlaceholders) {
        return replaceComponentPlaceholders(get(key, placeholders), componentPlaceholders);
    }

    public Component parseComponent(String key) {
        return get(key, Map.of());
    }

    public Component parseComponent(String key, Map<String, String> placeholders) {
        return get(key, placeholders);
    }

    /**
     * 取得語系設定中的字串清單（先查目前語系，再退回預設英文）。
     */
    public List<String> getRawList(String key) {
        List<String> list = langConfig.getStringList(key);
        if (list.isEmpty() && !langConfig.isList(key)) {
            list = fallbackConfig.getStringList(key);
        }
        return list;
    }

    public List<Component> parseComponentList(String key, Map<String, String> placeholders) {
        List<String> rawList = getRawList(key);
        List<Component> result = new ArrayList<>(rawList.size());
        for (String line : rawList) {
            result.add(parse(line, placeholders));
        }
        return result;
    }

    public Component getWithPrefix(String key, Map<String, String> placeholders) {
        return parse(getRaw("prefix") + getRaw(key), placeholders);
    }

    /**
     * 取得含前綴的訊息 Component，並將指定的 Component 佔位符替換進去（保留外層樣式與翻譯鍵）。
     */
    public Component getWithPrefix(String key, Map<String, String> placeholders,
                                   Map<String, ? extends ComponentLike> componentPlaceholders) {
        return replaceComponentPlaceholders(getWithPrefix(key, placeholders), componentPlaceholders);
    }

    private Component replaceComponentPlaceholders(Component result,
                                                   Map<String, ? extends ComponentLike> componentPlaceholders) {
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
