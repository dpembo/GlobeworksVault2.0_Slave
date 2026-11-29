package com.globeworks.vaultslave.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.Plugin;

import java.math.BigDecimal;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class SlaveDatabase {
    private final HikariDataSource dataSource;

    public SlaveDatabase(Plugin plugin) {
        FileConfiguration cfg = plugin.getConfig();
        String host = cfg.getString("storage.mysql.host", "localhost");
        int port = cfg.getInt("storage.mysql.port", 3306);
        String dbName = cfg.getString("storage.mysql.database", "vault");
        String params = cfg.getString("storage.mysql.params", "useSSL=false&serverTimezone=UTC");
        String user = cfg.getString("storage.mysql.user", cfg.getString("storage.mysql.username", "root"));
        String pass = cfg.getString("storage.mysql.password", "");
        String jdbcUrl = "jdbc:mysql://" + host + ":" + port + "/" + dbName
                + (params != null && !params.isEmpty() ? ("?" + params) : "");

        HikariConfig hc = new HikariConfig();
        hc.setJdbcUrl(jdbcUrl);
        hc.setUsername(user);
        hc.setPassword(pass);
        hc.setMaximumPoolSize(cfg.getInt("storage.mysql.pool.max", cfg.getInt("storage.mysql.pool_size", 5)));
        hc.setMinimumIdle(cfg.getInt("storage.mysql.pool.min_idle", 1));
        // Prefer nested pool.* keys; also accept flat connection_timeout / idle_timeout / max_lifetime (ms).
        hc.setConnectionTimeout(cfg.getLong("storage.mysql.pool.connection_timeout_ms",
                cfg.getLong("storage.mysql.connection_timeout", 10000L)));
        hc.setIdleTimeout(cfg.getLong("storage.mysql.pool.idle_timeout_ms",
                cfg.getLong("storage.mysql.idle_timeout", 600000L)));
        hc.setMaxLifetime(cfg.getLong("storage.mysql.pool.max_lifetime_ms",
                cfg.getLong("storage.mysql.max_lifetime", 1800000L)));
        this.dataSource = new HikariDataSource(hc);
    }

    public void ensureSchema() throws SQLException {
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS vault_balances (" +
                    "uuid CHAR(36) NOT NULL PRIMARY KEY," +
                    "balance DECIMAL(19,4) NOT NULL DEFAULT 0)");
            st.execute("CREATE TABLE IF NOT EXISTS vault_world_balances (" +
                    "world_name VARCHAR(64) NOT NULL," +
                    "uuid CHAR(36) NOT NULL," +
                    "balance DECIMAL(19,4) NOT NULL DEFAULT 0," +
                    "PRIMARY KEY (world_name, uuid))");
            st.execute("CREATE TABLE IF NOT EXISTS vault_rpc_queue (" +
                    "id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY," +
                    "request_id VARCHAR(64) NOT NULL UNIQUE," +
                    "op VARCHAR(32) NOT NULL," +
                    "player_uuid CHAR(36) NOT NULL," +
                    "world_name VARCHAR(64) NULL," +
                    "amount DECIMAL(19,4) NOT NULL DEFAULT 0," +
                    "status VARCHAR(16) NOT NULL DEFAULT 'PENDING'," +
                    "source_server VARCHAR(64) NULL," +
                    "error_message VARCHAR(255) NULL," +
                    "result_balance DECIMAL(19,4) NULL," +
                    "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP," +
                    "updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP," +
                    "INDEX idx_vrpc_status_id (status, id)" +
                    ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
            st.execute("CREATE TABLE IF NOT EXISTS vault_rpc_heartbeat (" +
                    "server_role VARCHAR(32) NOT NULL PRIMARY KEY," +
                    "server_name VARCHAR(64) NULL," +
                    "updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP" +
                    ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        }
    }

    public double getBalance(UUID uuid) throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT balance FROM vault_balances WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return 0.0;
                BigDecimal bd = rs.getBigDecimal(1);
                return bd == null ? 0.0 : bd.doubleValue();
            }
        }
    }

    public double getWorldBalance(UUID uuid, String worldName) throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT balance FROM vault_world_balances WHERE world_name = ? AND uuid = ?")) {
            ps.setString(1, worldName);
            ps.setString(2, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return 0.0;
                BigDecimal bd = rs.getBigDecimal(1);
                return bd == null ? 0.0 : bd.doubleValue();
            }
        }
    }

    public boolean hasAccount(UUID uuid) throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT 1 FROM vault_balances WHERE uuid = ? LIMIT 1")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public List<TopEntry> loadTop(int limit) throws SQLException {
        List<TopEntry> out = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT uuid, balance FROM vault_balances ORDER BY balance DESC LIMIT ?")) {
            ps.setInt(1, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        out.add(new TopEntry(UUID.fromString(rs.getString(1)), rs.getBigDecimal(2).doubleValue()));
                    } catch (IllegalArgumentException ignored) {}
                }
            }
        }
        return out;
    }

    public boolean isPrimaryAlive(long staleMs) throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT updated_at FROM vault_rpc_heartbeat WHERE server_role = 'PRIMARY'")) {
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return false;
                Timestamp ts = rs.getTimestamp(1);
                if (ts == null) return false;
                return (System.currentTimeMillis() - ts.getTime()) <= staleMs;
            }
        }
    }

    public void enqueueRpc(String requestId, String op, UUID player, String world, double amount, String sourceServer)
            throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO vault_rpc_queue (request_id, op, player_uuid, world_name, amount, status, source_server) " +
                             "VALUES (?, ?, ?, ?, ?, 'PENDING', ?)")) {
            ps.setString(1, requestId);
            ps.setString(2, op);
            ps.setString(3, player.toString());
            if (world == null || world.isEmpty()) ps.setNull(4, Types.VARCHAR);
            else ps.setString(4, world);
            ps.setBigDecimal(5, BigDecimal.valueOf(amount));
            ps.setString(6, sourceServer);
            ps.executeUpdate();
        }
    }

    public RpcStatus getRpcStatus(String requestId) throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT status, result_balance, error_message FROM vault_rpc_queue WHERE request_id = ?")) {
            ps.setString(1, requestId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                RpcStatus s = new RpcStatus();
                s.status = rs.getString(1);
                BigDecimal bal = rs.getBigDecimal(2);
                s.resultBalance = bal == null ? null : bal.doubleValue();
                s.errorMessage = rs.getString(3);
                return s;
            }
        }
    }

    public boolean cancelIfPending(String requestId) throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE vault_rpc_queue SET status = 'CANCELLED' WHERE request_id = ? AND status = 'PENDING'")) {
            ps.setString(1, requestId);
            return ps.executeUpdate() == 1;
        }
    }

    public void close() {
        try { if (dataSource != null) dataSource.close(); } catch (Exception ignored) {}
    }

    public static final class TopEntry {
        public final UUID uuid;
        public final double balance;
        public TopEntry(UUID uuid, double balance) {
            this.uuid = uuid;
            this.balance = balance;
        }
    }

    public static final class RpcStatus {
        public String status;
        public Double resultBalance;
        public String errorMessage;
    }
}
