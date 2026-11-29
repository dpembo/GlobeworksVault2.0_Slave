package com.globeworks.vaultslave.economy;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class TtlBalanceCache {
    private final long ttlMs;
    private final Map<String, Entry> map = new ConcurrentHashMap<>();

    public TtlBalanceCache(long ttlMs) {
        this.ttlMs = Math.max(0L, ttlMs);
    }

    public Double get(UUID uuid, String worldOrNull) {
        if (ttlMs <= 0) return null;
        Entry e = map.get(key(uuid, worldOrNull));
        if (e == null) return null;
        if (System.currentTimeMillis() - e.at > ttlMs) {
            map.remove(key(uuid, worldOrNull), e);
            return null;
        }
        return e.value;
    }

    public void put(UUID uuid, String worldOrNull, double value) {
        if (ttlMs <= 0) return;
        map.put(key(uuid, worldOrNull), new Entry(value, System.currentTimeMillis()));
    }

    public void invalidate(UUID uuid) {
        String prefix = uuid.toString();
        map.keySet().removeIf(k -> k.equals(prefix) || k.startsWith(prefix + "|"));
    }

    public void clear() {
        map.clear();
    }

    private static String key(UUID uuid, String worldOrNull) {
        if (worldOrNull == null || worldOrNull.isEmpty()) return uuid.toString();
        return uuid + "|" + worldOrNull.toLowerCase();
    }

    private static final class Entry {
        final double value;
        final long at;
        Entry(double value, long at) { this.value = value; this.at = at; }
    }
}
