package dev.avery.acheckin.storage;

import dev.avery.acheckin.pack.DrawAnimationMode;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public class DatabaseManager {
    public enum PurchaseAttemptStatus {
        RESERVED,
        DAILY_LIMIT,
        TOTAL_LIMIT
    }

    private final JavaPlugin plugin;
    private final String jdbcUrl;
    private final ExecutorService dbExecutor;
    private Connection connection;
    private volatile boolean closed = false;
    private volatile boolean connectionClosed = false;

    public DatabaseManager(JavaPlugin plugin) {
        this.plugin = plugin;
        File dbFile = new File(plugin.getDataFolder(), "acheckin.db");
        this.jdbcUrl = "jdbc:sqlite:" + dbFile.getAbsolutePath();
        this.dbExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "ACheckIn-SQLite");
            t.setDaemon(true);
            return t;
        });
    }

    public void init() throws SQLException {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }
        try {
            CompletableFuture.runAsync(() -> {
                try {
                    Connection conn = getConnection();
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("""
                            CREATE TABLE IF NOT EXISTS player_checkin (
                                uuid TEXT PRIMARY KEY,
                                player_name TEXT NOT NULL,
                                streak INTEGER NOT NULL DEFAULT 0,
                                total_days INTEGER NOT NULL DEFAULT 0,
                                last_checkin_epoch BIGINT NOT NULL DEFAULT 0,
                                makeup_cards INTEGER NOT NULL DEFAULT 0
                            )
                        """);
                        ensureMakeupCardsColumn(conn);
                        stmt.execute("""
                            CREATE TABLE IF NOT EXISTS player_checkin_history (
                                uuid TEXT NOT NULL,
                                check_date TEXT NOT NULL,
                                is_makeup INTEGER NOT NULL DEFAULT 0,
                                created_at BIGINT NOT NULL,
                                PRIMARY KEY (uuid, check_date)
                            )
                        """);
                        stmt.execute("""
                            CREATE TABLE IF NOT EXISTS holiday_claims (
                                uuid TEXT NOT NULL,
                                holiday_id TEXT NOT NULL,
                                cycle_key TEXT NOT NULL,
                                claimed_at BIGINT NOT NULL,
                                PRIMARY KEY (uuid, holiday_id, cycle_key)
                            )
                        """);
                        stmt.execute("""
                            CREATE TABLE IF NOT EXISTS pack_purchases (
                                uuid TEXT NOT NULL,
                                pack_id TEXT NOT NULL,
                                purchase_date TEXT NOT NULL,
                                count INTEGER NOT NULL DEFAULT 0,
                                PRIMARY KEY (uuid, pack_id, purchase_date)
                            )
                        """);
                        stmt.execute("""
                            CREATE TABLE IF NOT EXISTS player_settings (
                                uuid TEXT PRIMARY KEY,
                                draw_animation_mode TEXT
                            )
                        """);
                    }
                } catch (SQLException e) {
                    throw new CompletionException(e);
                }
            }, dbExecutor).join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof SQLException sqlEx) {
                throw sqlEx;
            }
            throw new SQLException("Failed to initialize SQLite database", e.getCause());
        }
    }

    private void ensureMakeupCardsColumn(Connection conn) throws SQLException {
        boolean hasColumn = false;
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA table_info(player_checkin)")) {
            while (rs.next()) {
                if ("makeup_cards".equalsIgnoreCase(rs.getString("name"))) {
                    hasColumn = true;
                    break;
                }
            }
        }
        if (!hasColumn) {
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("ALTER TABLE player_checkin ADD COLUMN makeup_cards INTEGER NOT NULL DEFAULT 0");
            }
        }
    }

    private Connection getConnection() throws SQLException {
        if (connectionClosed) {
            throw new SQLException("DatabaseManager connection is closed");
        }
        if (connection == null || connection.isClosed()) {
            connection = DriverManager.getConnection(jdbcUrl);
            try (Statement stmt = connection.createStatement()) {
                stmt.execute("PRAGMA busy_timeout = 5000");
                stmt.execute("PRAGMA journal_mode = WAL");
            }
        }
        return connection;
    }

    private <T> CompletableFuture<T> supplyDbAsync(Supplier<T> task) {
        if (closed) {
            return CompletableFuture.failedFuture(new IllegalStateException("DatabaseManager is closed"));
        }
        try {
            return CompletableFuture.supplyAsync(task, dbExecutor);
        } catch (RejectedExecutionException e) {
            return CompletableFuture.failedFuture(new IllegalStateException("DatabaseManager is closed", e));
        }
    }

    private CompletableFuture<Void> runDbAsync(Runnable task) {
        return supplyDbAsync(() -> {
            task.run();
            return null;
        });
    }

    public CompletableFuture<PlayerCheckInData> loadPlayer(UUID uuid, String playerName) {
        return supplyDbAsync(() -> {
            String sql = "SELECT player_name, streak, total_days, last_checkin_epoch, makeup_cards FROM player_checkin WHERE uuid = ?";
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return new PlayerCheckInData(
                                uuid,
                                playerName != null ? playerName : rs.getString("player_name"),
                                rs.getInt("streak"),
                                rs.getInt("total_days"),
                                rs.getLong("last_checkin_epoch"),
                                Math.max(0, rs.getInt("makeup_cards"))
                        );
                    }
                }
                return PlayerCheckInData.empty(uuid, playerName != null ? playerName : uuid.toString());
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to load player check-in data: " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    /**
     * 依玩家名稱不分大小寫查詢已存在的簽到資料。
     */
    public CompletableFuture<Optional<PlayerCheckInData>> loadPlayerByName(String playerName) {
        if (playerName == null || playerName.isBlank()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return supplyDbAsync(() -> {
            String sql = """
                SELECT uuid, player_name, streak, total_days, last_checkin_epoch, makeup_cards
                FROM player_checkin
                WHERE LOWER(player_name) = LOWER(?)
                ORDER BY last_checkin_epoch DESC
                LIMIT 1
            """;
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, playerName.trim());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        UUID uuid = UUID.fromString(rs.getString("uuid"));
                        return Optional.of(new PlayerCheckInData(
                                uuid,
                                rs.getString("player_name"),
                                rs.getInt("streak"),
                                rs.getInt("total_days"),
                                rs.getLong("last_checkin_epoch"),
                                Math.max(0, rs.getInt("makeup_cards"))
                        ));
                    }
                }
                return Optional.empty();
            } catch (SQLException | IllegalArgumentException e) {
                plugin.getLogger().severe("Failed to load player check-in data by name (" + playerName + "): " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    public CompletableFuture<Void> savePlayer(PlayerCheckInData data) {
        return runDbAsync(() -> {
            String sql = """
                INSERT INTO player_checkin (uuid, player_name, streak, total_days, last_checkin_epoch, makeup_cards)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT(uuid) DO UPDATE SET
                    player_name = excluded.player_name,
                    streak = excluded.streak,
                    total_days = excluded.total_days,
                    last_checkin_epoch = excluded.last_checkin_epoch,
                    makeup_cards = excluded.makeup_cards
            """;
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, data.uuid().toString());
                ps.setString(2, data.playerName());
                ps.setInt(3, data.streak());
                ps.setInt(4, data.totalDays());
                ps.setLong(5, data.lastCheckInEpoch());
                ps.setInt(6, Math.max(0, data.makeupCards()));
                ps.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to save player check-in data: " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    public CompletableFuture<Void> resetPlayer(UUID uuid) {
        return runDbAsync(() -> {
            try {
                Connection conn = getConnection();
                try (PreparedStatement ps = conn.prepareStatement("DELETE FROM player_checkin WHERE uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement("DELETE FROM player_checkin_history WHERE uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    ps.executeUpdate();
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to reset player check-in data: " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    /**
     * 選配清除指定玩家的節日領取紀錄與／或禮包購買紀錄。
     */
    public CompletableFuture<Void> deletePlayerExtraRecords(UUID uuid, boolean clearHolidays, boolean clearPurchases) {
        if (!clearHolidays && !clearPurchases) {
            return CompletableFuture.completedFuture(null);
        }
        return runDbAsync(() -> {
            try {
                Connection conn = getConnection();
                boolean previousAutoCommit = conn.getAutoCommit();
                conn.setAutoCommit(false);
                try {
                    if (clearHolidays) {
                        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM holiday_claims WHERE uuid = ?")) {
                            ps.setString(1, uuid.toString());
                            ps.executeUpdate();
                        }
                    }
                    if (clearPurchases) {
                        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM pack_purchases WHERE uuid = ?")) {
                            ps.setString(1, uuid.toString());
                            ps.executeUpdate();
                        }
                    }
                    conn.commit();
                } catch (SQLException e) {
                    try {
                        conn.rollback();
                    } catch (SQLException rollbackEx) {
                        e.addSuppressed(rollbackEx);
                    }
                    throw e;
                } finally {
                    try {
                        conn.setAutoCommit(previousAutoCommit);
                    } catch (SQLException ignored) {
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to delete extra player records for " + uuid + ": " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    public CompletableFuture<Boolean> hasClaimedHoliday(UUID uuid, String holidayId, String cycleKey) {
        return supplyDbAsync(() -> {
            String sql = "SELECT 1 FROM holiday_claims WHERE uuid = ? AND holiday_id = ? AND cycle_key = ?";
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, holidayId);
                ps.setString(3, cycleKey);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next();
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to check holiday claim: " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    public CompletableFuture<Void> recordHolidayClaim(UUID uuid, String holidayId, String cycleKey) {
        return claimHolidayIfAbsent(uuid, holidayId, cycleKey).thenAccept(ignored -> {});
    }

    /**
     * 原子性嘗試寫入節日領取紀錄，僅在本次成功插入新紀錄時回傳 true。
     */
    public CompletableFuture<Boolean> claimHolidayIfAbsent(UUID uuid, String holidayId, String cycleKey) {
        return supplyDbAsync(() -> {
            String sql = """
                INSERT OR IGNORE INTO holiday_claims (uuid, holiday_id, cycle_key, claimed_at)
                VALUES (?, ?, ?, ?)
            """;
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, holidayId);
                ps.setString(3, cycleKey);
                ps.setLong(4, System.currentTimeMillis());
                return ps.executeUpdate() > 0;
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to claim holiday: " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    /**
     * 回滾指定的節日領取紀錄（供玩家離線導致發獎失敗時恢復領取資格）。
     */
    public CompletableFuture<Void> rollbackHolidayClaim(UUID uuid, String holidayId, String cycleKey) {
        return runDbAsync(() -> {
            String sql = "DELETE FROM holiday_claims WHERE uuid = ? AND holiday_id = ? AND cycle_key = ?";
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, holidayId);
                ps.setString(3, cycleKey);
                ps.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to rollback holiday claim: " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    /**
     * 查詢玩家對指定禮包的購買次數：{今日購買次數, 歷史總購買次數}。
     */
    public CompletableFuture<int[]> getPackPurchaseStats(UUID uuid, String packId, String todayDate) {
        return supplyDbAsync(() -> {
            try {
                return queryPackPurchaseStats(getConnection(), uuid, packId, todayDate);
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to query pack purchase stats: " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    /**
     * 在單一交易中原子性檢查每日與總購買上限，若符合條件則預先累加購買次數。
     */
    public CompletableFuture<PurchaseAttemptStatus> tryRecordPackPurchase(
            UUID uuid, String packId, String todayDate, int dailyLimit, int totalLimit) {
        return tryRecordPackPurchase(uuid, packId, todayDate, dailyLimit, dailyLimit > 0, totalLimit);
    }

    /**
     * 在單一交易中原子性檢查每日與總購買上限（可明確指定是否強制執行每日上限，支援公式算出的 0 次上限）。
     */
    public CompletableFuture<PurchaseAttemptStatus> tryRecordPackPurchase(
            UUID uuid, String packId, String todayDate, int dailyLimit, boolean enforceDailyLimit, int totalLimit) {
        return supplyDbAsync(() -> {
            try {
                Connection conn = getConnection();
                boolean previousAutoCommit = conn.getAutoCommit();
                conn.setAutoCommit(false);
                try {
                    int[] stats = queryPackPurchaseStats(conn, uuid, packId, todayDate);
                    int dailyCount = stats[0];
                    int totalCount = stats[1];

                    if (enforceDailyLimit && dailyCount >= Math.max(0, dailyLimit)) {
                        conn.rollback();
                        return PurchaseAttemptStatus.DAILY_LIMIT;
                    }
                    if (totalLimit > 0 && totalCount >= totalLimit) {
                        conn.rollback();
                        return PurchaseAttemptStatus.TOTAL_LIMIT;
                    }

                    String upsertSql = """
                        INSERT INTO pack_purchases (uuid, pack_id, purchase_date, count)
                        VALUES (?, ?, ?, 1)
                        ON CONFLICT(uuid, pack_id, purchase_date) DO UPDATE SET
                            count = count + 1
                    """;
                    try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
                        ps.setString(1, uuid.toString());
                        ps.setString(2, packId);
                        ps.setString(3, todayDate);
                        ps.executeUpdate();
                    }
                    conn.commit();
                    return PurchaseAttemptStatus.RESERVED;
                } catch (SQLException e) {
                    try {
                        conn.rollback();
                    } catch (SQLException rollbackEx) {
                        e.addSuppressed(rollbackEx);
                    }
                    throw e;
                } finally {
                    try {
                        conn.setAutoCommit(previousAutoCommit);
                    } catch (SQLException ignored) {
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to reserve pack purchase: " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    public CompletableFuture<Void> rollbackPackPurchase(UUID uuid, String packId, String todayDate) {
        return runDbAsync(() -> {
            String updateSql = """
                UPDATE pack_purchases
                SET count = count - 1
                WHERE uuid = ? AND pack_id = ? AND purchase_date = ?
            """;
            String deleteSql = """
                DELETE FROM pack_purchases
                WHERE uuid = ? AND pack_id = ? AND purchase_date = ? AND count <= 0
            """;
            try {
                Connection conn = getConnection();
                boolean previousAutoCommit = conn.getAutoCommit();
                conn.setAutoCommit(false);
                try {
                    try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                        ps.setString(1, uuid.toString());
                        ps.setString(2, packId);
                        ps.setString(3, todayDate);
                        ps.executeUpdate();
                    }
                    try (PreparedStatement ps = conn.prepareStatement(deleteSql)) {
                        ps.setString(1, uuid.toString());
                        ps.setString(2, packId);
                        ps.setString(3, todayDate);
                        ps.executeUpdate();
                    }
                    conn.commit();
                } catch (SQLException e) {
                    try {
                        conn.rollback();
                    } catch (SQLException rollbackEx) {
                        e.addSuppressed(rollbackEx);
                    }
                    throw e;
                } finally {
                    try {
                        conn.setAutoCommit(previousAutoCommit);
                    } catch (SQLException ignored) {
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to rollback pack purchase: " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    public CompletableFuture<Void> recordPackPurchase(UUID uuid, String packId, String todayDate) {
        return runDbAsync(() -> {
            String sql = """
                INSERT INTO pack_purchases (uuid, pack_id, purchase_date, count)
                VALUES (?, ?, ?, 1)
                ON CONFLICT(uuid, pack_id, purchase_date) DO UPDATE SET
                    count = count + 1
            """;
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, packId);
                ps.setString(3, todayDate);
                ps.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to record pack purchase: " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    private int[] queryPackPurchaseStats(Connection conn, UUID uuid, String packId, String todayDate) throws SQLException {
        int daily = 0;
        int total = 0;
        String sql = "SELECT purchase_date, count FROM pack_purchases WHERE uuid = ? AND pack_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, packId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int c = rs.getInt("count");
                    total += c;
                    if (todayDate.equals(rs.getString("purchase_date"))) {
                        daily += c;
                    }
                }
            }
        }
        return new int[]{daily, total};
    }

    /**
     * 查詢玩家的抽獎動畫模式偏好；若未設定則回傳 {@link Optional#empty()}（表示跟隨全域預設）。
     */
    public CompletableFuture<Optional<DrawAnimationMode>> getPlayerDrawAnimationMode(UUID uuid) {
        return supplyDbAsync(() -> {
            String sql = "SELECT draw_animation_mode FROM player_settings WHERE uuid = ?";
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return Optional.ofNullable(DrawAnimationMode.fromNullable(rs.getString("draw_animation_mode")));
                    }
                }
                return Optional.empty();
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to query player draw animation mode: " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    /**
     * 更新或重設玩家的抽獎動畫模式偏好；傳入 {@code null} 代表恢復跟隨全域預設。
     */
    public CompletableFuture<Void> setPlayerDrawAnimationMode(UUID uuid, DrawAnimationMode mode) {
        return runDbAsync(() -> {
            if (mode == null) {
                String sql = "DELETE FROM player_settings WHERE uuid = ?";
                try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                    ps.setString(1, uuid.toString());
                    ps.executeUpdate();
                } catch (SQLException e) {
                    plugin.getLogger().severe("Failed to reset player draw animation mode: " + e.getMessage());
                    throw new CompletionException(e);
                }
                return;
            }
            String sql = """
                INSERT INTO player_settings (uuid, draw_animation_mode)
                VALUES (?, ?)
                ON CONFLICT(uuid) DO UPDATE SET
                    draw_animation_mode = excluded.draw_animation_mode
            """;
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, mode.name());
                ps.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to save player draw animation mode: " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    /**
     * 原子化增減玩家的系統補簽卡額度，並回傳更新後的系統額度（下限為 0）。
     */
    public CompletableFuture<Integer> adjustMakeupCards(UUID uuid, String playerName, int delta) {
        return supplyDbAsync(() -> {
            String safeName = (playerName != null && !playerName.isBlank()) ? playerName : uuid.toString();
            String upsertSql = """
                INSERT INTO player_checkin (uuid, player_name, streak, total_days, last_checkin_epoch, makeup_cards)
                VALUES (?, ?, 0, 0, 0, MAX(0, ?))
                ON CONFLICT(uuid) DO UPDATE SET
                    player_name = excluded.player_name,
                    makeup_cards = MAX(0, player_checkin.makeup_cards + ?)
            """;
            String selectSql = "SELECT makeup_cards FROM player_checkin WHERE uuid = ?";
            try {
                Connection conn = getConnection();
                try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, safeName);
                    ps.setInt(3, delta);
                    ps.setInt(4, delta);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement(selectSql)) {
                    ps.setString(1, uuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        return rs.next() ? Math.max(0, rs.getInt("makeup_cards")) : 0;
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to adjust makeup cards for " + uuid + ": " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    /**
     * 直接設定玩家的系統補簽卡額度（下限為 0）。
     */
    public CompletableFuture<Integer> setMakeupCards(UUID uuid, String playerName, int amount) {
        int clamped = Math.max(0, amount);
        return supplyDbAsync(() -> {
            String safeName = (playerName != null && !playerName.isBlank()) ? playerName : uuid.toString();
            String sql = """
                INSERT INTO player_checkin (uuid, player_name, streak, total_days, last_checkin_epoch, makeup_cards)
                VALUES (?, ?, 0, 0, 0, ?)
                ON CONFLICT(uuid) DO UPDATE SET
                    player_name = excluded.player_name,
                    makeup_cards = excluded.makeup_cards
            """;
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, safeName);
                ps.setInt(3, clamped);
                ps.executeUpdate();
                return clamped;
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to set makeup cards for " + uuid + ": " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    /**
     * 記錄玩家的每日簽到或補簽歷史（若日期已存在則忽略，避免覆寫）。
     */
    public CompletableFuture<Boolean> recordCheckInHistory(UUID uuid, LocalDate date, boolean isMakeup) {
        return supplyDbAsync(() -> {
            String sql = """
                INSERT OR IGNORE INTO player_checkin_history (uuid, check_date, is_makeup, created_at)
                VALUES (?, ?, ?, ?)
            """;
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, date.toString());
                ps.setInt(3, isMakeup ? 1 : 0);
                ps.setLong(4, System.currentTimeMillis());
                return ps.executeUpdate() > 0;
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to record check-in history for " + uuid + ": " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    /**
     * 刪除指定日期的簽到歷史（用於交易失敗回滾）。
     */
    public CompletableFuture<Void> deleteCheckInHistoryDate(UUID uuid, LocalDate date) {
        return runDbAsync(() -> {
            String sql = "DELETE FROM player_checkin_history WHERE uuid = ? AND check_date = ?";
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, date.toString());
                ps.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to delete check-in history for " + uuid + ": " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    /**
     * 載入玩家所有已簽到／補簽日期（key = LocalDate, value = true 表示為補簽、false 表示正常簽到）。
     */
    public CompletableFuture<Map<LocalDate, Boolean>> loadCheckInHistory(UUID uuid) {
        return supplyDbAsync(() -> {
            String sql = "SELECT check_date, is_makeup FROM player_checkin_history WHERE uuid = ? ORDER BY check_date ASC";
            Map<LocalDate, Boolean> result = new LinkedHashMap<>();
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        try {
                            LocalDate d = LocalDate.parse(rs.getString("check_date"));
                            result.put(d, rs.getInt("is_makeup") != 0);
                        } catch (Exception ignored) {
                        }
                    }
                }
                return result;
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to load check-in history for " + uuid + ": " + e.getMessage());
                throw new CompletionException(e);
            }
        });
    }

    public void close() {
        closed = true;
        dbExecutor.shutdown();
        try {
            if (!dbExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                dbExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            dbExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        } finally {
            connectionClosed = true;
            if (connection != null) {
                try {
                    connection.close();
                } catch (SQLException ignored) {
                }
                connection = null;
            }
        }
    }
}
