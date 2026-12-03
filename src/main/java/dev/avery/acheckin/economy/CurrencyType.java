package dev.avery.acheckin.economy;

/**
 * 禮包商店支援的貨幣類型。
 */
public enum CurrencyType {
    VAULT("Vault 金幣", "Vault"),
    PLAYER_POINTS("PlayerPoints 點數", "PlayerPoints");

    private final String zhLabel;
    private final String enLabel;

    CurrencyType(String zhLabel, String enLabel) {
        this.zhLabel = zhLabel;
        this.enLabel = enLabel;
    }

    public String getLabel(boolean zh) {
        return zh ? zhLabel : enLabel;
    }

    public CurrencyType next() {
        return this == VAULT ? PLAYER_POINTS : VAULT;
    }

    public static CurrencyType parse(String raw) {
        if (raw == null) return VAULT;
        return switch (raw.trim().toUpperCase()) {
            case "PLAYER_POINTS", "PLAYERPOINTS", "POINTS" -> PLAYER_POINTS;
            default -> VAULT;
        };
    }
}
