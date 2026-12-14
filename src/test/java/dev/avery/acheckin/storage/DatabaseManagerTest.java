package dev.avery.acheckin.storage;

import dev.avery.acheckin.pack.DrawAnimationMode;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DatabaseManagerTest {
    @TempDir
    Path tempDir;

    private DatabaseManager db;

    @BeforeEach
    void setUp() throws Exception {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getDataFolder()).thenReturn(tempDir.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("DatabaseManagerTest"));

        db = new DatabaseManager(plugin);
        db.init();
    }

    @AfterEach
    void tearDown() {
        if (db != null) {
            db.close();
        }
    }

    @Test
    void initCreatesSchemaAndSaveLoadPlayerWorks() throws Exception {
        Path dbFile = tempDir.resolve("acheckin.db");
        assertTrue(Files.exists(dbFile));

        UUID uuid = UUID.randomUUID();
        PlayerCheckInData initial = db.loadPlayer(uuid, "Avery").join();
        assertEquals(0, initial.streak());
        assertEquals(0, initial.totalDays());
        assertEquals(0L, initial.lastCheckInEpoch());

        PlayerCheckInData saved = new PlayerCheckInData(uuid, "Avery", 5, 12, 1_700_000_000_000L);
        db.savePlayer(saved).join();

        PlayerCheckInData loaded = db.loadPlayer(uuid, null).join();
        assertEquals(saved, loaded);

        PlayerCheckInData updated = new PlayerCheckInData(uuid, "AveryRenamed", 6, 13, 1_700_086_400_000L);
        db.savePlayer(updated).join();
        assertEquals(updated, db.loadPlayer(uuid, null).join());
    }

    @Test
    void loadPlayerByNameIsCaseInsensitive() {
        assertEquals(Optional.empty(), db.loadPlayerByName(null).join());
        assertEquals(Optional.empty(), db.loadPlayerByName("   ").join());

        UUID uuid = UUID.randomUUID();
        PlayerCheckInData saved = new PlayerCheckInData(uuid, "MixedCaseUser", 3, 9, 1_700_000_123_000L);
        db.savePlayer(saved).join();

        Optional<PlayerCheckInData> lower = db.loadPlayerByName("mixedcaseuser").join();
        Optional<PlayerCheckInData> upper = db.loadPlayerByName("  MIXEDCASEUSER ").join();
        assertTrue(lower.isPresent());
        assertTrue(upper.isPresent());
        assertEquals(saved, lower.get());
        assertEquals(saved, upper.get());
    }

    @Test
    void holidayClaimIsAtomicAndRollbackRestoresEligibility() {
        UUID uuid = UUID.randomUUID();
        assertFalse(db.hasClaimedHoliday(uuid, "christmas", "2026").join());

        assertTrue(db.claimHolidayIfAbsent(uuid, "christmas", "2026").join());
        assertFalse(db.claimHolidayIfAbsent(uuid, "christmas", "2026").join());
        assertTrue(db.hasClaimedHoliday(uuid, "christmas", "2026").join());

        db.rollbackHolidayClaim(uuid, "christmas", "2026").join();
        assertFalse(db.hasClaimedHoliday(uuid, "christmas", "2026").join());
        assertTrue(db.claimHolidayIfAbsent(uuid, "christmas", "2026").join());
    }

    @Test
    void packPurchaseLimitsAndRollbackAutoDeletesZeroCountRow() throws Exception {
        UUID uuid = UUID.randomUUID();
        String packId = "starter_pack";
        String day1 = "2026-12-04";
        String day2 = "2026-12-05";

        assertEquals(DatabaseManager.PurchaseAttemptStatus.RESERVED,
                db.tryRecordPackPurchase(uuid, packId, day1, 2, 3).join());
        assertEquals(DatabaseManager.PurchaseAttemptStatus.RESERVED,
                db.tryRecordPackPurchase(uuid, packId, day1, 2, 3).join());
        assertEquals(DatabaseManager.PurchaseAttemptStatus.DAILY_LIMIT,
                db.tryRecordPackPurchase(uuid, packId, day1, 2, 3).join());

        assertArrayEquals(new int[]{2, 2}, db.getPackPurchaseStats(uuid, packId, day1).join());

        assertEquals(DatabaseManager.PurchaseAttemptStatus.RESERVED,
                db.tryRecordPackPurchase(uuid, packId, day2, 2, 3).join());
        assertEquals(DatabaseManager.PurchaseAttemptStatus.TOTAL_LIMIT,
                db.tryRecordPackPurchase(uuid, packId, day2, 2, 3).join());
        assertArrayEquals(new int[]{1, 3}, db.getPackPurchaseStats(uuid, packId, day2).join());

        // Rollback day2 from 1 -> 0: row must be deleted
        db.rollbackPackPurchase(uuid, packId, day2).join();
        assertArrayEquals(new int[]{0, 2}, db.getPackPurchaseStats(uuid, packId, day2).join());

        db.close();
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + tempDir.resolve("acheckin.db").toAbsolutePath());
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT COUNT(*) FROM pack_purchases WHERE uuid = ? AND pack_id = ? AND purchase_date = ?")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, packId);
            ps.setString(3, day2);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1));
            }
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void queuedWritesBeforeCloseFinishWithoutIllegalStateException() throws Exception {
        Method supplyDbAsync = DatabaseManager.class.getDeclaredMethod("supplyDbAsync", Supplier.class);
        supplyDbAsync.setAccessible(true);

        CountDownLatch blockerStarted = new CountDownLatch(1);
        CountDownLatch releaseBlocker = new CountDownLatch(1);

        CompletableFuture<String> blockerFuture = (CompletableFuture<String>) supplyDbAsync.invoke(
                db,
                (Supplier<String>) () -> {
                    blockerStarted.countDown();
                    try {
                        releaseBlocker.await(2, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return "blocked-done";
                }
        );

        assertTrue(blockerStarted.await(2, TimeUnit.SECONDS));

        UUID queuedUuid = UUID.randomUUID();
        PlayerCheckInData queuedData = new PlayerCheckInData(queuedUuid, "QueuedUser", 11, 22, 1_700_123_456_000L);
        CompletableFuture<Void> queuedSaveFuture = db.savePlayer(queuedData);

        Thread closer = new Thread(() -> db.close(), "Test-Closer");
        closer.start();

        // Wait until closer has set closed=true (verified by post-close write failing with IllegalStateException)
        CompletableFuture<Void> postCloseFuture = null;
        for (int i = 0; i < 100; i++) {
            CompletableFuture<Void> probe = db.savePlayer(PlayerCheckInData.empty(UUID.randomUUID(), "Rejected"));
            if (probe.isCompletedExceptionally()) {
                postCloseFuture = probe;
                break;
            }
            Thread.yield();
        }
        assertNotNull(postCloseFuture, "Expected calls after close() started to fail with IllegalStateException");
        CompletionException postEx = assertThrows(CompletionException.class, postCloseFuture::join);
        assertInstanceOf(IllegalStateException.class, postEx.getCause());

        releaseBlocker.countDown();
        assertEquals("blocked-done", blockerFuture.get(3, TimeUnit.SECONDS));
        assertDoesNotThrow(() -> queuedSaveFuture.get(3, TimeUnit.SECONDS));
        closer.join(3000);
        assertFalse(closer.isAlive());

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + tempDir.resolve("acheckin.db").toAbsolutePath());
             PreparedStatement ps = conn.prepareStatement("SELECT player_name, streak, total_days FROM player_checkin WHERE uuid = ?")) {
            ps.setString(1, queuedUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals("QueuedUser", rs.getString("player_name"));
                assertEquals(11, rs.getInt("streak"));
                assertEquals(22, rs.getInt("total_days"));
            }
        }
    }

    @Test
    void playerDrawAnimationModeCanBeSavedUpdatedAndReset() {
        UUID uuid = UUID.randomUUID();
        assertEquals(Optional.empty(), db.getPlayerDrawAnimationMode(uuid).join());

        db.setPlayerDrawAnimationMode(uuid, DrawAnimationMode.TRUE_RANDOM).join();
        assertEquals(Optional.of(DrawAnimationMode.TRUE_RANDOM), db.getPlayerDrawAnimationMode(uuid).join());

        db.setPlayerDrawAnimationMode(uuid, DrawAnimationMode.PSEUDO_RANDOM).join();
        assertEquals(Optional.of(DrawAnimationMode.PSEUDO_RANDOM), db.getPlayerDrawAnimationMode(uuid).join());

        db.setPlayerDrawAnimationMode(uuid, null).join();
        assertEquals(Optional.empty(), db.getPlayerDrawAnimationMode(uuid).join());
    }

    @Test
    void confirmPreferenceCrudAndIndependentResetWork() {
        UUID uuid = UUID.randomUUID();
        assertEquals("FOLLOW_GLOBAL", db.getConfirmPreference(uuid).join());

        db.setConfirmPreference(uuid, "ENABLED").join();
        assertEquals("ENABLED", db.getConfirmPreference(uuid).join());

        db.setPlayerDrawAnimationMode(uuid, DrawAnimationMode.TRUE_RANDOM).join();
        assertEquals("ENABLED", db.getConfirmPreference(uuid).join());

        // Resetting draw animation mode must not wipe confirm_before_buy
        db.setPlayerDrawAnimationMode(uuid, null).join();
        assertEquals(Optional.empty(), db.getPlayerDrawAnimationMode(uuid).join());
        assertEquals("ENABLED", db.getConfirmPreference(uuid).join());

        db.setConfirmPreference(uuid, "DISABLED").join();
        assertEquals("DISABLED", db.getConfirmPreference(uuid).join());

        db.setConfirmPreference(uuid, "FOLLOW_GLOBAL").join();
        assertEquals("FOLLOW_GLOBAL", db.getConfirmPreference(uuid).join());

        db.setConfirmPreference(uuid, "ENABLED").join();
        db.setConfirmPreference(uuid, null).join();
        assertEquals("FOLLOW_GLOBAL", db.getConfirmPreference(uuid).join());
    }

    @Test
    void initMigratesLegacyPlayerSettingsTableWithoutConfirmColumn(@TempDir Path legacyDir) throws Exception {
        Path legacyDb = legacyDir.resolve("acheckin.db");
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + legacyDb.toAbsolutePath());
             var stmt = conn.createStatement()) {
            stmt.execute("""
                CREATE TABLE player_settings (
                    uuid TEXT PRIMARY KEY,
                    draw_animation_mode TEXT
                )
            """);
            stmt.execute("INSERT INTO player_settings (uuid, draw_animation_mode) VALUES ('" + UUID.randomUUID() + "', 'TRUE_RANDOM')");
        }

        JavaPlugin legacyPlugin = mock(JavaPlugin.class);
        when(legacyPlugin.getDataFolder()).thenReturn(legacyDir.toFile());
        when(legacyPlugin.getLogger()).thenReturn(Logger.getLogger("LegacyMigrationTest"));

        DatabaseManager migratedDb = new DatabaseManager(legacyPlugin);
        try {
            migratedDb.init();
            UUID uuid = UUID.randomUUID();
            migratedDb.setConfirmPreference(uuid, "DISABLED").join();
            assertEquals("DISABLED", migratedDb.getConfirmPreference(uuid).join());
        } finally {
            migratedDb.close();
        }
    }
}
