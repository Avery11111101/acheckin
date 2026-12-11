package dev.avery.acheckin.pack;

import java.util.Locale;

/**
 * 禮包抽獎動畫模式。
 */
public enum DrawAnimationMode {
    /** 僅結果隨機（預設）：俄羅斯轉盤環形軌道動畫，位置有序不雜亂 */
    PSEUDO_RANDOM,
    /** 跳動真隨機：中央區域位置與物品皆為隨機跳動 */
    TRUE_RANDOM;

    /**
     * 從設定檔字串解析模式，若無效或空白則回傳預設的 {@link #PSEUDO_RANDOM}。
     */
    public static DrawAnimationMode fromConfig(String raw) {
        DrawAnimationMode parsed = fromNullable(raw);
        return parsed != null ? parsed : PSEUDO_RANDOM;
    }

    /**
     * 解析可為空的模式字串；若為空或無效值則回傳 {@code null}（代表跟隨全域預設）。
     */
    public static DrawAnimationMode fromNullable(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "PSEUDO_RANDOM", "PSEUDO", "ROULETTE" -> PSEUDO_RANDOM;
            case "TRUE_RANDOM", "TRUE", "RANDOM" -> TRUE_RANDOM;
            default -> null;
        };
    }

    /**
     * 切換至另一種動畫模式。
     */
    public DrawAnimationMode toggle() {
        return this == PSEUDO_RANDOM ? TRUE_RANDOM : PSEUDO_RANDOM;
    }
}
