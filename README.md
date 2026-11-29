# Vault2Slave

Lobby / read-mostly companion for [GlobeworksVault2.0](../GlobeworksVault2.0) (earth primary).

## Role

| Server | Plugin | Behaviour |
|--------|--------|-----------|
| **Earth** | `Vault` (GlobeworksVault2.0) | Full economy; processes `vault_rpc_queue` writes |
| **Lobby** | `Vault2Slave` | Reads balances from MySQL; forwards deposits/withdrawals to earth |

## Features (lobby)

- Registers as **Vault Economy** (`ServicePriority.Highest`)
- `/balance`, `/vault top`, `/vaultop`, `/vault balance` — **read-only** from MySQL
- PlaceholderAPI: `%vault_balance%`, `%vault_balance_formatted%`, …
- Other plugins calling `deposit` / `withdraw` → MySQL RPC → earth executes
- `/pay`, `/loan`, `/eco`, bank, notes — **disabled** with a clear message

## Requirements

1. Same MySQL database as earth (`storage.use_mysql: true` on earth)
2. Earth plugin **2.1.2+** with `rpc.enabled: true` (creates queue + heartbeat tables)
3. Do **not** install both `Vault` and `Vault2Slave` on the same server

## Config highlights

```yaml
cache:
  ttl_ms: 1500          # short balance cache
rpc:
  timeout_ms: 120000    # max wait for earth (2 min)
  heartbeat_stale_ms: 15000  # fail fast if earth heartbeat is stale
```

**Note:** Vault Economy calls are synchronous. If earth is offline, writes fail quickly via heartbeat instead of blocking. If earth is up but slow, a shop call may wait up to `timeout_ms` on the calling thread.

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
- `%vault_net%` (wallet only on lobby)
- `%vault_top%`, `%vault_top_name_1%`, `%vault_top_amount_1%`, …
- `%vault_currency_symbol%`
- `%vault_bank*%`, `%vault_interest*%`, `%vault_tax*%`, `%vault_loan_*%` → **0** on lobby (not synced)

