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
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GitHubUpdater {
    private static final String GITHUB_REPO = "Avery11111101/acheckin";
    private static final Pattern SHA256_PATTERN = Pattern.compile("\\b([a-fA-F0-9]{64})\\b");
    private static final long CACHE_TTL_MILLIS = Duration.ofMinutes(10).toMillis();

    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final HttpClient httpClient;
    private volatile String latestCachedTag;
    private volatile String latestPrereleaseCachedTag;
    private volatile ReleaseInfo latestCachedRelease;
    private volatile long latestCachedAt;
    private volatile ReleaseInfo latestPrereleaseCachedRelease;
    private volatile long latestPrereleaseCachedAt;

    public GitHubUpdater(JavaPlugin plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.httpClient = HttpClient.newBuilder()
                // NORMAL 預設禁止 HTTPS -> HTTP 降級重新導向
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    public record ReleaseInfo(String tag, String jarDownloadUrl, String sha256DownloadUrl) {}

    public record UpdateResult(boolean success, boolean directReplaced, String tag, String error,
                               String errorKey, Map<String, String> errorPlaceholders) {
        public UpdateResult(boolean success, boolean directReplaced, String tag, String error) {
            this(success, directReplaced, tag, error, null, Map.of());
        }
    }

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
        return fetchRelease(tagOrNull, false);
    }

    public CompletableFuture<ReleaseInfo> fetchRelease(String tagOrNull, boolean forceRefresh) {
        String normalized = tagOrNull == null ? "" : tagOrNull.trim();
        String lower = normalized.toLowerCase(Locale.ROOT);
        boolean isLatestStable = normalized.isEmpty() || lower.equals("latest") || lower.equals("stable");
        boolean isLatestPrerelease = lower.equals("prerelease") || lower.equals("beta") || lower.equals("dev");

        long now = System.currentTimeMillis();
        if (!forceRefresh) {
            if (isLatestStable && latestCachedRelease != null && (now - latestCachedAt) < CACHE_TTL_MILLIS) {
                return CompletableFuture.completedFuture(latestCachedRelease);
            }
            if (isLatestPrerelease && latestPrereleaseCachedRelease != null && (now - latestPrereleaseCachedAt) < CACHE_TTL_MILLIS) {
                return CompletableFuture.completedFuture(latestPrereleaseCachedRelease);
            }
        }

        String endpoint;
        if (isLatestStable) {
            endpoint = "https://api.github.com/repos/" + GITHUB_REPO + "/releases/latest";
        } else if (isLatestPrerelease) {
            endpoint = "https://api.github.com/repos/" + GITHUB_REPO + "/releases?per_page=20";
        } else {
            String encodedTag = URLEncoder.encode(normalized, StandardCharsets.UTF_8).replace("+", "%20");
            endpoint = "https://api.github.com/repos/" + GITHUB_REPO + "/releases/tags/" + encodedTag;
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
                    int status = resp.statusCode();
                    if (status == 403 || status == 429) {
                        String retryAfter = resp.headers().firstValue("Retry-After").orElse(null);
                        String reset = resp.headers().firstValue("X-RateLimit-Reset").orElse(null);
                        String extra = retryAfter != null
                                ? " (retry after " + retryAfter + "s)"
                                : (reset != null ? " (rate limit reset epoch: " + reset + ")" : "");
                        throw new RuntimeException("GitHub API rate limit exceeded: HTTP " + status + extra);
                    }
                    if (status == 404) {
                        throw new RuntimeException("GitHub release not found (HTTP 404)");
                    }
                    if (status != 200) {
                        throw new RuntimeException("GitHub API returned HTTP " + status);
                    }
                    long fetchedAt = System.currentTimeMillis();
                    if (isLatestPrerelease) {
                        ReleaseInfo info = findLatestPrerelease(resp.body());
                        latestPrereleaseCachedRelease = info;
                        latestPrereleaseCachedTag = info.tag();
                        latestPrereleaseCachedAt = fetchedAt;
                        return info;
                    }
                    JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
                    ReleaseInfo info = parseReleaseObject(obj);
                    if (isLatestStable) {
                        latestCachedRelease = info;
                        latestCachedTag = info.tag();
                        latestCachedAt = fetchedAt;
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

    static ReleaseInfo parseReleaseObject(JsonObject obj) {
        if (!obj.has("tag_name") || obj.get("tag_name").isJsonNull()) {
            throw new RuntimeException("No tag_name found in GitHub release response.");
        }
        String tag = obj.get("tag_name").getAsString();
        String jarUrl = null;
        String jarName = null;
        String exactSha256Url = null;
        String fallbackSha256Url = null;

        if (obj.has("assets") && obj.get("assets").isJsonArray()) {
            for (JsonElement assetEl : obj.getAsJsonArray("assets")) {
                if (!assetEl.isJsonObject()) continue;
                JsonObject asset = assetEl.getAsJsonObject();
                if (!asset.has("browser_download_url")) continue;
                String url = asset.get("browser_download_url").getAsString();
                if (!isTrustedHttpsUrl(url)) continue;

                String name = asset.has("name") ? asset.get("name").getAsString() : "";
                String lowerName = name.toLowerCase(Locale.ROOT);
                String lowerUrl = url.toLowerCase(Locale.ROOT);

                if (jarUrl == null && lowerUrl.endsWith(".jar")
                        && !lowerName.endsWith("-sources.jar")
                        && !lowerName.endsWith("-javadoc.jar")
                        && !lowerName.startsWith("original-")) {
                    jarUrl = url;
                    jarName = name;
                } else if (lowerUrl.endsWith(".sha256") || lowerName.equals("checksums.txt") || lowerName.equals("sha256sums.txt")) {
                    if (fallbackSha256Url == null) {
                        fallbackSha256Url = url;
                    }
                    if (jarName != null && lowerName.equals((jarName + ".sha256").toLowerCase(Locale.ROOT))) {
                        exactSha256Url = url;
                    }
                }
            }
            if (jarName != null && exactSha256Url == null) {
                for (JsonElement assetEl : obj.getAsJsonArray("assets")) {
                    if (!assetEl.isJsonObject()) continue;
                    JsonObject asset = assetEl.getAsJsonObject();
                    if (!asset.has("browser_download_url") || !asset.has("name")) continue;
                    String url = asset.get("browser_download_url").getAsString();
                    String name = asset.get("name").getAsString();
                    if (isTrustedHttpsUrl(url) && name.equalsIgnoreCase(jarName + ".sha256")) {
                        exactSha256Url = url;
                        break;
                    }
                }
            }
        }

        if (jarUrl == null) {
            throw new RuntimeException("No trusted HTTPS .jar asset found in release " + tag);
        }
        return new ReleaseInfo(tag, jarUrl, exactSha256Url != null ? exactSha256Url : fallbackSha256Url);
    }

    static boolean isTrustedHttpsUrl(String url) {
        if (url == null || url.isBlank()) return false;
        try {
            URI uri = URI.create(url.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                return false;
            }
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                return false;
            }
            String lowerHost = host.toLowerCase(Locale.ROOT);
            return lowerHost.equals("github.com")
                    || lowerHost.equals("api.github.com")
                    || lowerHost.equals("objects.githubusercontent.com")
                    || lowerHost.endsWith(".githubusercontent.com");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public boolean isNewer(String remoteTag) {
        if (remoteTag == null || remoteTag.isBlank()) return false;
        return compareVersions(remoteTag, getCurrentVersion()) > 0;
    }

    /**
     * 單調語意版本比較：回傳 >0 代表 remoteVersion 較新，0 代表相等，<0 代表較舊。
     */
    static int compareVersions(String remoteVersion, String currentVersion) {
        ParsedVersion remote = ParsedVersion.parse(remoteVersion);
        ParsedVersion current = ParsedVersion.parse(currentVersion);

        int maxLen = Math.max(remote.numbers.length, current.numbers.length);
        for (int i = 0; i < maxLen; i++) {
            int r = i < remote.numbers.length ? remote.numbers[i] : 0;
            int c = i < current.numbers.length ? current.numbers[i] : 0;
            if (r != c) {
                return Integer.compare(r, c);
            }
        }
        // 相同主版本號時，正式版（無 pre-release）高於 pre-release
        if (remote.preRelease.isEmpty() && !current.preRelease.isEmpty()) return 1;
        if (!remote.preRelease.isEmpty() && current.preRelease.isEmpty()) return -1;
        return remote.preRelease.compareToIgnoreCase(current.preRelease);
    }

    private record ParsedVersion(int[] numbers, String preRelease) {
        static ParsedVersion parse(String raw) {
            String clean = raw == null ? "" : raw.trim();
            if (clean.startsWith("v") || clean.startsWith("V")) {
                clean = clean.substring(1);
            }
            int dashIdx = clean.indexOf('-');
            String core = dashIdx >= 0 ? clean.substring(0, dashIdx) : clean;
            String pre = dashIdx >= 0 ? clean.substring(dashIdx + 1) : "";

            String[] parts = core.split("\\.");
            int[] nums = new int[parts.length];
            for (int i = 0; i < parts.length; i++) {
                String digits = parts[i].replaceAll("[^0-9]", "");
                if (!digits.isEmpty()) {
                    try {
                        nums[i] = Integer.parseInt(digits);
                    } catch (NumberFormatException ignored) {
                        nums[i] = 0;
                    }
                }
            }
            return new ParsedVersion(nums, pre);
        }
    }

    public CompletableFuture<UpdateResult> downloadAndInstall(String tagOrNull) {
        return fetchRelease(tagOrNull).thenCompose(info -> {
            if (!isNewer(info.tag())) {
                return CompletableFuture.completedFuture(new UpdateResult(
                        false, false, info.tag(),
                        "Refused non-newer or downgrade version: " + info.tag() + " (current: " + getCurrentVersion() + ")",
                        "updater.err-not-newer",
                        Map.of("%tag%", info.tag(), "%current%", getCurrentVersion())
                ));
            }
            if (!isTrustedHttpsUrl(info.jarDownloadUrl())) {
                return CompletableFuture.completedFuture(new UpdateResult(
                        false, false, info.tag(),
                        "Untrusted JAR download URL",
                        "updater.err-untrusted-url",
                        Map.of()
                ));
            }
            if (info.sha256DownloadUrl() == null || !isTrustedHttpsUrl(info.sha256DownloadUrl())) {
                return CompletableFuture.completedFuture(new UpdateResult(
                        false, false, info.tag(),
                        "Release does not provide a trusted SHA-256 checksum asset",
                        "updater.err-no-sha256",
                        Map.of()
                ));
            }

            final Path tempFile;
            try {
                tempFile = Files.createTempFile("acheckin-update-", ".jar");
            } catch (IOException e) {
                return CompletableFuture.completedFuture(new UpdateResult(false, false, info.tag(), e.getMessage()));
            }

            HttpRequest downloadReq = HttpRequest.newBuilder()
                    .uri(URI.create(info.jarDownloadUrl()))
                    .timeout(Duration.ofSeconds(60))
                    .header("User-Agent", "ACheckIn-Updater")
                    .GET()
                    .build();

            HttpRequest shaReq = HttpRequest.newBuilder()
                    .uri(URI.create(info.sha256DownloadUrl()))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", "ACheckIn-Updater")
                    .GET()
                    .build();

            CompletableFuture<HttpResponse<Path>> jarFuture = httpClient.sendAsync(downloadReq, HttpResponse.BodyHandlers.ofFile(tempFile));
            CompletableFuture<HttpResponse<String>> shaFuture = httpClient.sendAsync(shaReq, HttpResponse.BodyHandlers.ofString());

            return jarFuture.thenCombine(shaFuture, (jarResp, shaResp) -> {
                if (jarResp.statusCode() != 200) {
                    return new UpdateResult(false, false, info.tag(),
                            "Download HTTP " + jarResp.statusCode(),
                            "updater.err-download-http",
                            Map.of("%code%", String.valueOf(jarResp.statusCode())));
                }
                if (shaResp.statusCode() != 200) {
                    return new UpdateResult(false, false, info.tag(),
                            "Checksum HTTP " + shaResp.statusCode(),
                            "updater.err-checksum-http",
                            Map.of("%code%", String.valueOf(shaResp.statusCode())));
                }
                String expectedHash = extractSha256(shaResp.body());
                if (expectedHash == null) {
                    return new UpdateResult(false, false, info.tag(),
                            "Invalid SHA-256 checksum format",
                            "updater.err-invalid-sha256",
                            Map.of());
                }
                try {
                    String actualHash = computeFileSha256(tempFile);
                    if (!MessageDigest.isEqual(
                            expectedHash.getBytes(StandardCharsets.US_ASCII),
                            actualHash.getBytes(StandardCharsets.US_ASCII))) {
                        return new UpdateResult(false, false, info.tag(),
                                "SHA-256 verification failed",
                                "updater.err-sha256-mismatch",
                                Map.of());
                    }
                } catch (IOException | NoSuchAlgorithmException e) {
                    return new UpdateResult(false, false, info.tag(), "SHA-256 computation error: " + e.getMessage());
                }
                return installJar(tempFile, info.tag());
            }).whenComplete((res, ex) -> {
                if (ex != null || res == null || !res.success()) {
                    deleteQuietly(tempFile);
                }
            });
        }).exceptionally(ex -> new UpdateResult(
                false, false,
                tagOrNull == null ? "latest" : tagOrNull,
                ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage()
        ));
    }

    public void close() {
        httpClient.shutdownNow();
        httpClient.close();
    }

    static String extractSha256(String body) {
        if (body == null) return null;
        Matcher m = SHA256_PATTERN.matcher(body.trim());
        return m.find() ? m.group(1).toLowerCase(Locale.ROOT) : null;
    }

    static String computeFileSha256(Path file) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[8192];
        try (InputStream in = Files.newInputStream(file)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
        }
    }

    private UpdateResult installJar(Path tempFile, String tag) {
        String replaceMode = configManager.getConfig().getString("updater.replace-mode", "DIRECT").toUpperCase(Locale.ROOT);
        File currentJar;
        try {
            currentJar = new File(ACheckInPlugin.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (Exception e) {
            currentJar = new File(plugin.getDataFolder().getParentFile(), "acheckin.jar");
        }

        if ("DIRECT".equals(replaceMode)) {
            try {
                // 不預先刪除執行中 JAR，直接原子/覆蓋移動以降低損毀風險
                Files.move(tempFile, currentJar.toPath(), StandardCopyOption.REPLACE_EXISTING);
                return new UpdateResult(true, true, tag, null);
            } catch (IOException lockError) {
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
            deleteQuietly(tempFile);
            return new UpdateResult(false, false, tag, e.getMessage());
        }
    }
}
