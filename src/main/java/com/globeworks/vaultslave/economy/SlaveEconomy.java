package com.globeworks.vaultslave.economy;

import com.globeworks.vaultslave.rpc.RpcClient;
import com.globeworks.vaultslave.storage.SlaveDatabase;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import net.milkbowl.vault.economy.EconomyResponse.ResponseType;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.logging.Level;

public final class SlaveEconomy implements Economy {
    private final Plugin plugin;
    private final SlaveDatabase db;
    private final RpcClient rpc;
    private final TtlBalanceCache cache;
    private final DecimalFormat format;

    public SlaveEconomy(Plugin plugin, SlaveDatabase db, RpcClient rpc, TtlBalanceCache cache) {
        this.plugin = plugin;
        this.db = db;
        this.rpc = rpc;
        this.cache = cache;
        DecimalFormatSymbols sym = new DecimalFormatSymbols(Locale.US);
        this.format = new DecimalFormat("#,##0.00", sym);
    }

    @Override public boolean isEnabled() { return true; }
    @Override public String getName() {
        return plugin.getConfig().getString("economy.name", "Vault2Slave");
    }
    @Override public boolean hasBankSupport() { return false; }
    @Override public int fractionalDigits() { return 2; }

    @Override
    public String format(double amount) {
        String num = format.format(amount);
        String symbol = plugin.getConfig().getString("currency.symbol", "$");
        String position = plugin.getConfig().getString("currency.position", "suffix");
        boolean space = plugin.getConfig().getBoolean("currency.space", true);
        String sep = space ? " " : "";
        if ("prefix".equalsIgnoreCase(position)) return symbol + sep + num;
        return num + sep + symbol;
    }

    @Override public String currencyNamePlural() {
        return plugin.getConfig().getString("currency.plural", "dollars");
    }
    @Override public String currencyNameSingular() {
        return plugin.getConfig().getString("currency.singular", "dollar");
    }

    @Override public boolean hasAccount(String playerName) {
        OfflinePlayer p = Bukkit.getOfflinePlayer(playerName);
        return hasAccount(p);
    }
    @Override public boolean hasAccount(OfflinePlayer player) {
        if (player == null) return false;
        try { return db.hasAccount(player.getUniqueId()); }
        catch (Exception ex) { return false; }
    }
    @Override public boolean hasAccount(String playerName, String worldName) { return hasAccount(playerName); }
    @Override public boolean hasAccount(OfflinePlayer player, String worldName) { return hasAccount(player); }

    @Override public double getBalance(String playerName) {
        return getBalance(Bukkit.getOfflinePlayer(playerName));
    }
    @Override public double getBalance(OfflinePlayer player) {
        if (player == null) return 0.0;
        UUID uuid = player.getUniqueId();
        Double cached = cache.get(uuid, null);
        if (cached != null) return cached;
        try {
            double bal = db.getBalance(uuid);
            cache.put(uuid, null, bal);
            return bal;
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "getBalance failed: " + ex.getMessage(), ex);
            return 0.0;
        }
    }
    @Override public double getBalance(String playerName, String world) {
        return getBalance(Bukkit.getOfflinePlayer(playerName), world);
    }
    @Override public double getBalance(OfflinePlayer player, String world) {
        if (player == null) return 0.0;
        if (world == null || world.isEmpty()) return getBalance(player);
        UUID uuid = player.getUniqueId();
        Double cached = cache.get(uuid, world);
        if (cached != null) return cached;
        try {
            double bal = db.getWorldBalance(uuid, world);
            cache.put(uuid, world, bal);
            return bal;
        } catch (Exception ex) {
            return getBalance(player);
        }
    }

    @Override public boolean has(String playerName, double amount) { return getBalance(playerName) >= amount; }
    @Override public boolean has(OfflinePlayer player, double amount) { return getBalance(player) >= amount; }
    @Override public boolean has(String playerName, String worldName, double amount) { return getBalance(playerName, worldName) >= amount; }
    @Override public boolean has(OfflinePlayer player, String worldName, double amount) { return getBalance(player, worldName) >= amount; }

    @Override
    public EconomyResponse withdrawPlayer(String playerName, double amount) {
        return withdrawPlayer(Bukkit.getOfflinePlayer(playerName), amount);
    }
    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
        return mutate("WITHDRAW", player, null, amount);
    }
    @Override
    public EconomyResponse withdrawPlayer(String playerName, String world, double amount) {
        return withdrawPlayer(Bukkit.getOfflinePlayer(playerName), world, amount);
    }
    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, String world, double amount) {
        return mutate("WITHDRAW", player, world, amount);
    }

    @Override
    public EconomyResponse depositPlayer(String playerName, double amount) {
        return depositPlayer(Bukkit.getOfflinePlayer(playerName), amount);
    }
    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
        return mutate("DEPOSIT", player, null, amount);
    }
    @Override
    public EconomyResponse depositPlayer(String playerName, String world, double amount) {
        return depositPlayer(Bukkit.getOfflinePlayer(playerName), world, amount);
    }
    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, String world, double amount) {
        return mutate("DEPOSIT", player, world, amount);
    }

    private EconomyResponse mutate(String op, OfflinePlayer player, String world, double amount) {
        if (player == null) {
            return new EconomyResponse(0.0, 0.0, ResponseType.FAILURE, "Invalid player");
        }
        if (!Double.isFinite(amount) || amount < 0) {
            return new EconomyResponse(0.0, getBalance(player), ResponseType.FAILURE, "Invalid amount");
        }
        if ("WITHDRAW".equals(op) && amount == 0) {
            return new EconomyResponse(0.0, getBalance(player), ResponseType.SUCCESS, "");
        }
        RpcClient.Result result = rpc.execute(op, player.getUniqueId(), world, amount);
        cache.invalidate(player.getUniqueId());
        if (!result.success) {
            String err = mapError(result.error);
            return new EconomyResponse(0.0, getBalance(player, world), ResponseType.FAILURE, err);
        }
        cache.put(player.getUniqueId(), world, result.balance);
        return new EconomyResponse(amount, result.balance, ResponseType.SUCCESS, "");
    }

    private String mapError(String raw) {
        if (raw == null) return "failed";
        if ("EARTH_OFFLINE".equals(raw)) {
            return strip(plugin.getConfig().getString("messages.earth_offline", "Earth offline"));
        }
        if ("TIMEOUT".equals(raw)) {
            return strip(plugin.getConfig().getString("messages.write_timeout", "Write timed out"));
        }
        return raw;
    }

    private static String strip(String s) {
        if (s == null) return "";
        return s.replaceAll("&[0-9a-fk-or]", "");
    }

    @Override public boolean createPlayerAccount(String playerName) {
        return createPlayerAccount(Bukkit.getOfflinePlayer(playerName));
    }
    @Override public boolean createPlayerAccount(OfflinePlayer player) {
        if (player == null) return false;
        try {
            if (db.hasAccount(player.getUniqueId())) return true;
        } catch (Exception ignored) {}
        RpcClient.Result r = rpc.execute("CREATE_ACCOUNT", player.getUniqueId(), null, 0.0);
        cache.invalidate(player.getUniqueId());
        return r.success;
    }
    @Override public boolean createPlayerAccount(String playerName, String worldName) {
        return createPlayerAccount(playerName);
    }
    @Override public boolean createPlayerAccount(OfflinePlayer player, String worldName) {
        return createPlayerAccount(player);
    }

    // ---- banks unsupported on slave ----
    @Override public EconomyResponse createBank(String name, String player) {
        return new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, "Banks disabled on lobby");
    }
    @Override public EconomyResponse createBank(String name, OfflinePlayer player) {
        return new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, "Banks disabled on lobby");
    }
    @Override public EconomyResponse deleteBank(String name) {
        return new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, "Banks disabled on lobby");
    }
    @Override public EconomyResponse bankBalance(String name) {
        return new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, "Banks disabled on lobby");
    }
    @Override public EconomyResponse bankHas(String name, double amount) {
        return new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, "Banks disabled on lobby");
    }
    @Override public EconomyResponse bankWithdraw(String name, double amount) {
        return new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, "Banks disabled on lobby");
    }
    @Override public EconomyResponse bankDeposit(String name, double amount) {
        return new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, "Banks disabled on lobby");
    }
    @Override public EconomyResponse isBankOwner(String name, String playerName) {
        return new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, "Banks disabled on lobby");
    }
    @Override public EconomyResponse isBankOwner(String name, OfflinePlayer player) {
        return new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, "Banks disabled on lobby");
    }
    @Override public EconomyResponse isBankMember(String name, String playerName) {
        return new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, "Banks disabled on lobby");
    }
    @Override public EconomyResponse isBankMember(String name, OfflinePlayer player) {
        return new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, "Banks disabled on lobby");
    }
    @Override public List<String> getBanks() { return Collections.emptyList(); }
}
