<p align="center">
  <a href="https://globeworks.uk">
    <img src="https://globeworks.uk/images/globeworks.png" alt="Globeworks" width="280">
  </a>
</p>

# Vault2Slave

Multiserver companion for [GlobeworksVault2.0](https://github.com/dpembo/GlobeworksVault2.0), by [Globeworks](https://globeworks.uk).

Install the primary Vault plugin on one server (the economy authority). Install **Vault2Slave** on every other server that should share the same economy. Slaves read balances from the shared MySQL database and forward deposits/withdrawals to the primary via a MySQL RPC queue.

## Compatibility

**Requires** [dpembo/GlobeworksVault2.0](https://github.com/dpembo/GlobeworksVault2.0) **2.1.2+** with MySQL storage and `rpc.enabled: true`.

This plugin does **not** work with the original [shalom25/Vault2.0](https://github.com/shalom25/Vault2.0). That project lacks the multiserver RPC updates this companion depends on, and it has known security issues. Use the Globeworks fork on the primary server instead.

## Architecture

| Role | Plugin | Behaviour |
|------|--------|-----------|
| **Primary** | [GlobeworksVault2.0](https://github.com/dpembo/GlobeworksVault2.0) | Full economy; owns writes; processes `vault_rpc_queue` |
| **Secondary** (one or more) | **Vault2Slave** (this plugin) | Reads balances from MySQL; forwards deposit/withdraw to the primary |

Do **not** install both plugins on the same server.

## Features (secondary servers)

- Registers as **Vault Economy** (`ServicePriority.Highest`)
- `/balance`, `/vault top`, `/vaultop`, `/vault balance` — read-only from shared MySQL
- PlaceholderAPI: `%vault_balance%`, `%vault_balance_formatted%`, and the same `%vault_*%` / `%vault2_*%` set as primary (see below)
- Other plugins calling `deposit` / `withdraw` → MySQL RPC → primary executes
- `/pay`, `/loan`, `/eco`, bank, notes — disabled on secondary servers with a clear message

## Requirements

1. Shared MySQL database with the primary (`storage.use_mysql: true` on primary)
2. Primary plugin **2.1.2+** with `rpc.enabled: true` (creates queue + heartbeat tables)
3. Vault2Slave on each secondary server only — never alongside the primary Vault jar

## Config highlights

```yaml
cache:
  ttl_ms: 1500               # short balance cache
rpc:
  timeout_ms: 120000         # max wait for primary (2 min)
  heartbeat_stale_ms: 15000  # fail fast if primary heartbeat is stale
```

Vault Economy calls are synchronous. If the primary is offline, writes fail quickly via heartbeat instead of blocking. If the primary is up but slow, a shop (or similar) call may wait up to `timeout_ms` on the calling thread.

## Build

```bash
mvn -DskipTests package
# jar: target/Vault2Slave-1.0.0.jar
```

## Placeholders

Same identifiers as primary (`%vault_*%` and `%vault2_*%`), including:

- `%vault_eco_balance_fixed%` / `_commas%` / `_short%` / `_formatted%`
- `%vault_balance%` / `%vault_balance_formatted%`
- `%vault_wallet%` / `_fixed%` / `_formatted%` / …
- `%vault_net%` (wallet only on secondary)
- `%vault_top%`, `%vault_top_name_1%`, `%vault_top_amount_1%`, …
- `%vault_currency_symbol%`
- `%vault_bank*%`, `%vault_interest*%`, `%vault_tax*%`, `%vault_loan_*%` → **0** on secondary (not synced)

## License

See [LICENSE](LICENSE).
