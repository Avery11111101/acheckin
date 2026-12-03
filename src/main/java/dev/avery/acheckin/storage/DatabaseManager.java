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

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ignored) {
            }
        }
    }
}
