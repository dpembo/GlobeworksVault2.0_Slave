package com.globeworks.vaultslave.commands;

import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;

public final class DisabledCommand implements CommandExecutor {
    private final Plugin plugin;
    private final String feature;

    public DisabledCommand(Plugin plugin, String feature) {
        this.plugin = plugin;
        this.feature = feature;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String raw = plugin.getConfig().getString("messages.disabled_feature",
                "&c%feature% is disabled on the lobby. Use the earth server.");
        String prefix = plugin.getConfig().getString("messages.prefix", "");
        String msg = color(prefix) + " " + color(raw.replace("%feature%", feature));
        sender.sendMessage(msg.trim());
        return true;
    }

    private static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s == null ? "" : s);
    }
}
