package dev.avery.acheckin.checkin;

import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.storage.DatabaseManager;
import dev.avery.acheckin.storage.PlayerCheckInData;
import dev.avery.acheckin.webhook.DiscordWebhookService;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Method;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CheckInManagerTest {
    private static final long HOUR_MS = 3_600_000L;
    private static final long MIN_MS = 60_000L;

    private JavaPlugin plugin;
    private ConfigManager configManager;
    private DatabaseManager databaseManager;
    private CheckInManager checkInManager;
    private Method computeNextStreakMethod;
    private Method computeMakeupDataMethod;
    private Method computeResetCooldownEpochMethod;

    @BeforeEach
    void setUp() throws Exception {
        plugin = mock(JavaPlugin.class);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("CheckInManagerTest"));
        when(plugin.isEnabled()).thenReturn(false);

        configManager = mock(ConfigManager.class);
        when(configManager.getCheckInMode()).thenReturn("UTC_DAILY");
        when(configManager.getUtcResetTime()).thenReturn(LocalTime.MIDNIGHT);
        when(configManager.getCooldownHours()).thenReturn(24L);
        when(configManager.getGraceHours()).thenReturn(24L);

        databaseManager = mock(DatabaseManager.class);
        checkInManager = new CheckInManager(
                plugin,
                configManager,
                mock(MessageManager.class),
                databaseManager,
                mock(RewardManager.class),
                mock(DiscordWebhookService.class)
        );

        computeNextStreakMethod = CheckInManager.class.getDeclaredMethod("computeNextStreak", PlayerCheckInData.class, long.class);
        computeNextStreakMethod.setAccessible(true);
        computeMakeupDataMethod = CheckInManager.class.getDeclaredMethod("computeMakeupData", PlayerCheckInData.class, String.class, long.class);
        computeMakeupDataMethod.setAccessible(true);
        computeResetCooldownEpochMethod = CheckInManager.class.getDeclaredMethod("computeResetCooldownEpoch", PlayerCheckInData.class, long.class);
        computeResetCooldownEpochMethod.setAccessible(true);
    }

    private int invokeComputeNextStreak(PlayerCheckInData data, long nowMillis) throws Exception {
        return (int) computeNextStreakMethod.invoke(checkInManager, data, nowMillis);
    }

    private PlayerCheckInData invokeComputeMakeupData(PlayerCheckInData data, String name, long nowMillis) throws Exception {
        return (PlayerCheckInData) computeMakeupDataMethod.invoke(checkInManager, data, name, nowMillis);
    }

    private long invokeComputeResetCooldownEpoch(PlayerCheckInData data, long nowMillis) throws Exception {
        return (long) computeResetCooldownEpochMethod.invoke(checkInManager, data, nowMillis);
    }

    private static long utcMillis(String isoInstant) {
        return Instant.parse(isoInstant).toEpochMilli();
    }

    @Test
    void getCurrentUtcDateMatchesUtcClock() {
        LocalDate before = LocalDate.now(ZoneOffset.UTC);
        LocalDate actual = checkInManager.getCurrentUtcDate();
        LocalDate after = LocalDate.now(ZoneOffset.UTC);
        assertTrue(actual.equals(before) || actual.equals(after));
    }

    @Test
    void utcDailyCheckInEligibilityRemainingAndStreakTransitions() throws Exception {
        when(configManager.getCheckInMode()).thenReturn("UTC_DAILY");
        when(configManager.getUtcResetTime()).thenReturn(LocalTime.of(8, 0));

        UUID uuid = UUID.randomUUID();
        PlayerCheckInData neverChecked = PlayerCheckInData.empty(uuid, "Avery");
        long nowBeforeReset = utcMillis("2026-12-05T07:59:00Z");
        assertTrue(checkInManager.canCheckIn(neverChecked, nowBeforeReset));
        assertEquals(1, invokeComputeNextStreak(neverChecked, nowBeforeReset));

        long checkedYesterdayAfterReset = utcMillis("2026-12-04T09:00:00Z");
        PlayerCheckInData checkedInCurrentCycle = new PlayerCheckInData(uuid, "Avery", 4, 10, checkedYesterdayAfterReset);
        assertFalse(checkInManager.canCheckIn(checkedInCurrentCycle, nowBeforeReset));
        assertEquals("00h 01m 00s", checkInManager.getRemainingFormatted(checkedInCurrentCycle, nowBeforeReset));

        long exactReset = utcMillis("2026-12-05T08:00:00Z");
        assertTrue(checkInManager.canCheckIn(checkedInCurrentCycle, exactReset));
        assertEquals(5, invokeComputeNextStreak(checkedInCurrentCycle, exactReset));

        long missedOneFullCycle = utcMillis("2026-12-06T08:00:00Z");
        assertEquals(1, invokeComputeNextStreak(checkedInCurrentCycle, missedOneFullCycle));
    }

    @Test
    void cooldown24hModeEnforcesCooldownAndZeroGraceBuffer() throws Exception {
        when(configManager.getCheckInMode()).thenReturn("COOLDOWN_24H");
        when(configManager.getCooldownHours()).thenReturn(24L);
        when(configManager.getGraceHours()).thenReturn(12L);

        UUID uuid = UUID.randomUUID();
        long lastCheckIn = utcMillis("2026-12-01T00:00:00Z");
        PlayerCheckInData data = new PlayerCheckInData(uuid, "Avery", 3, 5, lastCheckIn);

        assertFalse(checkInManager.canCheckIn(data, lastCheckIn + 24 * HOUR_MS - 1000L));
        assertEquals("00h 00m 01s", checkInManager.getRemainingFormatted(data, lastCheckIn + 24 * HOUR_MS - 1000L));
        assertTrue(checkInManager.canCheckIn(data, lastCheckIn + 24 * HOUR_MS));
        assertEquals("00h 00m 00s", checkInManager.getRemainingFormatted(data, lastCheckIn + 24 * HOUR_MS));

        assertEquals(4, invokeComputeNextStreak(data, lastCheckIn + 36 * HOUR_MS));
        assertEquals(1, invokeComputeNextStreak(data, lastCheckIn + 36 * HOUR_MS + 1L));

        when(configManager.getGraceHours()).thenReturn(0L);
        assertEquals(4, invokeComputeNextStreak(data, lastCheckIn + 24 * HOUR_MS + 5 * MIN_MS));
        assertEquals(1, invokeComputeNextStreak(data, lastCheckIn + 24 * HOUR_MS + 5 * MIN_MS + 1L));
    }

    @Test
    void resetCooldownNeverRevivesBrokenStreakAndUnlocksActiveCooldown() throws Exception {
        UUID uuid = UUID.randomUUID();
        long now = utcMillis("2026-12-05T12:00:00Z");

        PlayerCheckInData empty = PlayerCheckInData.empty(uuid, "Avery");
        assertEquals(0L, invokeComputeResetCooldownEpoch(empty, now));

        // Broken streak from 5 days ago (already check-in eligible): timestamp must stay intact
        long staleEpoch = utcMillis("2026-11-30T10:00:00Z");
        PlayerCheckInData staleData = new PlayerCheckInData(uuid, "Avery", 7, 20, staleEpoch);
        assertTrue(checkInManager.canCheckIn(staleData, now));
        assertEquals(staleEpoch, invokeComputeResetCooldownEpoch(staleData, now));
        assertEquals(1, invokeComputeNextStreak(staleData, now));

        // Checked in today in UTC_DAILY: reset moves epoch 1s before cycle start so next check-in continues streak
        when(configManager.getCheckInMode()).thenReturn("UTC_DAILY");
        when(configManager.getUtcResetTime()).thenReturn(LocalTime.MIDNIGHT);
        PlayerCheckInData todayCheckedUtc = new PlayerCheckInData(uuid, "Avery", 7, 20, utcMillis("2026-12-05T03:00:00Z"));
        long adjustedUtc = invokeComputeResetCooldownEpoch(todayCheckedUtc, now);
        PlayerCheckInData afterResetUtc = new PlayerCheckInData(uuid, "Avery", 7, 20, adjustedUtc);
        assertTrue(checkInManager.canCheckIn(afterResetUtc, now));
        assertEquals(8, invokeComputeNextStreak(afterResetUtc, now));

        // Checked in recently in COOLDOWN_24H with graceHours == 0: 5m buffer allows immediate check-in without losing streak
        when(configManager.getCheckInMode()).thenReturn("COOLDOWN_24H");
        when(configManager.getCooldownHours()).thenReturn(24L);
        when(configManager.getGraceHours()).thenReturn(0L);
        PlayerCheckInData todayCheckedCooldown = new PlayerCheckInData(uuid, "Avery", 7, 20, now - 2 * HOUR_MS);
        long adjustedCooldown = invokeComputeResetCooldownEpoch(todayCheckedCooldown, now);
        PlayerCheckInData afterResetCooldown = new PlayerCheckInData(uuid, "Avery", 7, 20, adjustedCooldown);
        assertTrue(checkInManager.canCheckIn(afterResetCooldown, now));
        assertEquals(8, invokeComputeNextStreak(afterResetCooldown, now));
    }

    @Test
    void resetCooldownPublicFlowPersistsWithoutRevivingBrokenStreak() {
        UUID uuid = UUID.randomUUID();
        long staleEpoch = System.currentTimeMillis() - 5L * 24 * HOUR_MS;
        PlayerCheckInData stale = new PlayerCheckInData(uuid, "Steve", 9, 30, staleEpoch);

        Player target = mock(Player.class);
        when(target.getUniqueId()).thenReturn(uuid);
        when(target.getName()).thenReturn("Steve");
        when(databaseManager.loadPlayer(uuid, "Steve")).thenReturn(CompletableFuture.completedFuture(stale));
        when(databaseManager.savePlayer(any())).thenReturn(CompletableFuture.completedFuture(null));

        checkInManager.resetCooldown(target, "Console", () -> {});

        ArgumentCaptor<PlayerCheckInData> captor = ArgumentCaptor.forClass(PlayerCheckInData.class);
        verify(databaseManager).savePlayer(captor.capture());
        assertEquals(staleEpoch, captor.getValue().lastCheckInEpoch());
        assertEquals(9, captor.getValue().streak());
        assertEquals(30, captor.getValue().totalDays());
    }

    @Test
    void makeupCheckInHandlesAlreadyCheckedBridgeableAndExpiredBoundaries() throws Exception {
        UUID uuid = UUID.randomUUID();
        long now = utcMillis("2026-12-05T12:00:00Z");

        when(configManager.getCheckInMode()).thenReturn("UTC_DAILY");
        when(configManager.getUtcResetTime()).thenReturn(LocalTime.MIDNIGHT);

        // Already checked today -> preserves lastCheckInEpoch, increments streak & total
        long todayEpoch = utcMillis("2026-12-05T02:00:00Z");
        PlayerCheckInData checkedToday = new PlayerCheckInData(uuid, "Avery", 5, 10, todayEpoch);
        PlayerCheckInData makeupSameDay = invokeComputeMakeupData(checkedToday, "Avery", now);
        assertEquals(6, makeupSameDay.streak());
        assertEquals(11, makeupSameDay.totalDays());
        assertEquals(todayEpoch, makeupSameDay.lastCheckInEpoch());

        // Missed yesterday, last check-in was two days ago -> bridgeable, keeps today available
        long twoDaysAgoEpoch = utcMillis("2026-12-03T10:00:00Z");
        PlayerCheckInData missedYesterday = new PlayerCheckInData(uuid, "Avery", 5, 10, twoDaysAgoEpoch);
        PlayerCheckInData bridged = invokeComputeMakeupData(missedYesterday, "Avery", now);
        assertEquals(6, bridged.streak());
        assertEquals(11, bridged.totalDays());
        assertTrue(checkInManager.canCheckIn(bridged, now));
        assertEquals(7, invokeComputeNextStreak(bridged, now));

        // Missed multiple days (3 days ago) -> cannot bridge old streak, resets streak to 1
        long threeDaysAgoEpoch = utcMillis("2026-12-02T23:59:59Z");
        PlayerCheckInData expired = new PlayerCheckInData(uuid, "Avery", 5, 10, threeDaysAgoEpoch);
        PlayerCheckInData resetMakeup = invokeComputeMakeupData(expired, "Avery", now);
        assertEquals(1, resetMakeup.streak());
        assertEquals(11, resetMakeup.totalDays());
        assertTrue(checkInManager.canCheckIn(resetMakeup, now));

        // COOLDOWN_24H boundary: maxWindow = 24 + 24 = 48h, bridgeable limit = 48 + 24 = 72h
        when(configManager.getCheckInMode()).thenReturn("COOLDOWN_24H");
        when(configManager.getCooldownHours()).thenReturn(24L);
        when(configManager.getGraceHours()).thenReturn(24L);

        PlayerCheckInData withinBridge = new PlayerCheckInData(uuid, "Avery", 4, 8, now - 72 * HOUR_MS);
        PlayerCheckInData bridgedCooldown = invokeComputeMakeupData(withinBridge, "Avery", now);
        assertEquals(5, bridgedCooldown.streak());
        assertEquals(9, bridgedCooldown.totalDays());
        assertTrue(checkInManager.canCheckIn(bridgedCooldown, now));

        PlayerCheckInData beyondBridge = new PlayerCheckInData(uuid, "Avery", 4, 8, now - 72 * HOUR_MS - 1L);
        PlayerCheckInData expiredCooldown = invokeComputeMakeupData(beyondBridge, "Avery", now);
        assertEquals(1, expiredCooldown.streak());
        assertEquals(9, expiredCooldown.totalDays());
    }
}
