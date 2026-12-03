package dev.avery.acheckin.storage;

import java.util.UUID;

public record PlayerCheckInData(
        UUID uuid,
        String playerName,
        int streak,
        int totalDays,
        long lastCheckInEpoch
) {
    public static PlayerCheckInData empty(UUID uuid, String playerName) {
        return new PlayerCheckInData(uuid, playerName, 0, 0, 0L);
    }
}
