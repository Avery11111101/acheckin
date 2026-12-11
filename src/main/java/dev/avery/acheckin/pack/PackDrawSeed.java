package dev.avery.acheckin.pack;

/**
 * 保存單次抽獎所使用的隨機種子與其四項組成素材：
 * 商品名稱、伺服器 UTC 時間、伺服器運作時間（毫秒），以及 random.org 真隨機數（或降級數值）。
 */
public record PackDrawSeed(
        String packDisplayName,
        String serverTimeIso,
        long serverUptimeMs,
        int trueRandomNumber,
        boolean fromRandomOrg,
        String rawSeedString,
        long numericSeed
) {
}
