package dev.avery.acheckin.pack;

import java.util.Locale;

/**
 * 禮包發放模式：
 * - RANDOM：依權重隨機抽取其中一項獎勵
 * - ALL：不隨機，固定將禮包內所有獎勵項目全部發放
 */
public enum PackMode {
    RANDOM("隨機抽取", "Random Draw"),
    ALL("固定全領", "Fixed (All Items)");

    private final String zhLabel;
    private final String enLabel;

    PackMode(String zhLabel, String enLabel) {
        this.zhLabel = zhLabel;
        this.enLabel = enLabel;
    }

    /**
     * 取得對應語系的顯示名稱。
     */
    public String getLabel(boolean chinese) {
        return chinese ? zhLabel : enLabel;
    }

    /**
     * 切換至下一個發放模式。
     */
    public PackMode next() {
        return this == RANDOM ? ALL : RANDOM;
    }

    /**
     * 由設定字串解析發放模式，相容 FIXED 等別名；無法識別時預設回傳 RANDOM。
     */
    public static PackMode parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return RANDOM;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if ("ALL".equals(normalized) || "FIXED".equals(normalized) || "EXACT".equals(normalized)) {
            return ALL;
        }
        return RANDOM;
    }
}
