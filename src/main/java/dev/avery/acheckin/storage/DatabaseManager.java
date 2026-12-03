package dev.avery.acheckin.storage;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class DatabaseManager {
    private final JavaPlugin plugin;
    private final String jdbcUrl;
    private Connection connection;

    public DatabaseManager(JavaPlugin plugin) {
        this.plugin = plugin;
        File dbFile = new File(plugin.getDataFolder(), "acheckin.db");
        this.jdbcUrl = "jdbc:sqlite:" + dbFile.getAbsolutePath();
    }

    public synchronized void init() throws SQLException {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }
        connection = DriverManager.getConnection(jdbcUrl);
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS player_checkin (
                    uuid TEXT PRIMARY KEY,
                    player_name TEXT NOT NULL,
                    streak INTEGER NOT NULL DEFAULT 0,
                    total_days INTEGER NOT NULL DEFAULT 0,
                    last_checkin_epoch BIGINT NOT NULL DEFAULT 0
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
        }
    }

    private synchronized Connection getConnection() throws SQLException {
        if (connection == null || connection.isClosed()) {
            connection = DriverManager.getConnection(jdbcUrl);
        }
        return connection;
    }

    public CompletableFuture<PlayerCheckInData> loadPlayer(UUID uuid, String playerName) {
        return CompletableFuture.supplyAsync(() -> {
            String sql = "SELECT player_name, streak, total_days, last_checkin_epoch FROM player_checkin WHERE uuid = ?";
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return new PlayerCheckInData(
                                uuid,
                                playerName != null ? playerName : rs.getString("player_name"),
                                rs.getInt("streak"),
                                rs.getInt("total_days"),
                                rs.getLong("last_checkin_epoch")
                        );
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to load player check-in data: " + e.getMessage());
            }
            return PlayerCheckInData.empty(uuid, playerName != null ? playerName : uuid.toString());
        });
    }

    public CompletableFuture<Void> savePlayer(PlayerCheckInData data) {
        return CompletableFuture.runAsync(() -> {
            String sql = """
                INSERT INTO player_checkin (uuid, player_name, streak, total_days, last_checkin_epoch)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(uuid) DO UPDATE SET
                    player_name = excluded.player_name,
                    streak = excluded.streak,
                    total_days = excluded.total_days,
                    last_checkin_epoch = excluded.last_checkin_epoch
            """;
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, data.uuid().toString());
                ps.setString(2, data.playerName());
                ps.setInt(3, data.streak());
                ps.setInt(4, data.totalDays());
                ps.setLong(5, data.lastCheckInEpoch());
                ps.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to save player check-in data: " + e.getMessage());
            }
        });
    }

    public CompletableFuture<Void> resetPlayer(UUID uuid) {
        return CompletableFuture.runAsync(() -> {
            String sql = "DELETE FROM player_checkin WHERE uuid = ?";
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to reset player check-in data: " + e.getMessage());
            }
        });
    }

    public CompletableFuture<Boolean> hasClaimedHoliday(UUID uuid, String holidayId, String cycleKey) {
        return CompletableFuture.supplyAsync(() -> {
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
                return false;
            }
        });
    }

    public CompletableFuture<Void> recordHolidayClaim(UUID uuid, String holidayId, String cycleKey) {
        return CompletableFuture.runAsync(() -> {
            String sql = """
                INSERT OR IGNORE INTO holiday_claims (uuid, holiday_id, cycle_key, claimed_at)
                VALUES (?, ?, ?, ?)
            """;
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, holidayId);
                ps.setString(3, cycleKey);
                ps.setLong(4, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to record holiday claim: " + e.getMessage());
            }
        });
    }

    /**
     * 查詢玩家對指定禮包的購買次數：{今日購買次數, 歷史總購買次數}。
     */
    public CompletableFuture<int[]> getPackPurchaseStats(UUID uuid, String packId, String todayDate) {
        return CompletableFuture.supplyAsync(() -> {
            int daily = 0;
            int total = 0;
            String sql = "SELECT purchase_date, count FROM pack_purchases WHERE uuid = ? AND pack_id = ?";
            try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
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
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to query pack purchase stats: " + e.getMessage());
            }
            return new int[]{daily, total};
        });
    }

    public CompletableFuture<Void> recordPackPurchase(UUID uuid, String packId, String todayDate) {
        return CompletableFuture.runAsync(() -> {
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
            }
        });
    }

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ignored) {
            }
        }
    }
}
