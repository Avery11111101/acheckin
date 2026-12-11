package dev.avery.acheckin.pack;

import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

/**
 * 負責非同步向 random.org 取得真隨機數，並結合商品名稱、伺服器時間與伺服器運作時間產生抽獎種子。
 */
public class DrawSeedGenerator implements AutoCloseable {
    private static final URI RANDOM_ORG_URI = URI.create(
            "https://www.random.org/integers/?num=1&min=1&max=1000000000&col=1&base=10&format=plain&rnd=new"
    );
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(2);
    private static final int MIN_RANDOM = 1;
    private static final int MAX_RANDOM = 1_000_000_000;

    private final Logger logger;
    private final ExecutorService httpExecutor;
    private final HttpClient httpClient;
    private final SecureRandom secureRandom = new SecureRandom();

    public DrawSeedGenerator(Logger logger) {
        this.logger = logger != null ? logger : Logger.getLogger(DrawSeedGenerator.class.getName());
        this.httpExecutor = Executors.newVirtualThreadPerTaskExecutor();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(REQUEST_TIMEOUT)
                .executor(httpExecutor)
                .build();
    }

    /**
     * 非同步向 random.org 取得真隨機數（逾時 2 秒自動降級為 SecureRandom），並組裝完整隨機種子。
     */
    public CompletableFuture<PackDrawSeed> generateAsync(String packDisplayName) {
        HttpRequest request = HttpRequest.newBuilder(RANDOM_ORG_URI)
                .timeout(REQUEST_TIMEOUT)
                .header("User-Agent", "ACheckIn-MinecraftPlugin/1.2")
                .GET()
                .build();

        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .handle((response, throwable) -> {
                    int randomNumber;
                    boolean fromRandomOrg = false;
                    if (throwable == null && response != null && response.statusCode() == 200) {
                        Integer parsed = parseRandomOrgResponse(response.body());
                        if (parsed != null) {
                            randomNumber = parsed;
                            fromRandomOrg = true;
                        } else {
                            randomNumber = fallbackRandom();
                            logger.warning("Failed to parse random.org response, falling back to SecureRandom.");
                        }
                    } else {
                        randomNumber = fallbackRandom();
                        if (throwable != null) {
                            logger.fine("random.org request failed (" + throwable.getMessage() + "), falling back to SecureRandom.");
                        } else if (response != null) {
                            logger.fine("random.org returned HTTP " + response.statusCode() + ", falling back to SecureRandom.");
                        }
                    }
                    Instant now = Instant.now();
                    long uptimeMs = ManagementFactory.getRuntimeMXBean().getUptime();
                    return buildSeed(packDisplayName, now, uptimeMs, randomNumber, fromRandomOrg);
                });
    }

    /**
     * 依據指定素材組裝未經雜湊的顯示種子字串，並導出確定性 long 種子供 PRNG 抽獎使用。
     */
    public static PackDrawSeed buildSeed(
            String packDisplayName,
            Instant serverTime,
            long serverUptimeMs,
            int randomNumber,
            boolean fromRandomOrg
    ) {
        String safePackName = (packDisplayName == null || packDisplayName.isBlank())
                ? "pack"
                : packDisplayName.trim().replaceAll("\\s+", "_");
        String timeIso = DateTimeFormatter.ISO_INSTANT.format(serverTime != null ? serverTime : Instant.now());
        long safeUptime = Math.max(0L, serverUptimeMs);
        String sourceTag = fromRandomOrg ? "" : "(fallback)";
        String rawSeed = safePackName + "_" + timeIso + "_" + safeUptime + "ms_" + randomNumber + sourceTag;
        long numericSeed = deriveNumericSeed(rawSeed);
        return new PackDrawSeed(
                packDisplayName != null && !packDisplayName.isBlank() ? packDisplayName.trim() : "pack",
                timeIso,
                safeUptime,
                randomNumber,
                fromRandomOrg,
                rawSeed,
                numericSeed
        );
    }

    static Integer parseRandomOrgResponse(String body) {
        if (body == null) return null;
        String trimmed = body.trim();
        if (trimmed.isEmpty()) return null;
        try {
            int value = Integer.parseInt(trimmed);
            if (value >= MIN_RANDOM && value <= MAX_RANDOM) {
                return value;
            }
            return null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private int fallbackRandom() {
        return secureRandom.nextInt(MIN_RANDOM, MAX_RANDOM + 1);
    }

    private static long deriveNumericSeed(String rawSeed) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawSeed.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.wrap(hash, 0, Long.BYTES).getLong();
        } catch (NoSuchAlgorithmException e) {
            return rawSeed.hashCode();
        }
    }

    @Override
    public void close() {
        httpExecutor.shutdownNow();
    }
}
