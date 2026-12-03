package dev.avery.acheckin.webhook;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.i18n.MessageManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

public class DiscordWebhookService {
    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final HttpClient httpClient;

    public DiscordWebhookService(JavaPlugin plugin, ConfigManager configManager, MessageManager messageManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    /**
     * 依目前設定的語系檔發送 Discord Webhook 事件通知。
     */
    public void sendLocalizedEvent(String eventKey, String messageKeyPrefix, int color, Map<String, String> placeholders) {
        String title = messageManager.getPlain(messageKeyPrefix + ".title", placeholders);
        String description = messageManager.getPlain(messageKeyPrefix + ".description", placeholders);
        sendEvent(eventKey, title, description, color);
    }

    public void sendEvent(String eventKey, String title, String description, int color) {
        var cfg = configManager.getConfig();
        if (!cfg.getBoolean("discord-webhook.enabled", false)) {
            return;
        }
        if (!cfg.getBoolean("discord-webhook.events." + eventKey, true)) {
            return;
        }
        String url = cfg.getString("discord-webhook.url", "").trim();
        if (url.isEmpty() || !isValidHttpsUrl(url)) {
            if (!url.isEmpty()) {
                plugin.getLogger().warning("Discord webhook URL must use HTTPS and be a valid URI.");
            }
            return;
        }

        String username = cfg.getString("discord-webhook.username", "ACheckIn");
        String avatarUrl = cfg.getString("discord-webhook.avatar-url", "").trim();

        String payload = buildPayloadJson(username, avatarUrl, title, description, color, Instant.now().toString());

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();

        httpClient.sendAsync(request, HttpResponse.BodyHandlers.discarding())
                .whenComplete((resp, err) -> {
                    if (err != null) {
                        plugin.getLogger().warning("Discord webhook error: " + err.getMessage());
                    } else if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                        plugin.getLogger().warning("Discord webhook HTTP " + resp.statusCode());
                    }
                });
    }

    static boolean isValidHttpsUrl(String url) {
        if (url == null || url.isBlank()) return false;
        try {
            URI uri = URI.create(url.trim());
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && !uri.getHost().isBlank();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    static String buildPayloadJson(String username, String avatarUrl, String title, String description, int color, String timestamp) {
        JsonObject root = new JsonObject();
        root.addProperty("username", username != null ? username : "ACheckIn");
        if (avatarUrl != null && !avatarUrl.isBlank() && isValidHttpsUrl(avatarUrl)) {
            root.addProperty("avatar_url", avatarUrl);
        }

        JsonObject embed = new JsonObject();
        embed.addProperty("title", title != null ? title : "");
        embed.addProperty("description", description != null ? description : "");
        embed.addProperty("color", color);
        embed.addProperty("timestamp", timestamp);

        JsonArray embeds = new JsonArray();
        embeds.add(embed);
        root.add("embeds", embeds);
        return root.toString();
    }
}
