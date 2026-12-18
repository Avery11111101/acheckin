package dev.avery.acheckin.storage;

import java.util.UUID;

public record PlayerCheckInData(
        UUID uuid,
        String playerName,
        int streak,
        int totalDays,
        long lastCheckInEpoch,
        int makeupCards
) {
    public PlayerCheckInData(UUID uuid, String playerName, int streak, int totalDays, long lastCheckInEpoch) {
        this(uuid, playerName, streak, totalDays, lastCheckInEpoch, 0);
    }

    public PlayerCheckInData withMakeupCards(int newMakeupCards) {
        return new PlayerCheckInData(uuid, playerName, streak, totalDays, lastCheckInEpoch, Math.max(0, newMakeupCards));
    }

    public static PlayerCheckInData empty(UUID uuid, String playerName) {
        return new PlayerCheckInData(uuid, playerName, 0, 0, 0L, 0);
    }
}
