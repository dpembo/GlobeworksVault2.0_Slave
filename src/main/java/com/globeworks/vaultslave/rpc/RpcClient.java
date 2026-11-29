package com.globeworks.vaultslave.rpc;

import com.globeworks.vaultslave.storage.SlaveDatabase;
import org.bukkit.plugin.Plugin;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

public final class RpcClient {
    private final Plugin plugin;
    private final SlaveDatabase db;

    public RpcClient(Plugin plugin, SlaveDatabase db) {
        this.plugin = plugin;
        this.db = db;
    }

    public Result execute(String op, UUID player, String world, double amount) {
        long staleMs = plugin.getConfig().getLong("rpc.heartbeat_stale_ms", 15000L);
        try {
            if (!db.isPrimaryAlive(staleMs)) {
                return Result.fail("EARTH_OFFLINE");
            }
        } catch (Exception ex) {
            return Result.fail("EARTH_OFFLINE");
        }

        String requestId = UUID.randomUUID().toString().replace("-", "");
        String source = plugin.getConfig().getString("server_name", "lobby");
        try {
            db.enqueueRpc(requestId, op, player, world, amount, source);
        } catch (Exception ex) {
            return Result.fail(ex.getMessage() == null ? "enqueue failed" : ex.getMessage());
        }

        long timeoutMs = plugin.getConfig().getLong("rpc.timeout_ms", 120000L);
        long pollMs = Math.max(50L, plugin.getConfig().getLong("rpc.poll_ms", 250L));
        long deadline = System.currentTimeMillis() + timeoutMs;

        while (System.currentTimeMillis() < deadline) {
            try {
                SlaveDatabase.RpcStatus status = db.getRpcStatus(requestId);
                if (status != null) {
                    String s = status.status == null ? "" : status.status.toUpperCase();
                    if ("DONE".equals(s)) {
                        return Result.ok(status.resultBalance == null ? 0.0 : status.resultBalance);
                    }
                    if ("FAILED".equals(s) || "CANCELLED".equals(s)) {
                        return Result.fail(status.errorMessage == null ? s : status.errorMessage);
                    }
                }
            } catch (Exception ex) {
                return Result.fail(ex.getMessage() == null ? "poll failed" : ex.getMessage());
            }
            try {
                TimeUnit.MILLISECONDS.sleep(pollMs);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                try { db.cancelIfPending(requestId); } catch (Exception ignored) {}
                return Result.fail("interrupted");
            }
        }

        try { db.cancelIfPending(requestId); } catch (Exception ignored) {}
        return Result.fail("TIMEOUT");
    }

    public static final class Result {
        public final boolean success;
        public final double balance;
        public final String error;

        private Result(boolean success, double balance, String error) {
            this.success = success;
            this.balance = balance;
            this.error = error;
        }

        public static Result ok(double balance) { return new Result(true, balance, null); }
        public static Result fail(String error) { return new Result(false, 0.0, error); }
    }
}
