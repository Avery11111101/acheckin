package dev.avery.acheckin.webhook;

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
        if (url.isEmpty()) {
            return;
        }

        String username = cfg.getString("discord-webhook.username", "ACheckIn");
        String avatarUrl = cfg.getString("discord-webhook.avatar-url", "").trim();

        StringBuilder json = new StringBuilder();
        json.append("{");
        json.append("\"username\":\"").append(escapeJson(username)).append("\",");
        if (!avatarUrl.isEmpty()) {
            json.append("\"avatar_url\":\"").append(escapeJson(avatarUrl)).append("\",");
        }
        json.append("\"embeds\":[{");
        json.append("\"title\":\"").append(escapeJson(title)).append("\",");
        json.append("\"description\":\"").append(escapeJson(description)).append("\",");
        json.append("\"color\":").append(color).append(",");
        json.append("\"timestamp\":\"").append(Instant.now().toString()).append("\"");
        json.append("}]}");

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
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

    private String escapeJson(String input) {
        if (input == null) return "";
        return input.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "");
    }
}
