package com.globeworks.vaultslave.commands;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public final class BalanceCommand implements CommandExecutor {
    private final Plugin plugin;
    private final Economy economy;

    public BalanceCommand(Plugin plugin, Economy economy) {
        this.plugin = plugin;
        this.economy = economy;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("vault.balance") && !sender.hasPermission("vault.use") && !sender.isOp()) {
            sender.sendMessage(msg("messages.no_permission", "&cNo permission."));
            return true;
        }
        if (args.length == 0) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Players only (or /balance <player>).");
                return true;
            }
            Player p = (Player) sender;
            String line = plugin.getConfig().getString("messages.balance_self", "&aYour balance: &6%amount%");
            sender.sendMessage(prefixed(line.replace("%amount%", economy.format(economy.getBalance(p)))));
            return true;
        }
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
        String line = plugin.getConfig().getString("messages.balance_other", "&aBalance of &f%player%&a: &6%amount%");
        String name = target.getName() != null ? target.getName() : args[0];
        sender.sendMessage(prefixed(line
                .replace("%player%", name)
                .replace("%amount%", economy.format(economy.getBalance(target)))));
        return true;
    }

    private String msg(String key, String fallback) {
        return prefixed(plugin.getConfig().getString(key, fallback));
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
