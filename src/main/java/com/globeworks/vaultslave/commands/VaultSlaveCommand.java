package com.globeworks.vaultslave.commands;

import com.globeworks.vaultslave.storage.SlaveDatabase;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;

import java.util.List;

public final class VaultSlaveCommand implements CommandExecutor {
    private final Plugin plugin;
    private final Economy economy;
    private final SlaveDatabase db;

    public VaultSlaveCommand(Plugin plugin, Economy economy, SlaveDatabase db) {
        this.plugin = plugin;
        this.economy = economy;
        this.db = db;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(prefixed(cfg("messages.help_header", "&7(lobby read-only)")));
            sender.sendMessage(color(cfg("messages.help_line_balance", "&7  /balance")));
            sender.sendMessage(color(cfg("messages.help_line_top", "&7  /vault top [page]")));
            sender.sendMessage(color(cfg("messages.help_line_balance_cmd", "&7  /vault balance [player]")));
            sender.sendMessage(color(cfg("messages.help_writes", "&cWrites (pay/bank/loan/eco/notes) run on earth only.")));
            return true;
        }
        String sub = args[0].toLowerCase();
        if ("balance".equals(sub) || "bal".equals(sub)) {
            String[] rest = new String[Math.max(0, args.length - 1)];
            System.arraycopy(args, 1, rest, 0, rest.length);
            return new BalanceCommand(plugin, economy).onCommand(sender, command, label, rest);
        }
        if ("top".equals(sub)) {
            return handleTop(sender, args);
        }
        if ("pay".equals(sub) || "bank".equals(sub) || "loan".equals(sub) || "withdraw".equals(sub)
                || "eco".equals(sub) || "offlinepay".equals(sub) || "history".equals(sub)) {
            return new DisabledCommand(plugin, "/vault " + sub).onCommand(sender, command, label, args);
        }
        sender.sendMessage(prefixed(cfg("messages.unknown_subcommand", "&cUnknown subcommand. Use /vault top|balance")));
        return true;
    }

    private String cfg(String key, String fallback) {
        return plugin.getConfig().getString(key, fallback);
    }

    private boolean handleTop(CommandSender sender, String[] args) {
        if (!sender.hasPermission("vault.top") && !sender.hasPermission("vault.use") && !sender.isOp()) {
            sender.sendMessage(prefixed(plugin.getConfig().getString("messages.no_permission", "&cNo permission.")));
            return true;
        }
        int page = 1;
        if (args.length >= 2) {
            try { page = Math.max(1, Integer.parseInt(args[1])); } catch (NumberFormatException ignored) {}
        }
        int perPage = 10;
        try {
            List<SlaveDatabase.TopEntry> all = db.loadTop(100);
            if (all.isEmpty()) {
                sender.sendMessage(prefixed(plugin.getConfig().getString("messages.top_empty", "&7No data.")));
                return true;
            }
            int pages = Math.max(1, (all.size() + perPage - 1) / perPage);
            if (page > pages) page = pages;
            int from = (page - 1) * perPage;
            int to = Math.min(all.size(), from + perPage);
            String header = plugin.getConfig().getString("messages.top_header", "&6Top money &7(Page %page%/%pages%):");
            sender.sendMessage(prefixed(header.replace("%page%", String.valueOf(page)).replace("%pages%", String.valueOf(pages))));
            String lineFmt = plugin.getConfig().getString("messages.top_line", "&7#%pos% &e%player% &8- &6%amount%");
            for (int i = from; i < to; i++) {
                SlaveDatabase.TopEntry e = all.get(i);
                OfflinePlayer op = Bukkit.getOfflinePlayer(e.uuid);
                String name = op.getName() != null ? op.getName() : e.uuid.toString().substring(0, 8);
                sender.sendMessage(color(lineFmt
                        .replace("%pos%", String.valueOf(i + 1))
                        .replace("%player%", name)
                        .replace("%amount%", economy.format(e.balance))));
            }
        } catch (Exception ex) {
            sender.sendMessage(ChatColor.RED + "Failed to load top: " + ex.getMessage());
        }
        return true;
    }

    private String prefixed(String raw) {
        String prefix = plugin.getConfig().getString("messages.prefix", "");
        String out = color(prefix);
        if (!out.isEmpty()) out += " ";
        return out + color(raw);
    }

    private static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s == null ? "" : s);
    }
}
