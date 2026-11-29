package com.globeworks.vaultslave;

import com.globeworks.vaultslave.commands.BalanceCommand;
import com.globeworks.vaultslave.commands.DisabledCommand;
import com.globeworks.vaultslave.commands.VaultSlaveCommand;
import com.globeworks.vaultslave.economy.SlaveEconomy;
import com.globeworks.vaultslave.economy.TtlBalanceCache;
import com.globeworks.vaultslave.placeholder.VaultSlavePlaceholder;
import com.globeworks.vaultslave.rpc.RpcClient;
import com.globeworks.vaultslave.storage.SlaveDatabase;
import net.byteflux.libby.BukkitLibraryManager;
import net.byteflux.libby.Library;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public final class Vault2SlavePlugin extends JavaPlugin {
    private SlaveDatabase database;
    private SlaveEconomy economy;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadDependencies();

        try {
            database = new SlaveDatabase(this);
            database.ensureSchema();
        } catch (Exception ex) {
            getLogger().severe("Failed to connect to MySQL: " + ex.getMessage());
            getLogger().severe("Vault2Slave requires the same MySQL database as earth. Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        long ttl = getConfig().getLong("cache.ttl_ms", 1500L);
        TtlBalanceCache cache = new TtlBalanceCache(ttl);
        RpcClient rpc = new RpcClient(this, database);
        economy = new SlaveEconomy(this, database, rpc, cache);

        getServer().getServicesManager().register(Economy.class, economy, this, ServicePriority.Highest);
        getLogger().info("Registered Vault Economy provider: Vault2Slave (read MySQL + RPC writes).");

        if (getCommand("balance") != null) {
            getCommand("balance").setExecutor(new BalanceCommand(this, economy));
        }
        if (getCommand("vault") != null) {
            getCommand("vault").setExecutor(new VaultSlaveCommand(this, economy, database));
        }
        if (getCommand("vaultop") != null) {
            getCommand("vaultop").setExecutor((sender, cmd, label, args) -> {
                String[] a = new String[args.length + 1];
                a[0] = "top";
                System.arraycopy(args, 0, a, 1, args.length);
                return new VaultSlaveCommand(this, economy, database).onCommand(sender, cmd, label, a);
            });
        }
        if (getCommand("pay") != null) getCommand("pay").setExecutor(new DisabledCommand(this, "/pay"));
        if (getCommand("loan") != null) getCommand("loan").setExecutor(new DisabledCommand(this, "/loan"));
        if (getCommand("eco") != null) getCommand("eco").setExecutor(new DisabledCommand(this, "/eco"));

        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            java.util.List<String> ids = getConfig().getStringList("placeholders.identifiers");
            if (ids == null || ids.isEmpty()) {
                ids = java.util.Arrays.asList("vault", "vault2");
            }
            for (String id : ids) {
                if (id == null || id.isBlank()) continue;
                new VaultSlavePlaceholder(this, economy, database, id.trim()).register();
            }
            getLogger().info("PlaceholderAPI expansions registered: " + ids);
        }

        getLogger().info("Vault2Slave enabled. Writes wait up to "
                + (getConfig().getLong("rpc.timeout_ms", 120000L) / 1000L)
                + "s for earth; heartbeat fail-fast when earth is offline.");
    }

    public SlaveDatabase getDatabase() { return database; }
    public SlaveEconomy getEconomyProvider() { return economy; }

    @Override
    public void onDisable() {
        if (economy != null) {
            try { getServer().getServicesManager().unregister(Economy.class, economy); } catch (Throwable ignored) {}
        }
        if (database != null) {
            try { database.close(); } catch (Throwable ignored) {}
        }
    }

    private void loadDependencies() {
        BukkitLibraryManager libraryManager = new BukkitLibraryManager(this);
        libraryManager.addMavenCentral();
        getLogger().info("Loading libraries (HikariCP, MySQL)...");
        libraryManager.loadLibrary(Library.builder()
                .groupId("org.slf4j")
                .artifactId("slf4j-simple")
                .version("1.7.36")
                .build());
        libraryManager.loadLibrary(Library.builder()
                .groupId("com.zaxxer")
                .artifactId("HikariCP")
                .version("5.1.0")
                .build());
        libraryManager.loadLibrary(Library.builder()
                .groupId("com.mysql")
                .artifactId("mysql-connector-j")
                .version("8.0.33")
                .build());
        getLogger().info("Libraries loaded.");
    }
}
