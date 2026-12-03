package dev.avery.acheckin.updater;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.avery.acheckin.ACheckInPlugin;
import dev.avery.acheckin.config.ConfigManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

public class GitHubUpdater {
    private static final String GITHUB_REPO = "Avery11111101/acheckin";

    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final HttpClient httpClient;
    private volatile String latestCachedTag;
    private volatile String latestPrereleaseCachedTag;

    public GitHubUpdater(JavaPlugin plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.ALWAYS)
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    public record ReleaseInfo(String tag, String jarDownloadUrl) {}

    public record UpdateResult(boolean success, boolean directReplaced, String tag, String error) {}

    public String getCurrentVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    public String getLatestCachedTag() {
        return latestCachedTag;
    }

    public String getLatestPrereleaseCachedTag() {
        return latestPrereleaseCachedTag;
    }

    public CompletableFuture<ReleaseInfo> fetchRelease(String tagOrNull) {
        String normalized = tagOrNull == null ? "" : tagOrNull.trim();
        String lower = normalized.toLowerCase(Locale.ROOT);
        boolean isLatestStable = normalized.isEmpty() || lower.equals("latest") || lower.equals("stable");
        boolean isLatestPrerelease = lower.equals("prerelease") || lower.equals("beta") || lower.equals("dev");

        String endpoint;
        if (isLatestStable) {
            endpoint = "https://api.github.com/repos/" + GITHUB_REPO + "/releases/latest";
        } else if (isLatestPrerelease) {
            endpoint = "https://api.github.com/repos/" + GITHUB_REPO + "/releases?per_page=20";
        } else {
            endpoint = "https://api.github.com/repos/" + GITHUB_REPO + "/releases/tags/" + normalized;
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "ACheckIn-Updater")
                .GET()
                .build();

        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(resp -> {
                    if (resp.statusCode() != 200) {
                        throw new RuntimeException("GitHub API returned HTTP " + resp.statusCode());
                    }
                    if (isLatestPrerelease) {
                        ReleaseInfo info = findLatestPrerelease(resp.body());
                        latestPrereleaseCachedTag = info.tag();
                        return info;
                    }
                    JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
                    ReleaseInfo info = parseReleaseObject(obj);
                    if (isLatestStable) {
                        latestCachedTag = info.tag();
                    }
                    return info;
                });
    }

    private ReleaseInfo findLatestPrerelease(String jsonArrayBody) {
        JsonArray releases = JsonParser.parseString(jsonArrayBody).getAsJsonArray();
        for (JsonElement element : releases) {
            if (!element.isJsonObject()) continue;
            JsonObject obj = element.getAsJsonObject();
            boolean draft = obj.has("draft") && obj.get("draft").getAsBoolean();
            boolean prerelease = obj.has("prerelease") && obj.get("prerelease").getAsBoolean();
            if (!draft && prerelease) {
                return parseReleaseObject(obj);
            }
        }
        throw new RuntimeException("No pre-release found on GitHub.");
    }

    private ReleaseInfo parseReleaseObject(JsonObject obj) {
        if (!obj.has("tag_name") || obj.get("tag_name").isJsonNull()) {
            throw new RuntimeException("No tag_name found in GitHub release response.");
        }
        String tag = obj.get("tag_name").getAsString();
        if (obj.has("assets") && obj.get("assets").isJsonArray()) {
            for (JsonElement assetEl : obj.getAsJsonArray("assets")) {
                if (!assetEl.isJsonObject()) continue;
                JsonObject asset = assetEl.getAsJsonObject();
                if (!asset.has("browser_download_url")) continue;
                String url = asset.get("browser_download_url").getAsString();
                if (url.endsWith(".jar")) {
                    return new ReleaseInfo(tag, url);
                }
            }
        }
        throw new RuntimeException("No .jar asset found in release " + tag);
    }

    public boolean isNewer(String remoteTag) {
        if (remoteTag == null || remoteTag.isBlank()) return false;
        String cleanRemote = remoteTag.startsWith("v") || remoteTag.startsWith("V") ? remoteTag.substring(1) : remoteTag;
        String current = getCurrentVersion();
        String cleanCurrent = current.startsWith("v") || current.startsWith("V") ? current.substring(1) : current;
        return !cleanRemote.equalsIgnoreCase(cleanCurrent);
    }

    public CompletableFuture<UpdateResult> downloadAndInstall(String tagOrNull) {
        return fetchRelease(tagOrNull).thenCompose(info -> {
            try {
                Path tempFile = Files.createTempFile("acheckin-update-", ".jar");
                HttpRequest downloadReq = HttpRequest.newBuilder()
                        .uri(URI.create(info.jarDownloadUrl()))
                        .timeout(Duration.ofSeconds(60))
                        .header("User-Agent", "ACheckIn-Updater")
                        .GET()
                        .build();

                return httpClient.sendAsync(downloadReq, HttpResponse.BodyHandlers.ofFile(tempFile))
                        .thenApply(resp -> {
                            if (resp.statusCode() != 200) {
                                try { Files.deleteIfExists(tempFile); } catch (IOException ignored) {}
                                return new UpdateResult(false, false, info.tag(), "Download HTTP " + resp.statusCode());
                            }
                            return installJar(tempFile, info.tag());
                        });
            } catch (IOException e) {
                return CompletableFuture.completedFuture(new UpdateResult(false, false, info.tag(), e.getMessage()));
            }
        }).exceptionally(ex -> new UpdateResult(false, false, tagOrNull == null ? "latest" : tagOrNull, ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage()));
    }

    private UpdateResult installJar(Path tempFile, String tag) {
        String replaceMode = configManager.getConfig().getString("updater.replace-mode", "DIRECT").toUpperCase();
        File currentJar;
        try {
            currentJar = new File(ACheckInPlugin.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (Exception e) {
            currentJar = new File(plugin.getDataFolder().getParentFile(), "acheckin.jar");
        }

        if ("DIRECT".equals(replaceMode)) {
            try {
                Files.deleteIfExists(currentJar.toPath());
                Files.move(tempFile, currentJar.toPath(), StandardCopyOption.REPLACE_EXISTING);
                return new UpdateResult(true, true, tag, null);
            } catch (IOException lockError) {
                // Fallback to plugins/update/ if the running JVM holds an OS file lock
                plugin.getLogger().warning("Direct JAR replace failed (" + lockError.getMessage() + "), falling back to plugins/update/.");
            }
        }

        try {
            File updateFolder = plugin.getServer().getUpdateFolderFile();
            if (!updateFolder.exists()) {
                updateFolder.mkdirs();
            }
            Path target = new File(updateFolder, currentJar.getName()).toPath();
            Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING);
            return new UpdateResult(true, false, tag, null);
        } catch (IOException e) {
            try { Files.deleteIfExists(tempFile); } catch (IOException ignored) {}
            return new UpdateResult(false, false, tag, e.getMessage());
        }
    }
}
