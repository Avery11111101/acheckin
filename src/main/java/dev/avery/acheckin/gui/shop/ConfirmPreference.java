package dev.avery.acheckin.gui.shop;

import java.util.Locale;

/**
 * 玩家購買禮包前的確認視窗個人偏好（三態）。
 */
public enum ConfirmPreference {
    FOLLOW_GLOBAL,
    ENABLED,
    DISABLED;

    public static ConfirmPreference fromNullable(String raw) {
        if (raw == null || raw.isBlank()) {
            return FOLLOW_GLOBAL;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "ENABLED", "ON", "TRUE" -> ENABLED;
            case "DISABLED", "OFF", "FALSE" -> DISABLED;
            default -> FOLLOW_GLOBAL;
        };
    }

    public ConfirmPreference nextCycle() {
        return switch (this) {
            case FOLLOW_GLOBAL -> ENABLED;
            case ENABLED -> DISABLED;
            case DISABLED -> FOLLOW_GLOBAL;
        };
    }

    public boolean isEffectiveEnabled(boolean globalDefault) {
        return switch (this) {
            case FOLLOW_GLOBAL -> globalDefault;
            case ENABLED -> true;
            case DISABLED -> false;
        };
    }

    public String toDbValue() {
        return this == FOLLOW_GLOBAL ? null : name();
    }
}
