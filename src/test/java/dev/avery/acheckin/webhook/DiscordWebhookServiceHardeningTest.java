package dev.avery.acheckin.webhook;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DiscordWebhookServiceHardeningTest {

    @Test
    void validatesHttpsWebhookUrl() {
        assertTrue(DiscordWebhookService.isValidHttpsUrl("https://discord.com/api/webhooks/123/abc"));
        assertFalse(DiscordWebhookService.isValidHttpsUrl("http://discord.com/api/webhooks/123/abc"));
        assertFalse(DiscordWebhookService.isValidHttpsUrl("file:///etc/passwd"));
    }

    @Test
    void gsonPayloadEscapesControlCharactersCleanly() {
        String raw = DiscordWebhookService.buildPayloadJson(
                "ACheckIn\"Bot",
                "http://insecure.example/avatar.png",
                "Title\twith\u0007control",
                "Line1\nLine2\"quoted\"\\slash",
                0x00AAFF,
                "2026-12-03T14:00:00Z"
        );
        JsonObject parsed = JsonParser.parseString(raw).getAsJsonObject();
        assertEquals("ACheckIn\"Bot", parsed.get("username").getAsString());
        assertFalse(parsed.has("avatar_url"));
        JsonObject embed = parsed.getAsJsonArray("embeds").get(0).getAsJsonObject();
        assertEquals("Title\twith\u0007control", embed.get("title").getAsString());
        assertEquals("Line1\nLine2\"quoted\"\\slash", embed.get("description").getAsString());
    }
}
