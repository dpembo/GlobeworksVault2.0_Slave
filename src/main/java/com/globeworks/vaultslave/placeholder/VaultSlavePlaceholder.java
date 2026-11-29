package com.globeworks.vaultslave.placeholder;

import com.globeworks.vaultslave.Vault2SlavePlugin;
import com.globeworks.vaultslave.storage.SlaveDatabase;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Mirrors primary Vault placeholder identifiers as closely as possible on lobby.
 * Bank / loan / interest / tax are not synced to lobby → those resolve to 0.
 */
public final class VaultSlavePlaceholder extends PlaceholderExpansion {
    private final Vault2SlavePlugin plugin;
    private final Economy economy;
    private final SlaveDatabase db;
    private final String identifier;

    public VaultSlavePlaceholder(Vault2SlavePlugin plugin, Economy economy, SlaveDatabase db, String identifier) {
        this.plugin = plugin;
        this.economy = economy;
        this.db = db;
        this.identifier = identifier;
    }

    @Override public String getIdentifier() { return identifier; }
    @Override public String getAuthor() { return "Globeworks"; }
    @Override public String getVersion() { return plugin.getDescription().getVersion(); }
    @Override public boolean persist() { return true; }
    @Override public boolean canRegister() { return true; }

    private enum Style { RAW, FIXED, COMMAS, SHORT, FORMATTED, INT }

    private Style styleFromSuffix(String key, String base) {
        String suffix = key.substring(base.length());
        if (suffix.isEmpty()) return Style.FIXED;
        return switch (suffix) {
            case "_raw" -> Style.RAW;
            case "_int" -> Style.INT;
            case "_fixed" -> Style.FIXED;
            case "_commas" -> Style.COMMAS;
            case "_short" -> Style.SHORT;
            case "_formatted" -> Style.FORMATTED;
            default -> null;
        };
    }

    private double sanitize(double v) { return Double.isFinite(v) ? v : 0.0; }

    private String formatWithCommas(double value) {
        DecimalFormatSymbols sym = DecimalFormatSymbols.getInstance(Locale.US);
        sym.setGroupingSeparator(',');
        sym.setDecimalSeparator('.');
        DecimalFormat df = new DecimalFormat("#,###.##", sym);
        df.setGroupingUsed(true);
        return df.format(value);
    }

    private String formatShort(double amount) {
        boolean negative = amount < 0;
        double v = Math.abs(sanitize(amount));
        String[] suffixes = {"", "k", "m", "b", "t"};
        int idx = 0;
        while (v >= 1000.0 && idx < suffixes.length - 1) {
            v /= 1000.0;
            idx++;
        }
        String num;
        if (idx == 0) num = formatWithCommas(v);
        else num = String.format(Locale.US, "%.1f", v);
        if (num.endsWith(".0")) num = num.substring(0, num.length() - 2);
        String out = num + suffixes[idx];
        String symbol = plugin.getConfig().getString("currency.symbol", "$");
        String position = plugin.getConfig().getString("currency.position", "suffix");
        boolean space = plugin.getConfig().getBoolean("currency.space", true);
        String sep = space ? " " : "";
        String body = (negative ? "-" : "") + out;
        if ("prefix".equalsIgnoreCase(position)) return symbol + sep + body;
        return body + sep + symbol;
    }

    private String formatMoney(double amount, Style style) {
        double a = sanitize(amount);
        return switch (style) {
            case RAW -> String.valueOf(a);
            case FIXED -> String.format(Locale.ROOT, "%.2f", a);
            case COMMAS -> formatWithCommas(a);
            case SHORT -> formatShort(a);
            case FORMATTED -> economy.format(a);
            case INT -> String.valueOf(Math.round(a));
        };
    }

    private double bal(OfflinePlayer player) {
        return sanitize(economy.getBalance(player));
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (params == null) return "";
        String key = params.toLowerCase(Locale.ROOT);

        if (key.startsWith("top_")) return handleTopParam(key);
        if ("top".equals(key)) return buildTop(10);

        if ("currency_symbol".equals(key)) {
            String raw = plugin.getConfig().getString("currency.symbol", "");
            return ChatColor.translateAlternateColorCodes('&', raw == null ? "" : raw);
        }

        // Lobby has no bank/loan services — keep placeholders valid but zeroed.
        if (key.startsWith("loan_")) return resolveLoanZero(key);
        for (String prefix : new String[]{"interest", "tax", "bank"}) {
            if (key.equals(prefix) || key.startsWith(prefix + "_")) {
                Style s = styleFromSuffix(key, prefix);
                if (s == null) return "";
                return formatMoney(0.0, s);
            }
        }

        String netPrefix = "net";
        if (key.equals(netPrefix) || key.startsWith(netPrefix + "_")) {
            if (player == null) return "";
            Style style = styleFromSuffix(key, netPrefix);
            if (style == null) return "";
            // wallet only on lobby (bank/loan not available)
            return formatMoney(bal(player), style);
        }

        String walletPrefix = "wallet";
        if (key.equals(walletPrefix) || key.startsWith(walletPrefix + "_")) {
            if (player == null) return "";
            Style style = styleFromSuffix(key, walletPrefix);
            if (style == null) return "";
            return formatMoney(bal(player), style);
        }

        if (player == null) return "";
        switch (key) {
            case "balance":
            case "eco_balance":
            case "eco_balance_fixed":
                return String.format(Locale.ROOT, "%.2f", bal(player));
            case "balance_formatted":
            case "eco_balance_formatted":
                return economy.format(bal(player));
            case "eco_balance_commas":
                return formatWithCommas(bal(player));
            case "eco_balance_short":
                return formatShort(bal(player));
            default:
                if (key.startsWith("balance_formatted_")) {
                    String name = key.substring("balance_formatted_".length());
                    OfflinePlayer other = Bukkit.getOfflinePlayer(name);
                    return economy.format(bal(other));
                }
                if (key.startsWith("balance_")) {
                    String name = key.substring("balance_".length());
                    OfflinePlayer other = Bukkit.getOfflinePlayer(name);
                    return String.format(Locale.ROOT, "%.2f", bal(other));
                }
                if (key.startsWith("ecobalance") && key.endsWith("dp")) {
                    String middle = key.substring("ecobalance".length(), key.length() - 2);
                    try {
                        int dp = Integer.parseInt(middle);
                        if (dp < 0) dp = 0;
                        if (dp > 8) dp = 8;
                        return String.format(Locale.ROOT, "%." + dp + "f", bal(player));
                    } catch (NumberFormatException ignored) {
                        return "";
                    }
                }
                return "";
        }
    }

    private String resolveLoanZero(String key) {
        String rest = key.substring("loan_".length());
        if (rest.equals("installments_left") || rest.equals("installments_left_formatted")) {
            return "0";
        }
        for (String base : new String[]{"total", "remainder", "installment_amount", "interest"}) {
            if (rest.equals(base) || rest.startsWith(base + "_")) {
                Style style = styleFromSuffix("loan_" + rest, "loan_" + base);
                if (style == null) return "";
                return formatMoney(0.0, style);
            }
        }
        return "";
    }

    private String handleTopParam(String key) {
        String rest = key.substring("top_".length());
        if (rest.isEmpty()) return "";
        try {
            List<SlaveDatabase.TopEntry> entries = db.loadTop(100);
            if (rest.startsWith("name_")) {
                Integer rank = parseRank(rest.substring("name_".length()));
                if (rank == null || rank > entries.size()) return "";
                return resolveName(entries.get(rank - 1).uuid);
            }
            if (rest.startsWith("amount_")) {
                Integer rank = parseRank(rest.substring("amount_".length()));
                if (rank == null || rank > entries.size()) return "";
                return economy.format(entries.get(rank - 1).balance);
            }
            if (rest.startsWith("uuid_")) {
                Integer rank = parseRank(rest.substring("uuid_".length()));
                if (rank == null || rank > entries.size()) return "";
                return entries.get(rank - 1).uuid.toString();
            }
            Integer rank = parseRank(rest);
            if (rank == null || rank > entries.size()) return "";
            SlaveDatabase.TopEntry e = entries.get(rank - 1);
            return rank + ". " + resolveName(e.uuid) + ": " + economy.format(e.balance);
        } catch (Exception ex) {
            return "";
        }
    }

    private String buildTop(int limit) {
        try {
            List<SlaveDatabase.TopEntry> entries = db.loadTop(limit);
            if (entries.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < entries.size(); i++) {
                SlaveDatabase.TopEntry e = entries.get(i);
                if (i > 0) sb.append('\n');
                sb.append(i + 1).append(". ").append(resolveName(e.uuid))
                        .append(": ").append(economy.format(e.balance));
            }
            return sb.toString();
        } catch (Exception ex) {
            return "";
        }
    }

    private Integer parseRank(String s) {
        try {
            int n = Integer.parseInt(s);
            return n <= 0 ? null : n;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String resolveName(UUID uuid) {
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return (name == null || name.isBlank()) ? "Player" : name;
    }
}
