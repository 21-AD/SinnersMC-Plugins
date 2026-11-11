# SinnerCred

SinnerCred is a Paper economy plugin with separate **Credits** and **Coins** balances. Credits can be withdrawn as physical tokens; Vault exposes the Credits balance as an economy provider.

## Requirements

- Paper 26.3 or compatible.
- Java 25.
- Vault is optional. When installed, SinnerCred registers its Credits economy.
- PlaceholderAPI is an optional soft dependency, but SinnerCred currently provides no PlaceholderAPI placeholders.

## Install

1. Download `Update/SinnerCred.jar` from this repository, or build the plugin (see below).
2. Put the JAR in the server's `plugins` directory.
3. Start or restart the Paper server.
4. Configure `plugins/SinnerCred/config.yml` if needed.

The GitHub Actions workflow builds the plugin and updates `Update/SinnerCred.jar` on eligible pushes to `main`.

## Build

Use Java 25 and Gradle 9.2.1 or newer:

```shell
gradle build
```

The versioned JAR is written to `build/libs/SinnerCred-0.1.0.jar`. Run the tests with:

```shell
gradle test
```

On Windows, `.\run-paper.ps1` builds nothing itself; first run `gradle build`. The script copies the built JAR into `run/plugins`, downloads Paper if needed, and starts a local test server. It writes `eula=true` when `run/eula.txt` does not exist, so only use it if you have read and accepted the Minecraft EULA.

## Currencies and credit tokens

- **Credits** and **Coins** are independent balances.
- Players can check their balances with `/sinnercred balance` or `/credits balance`.
- Withdrawing Credits creates a physical token. Right-click a valid token while holding it in your main hand to redeem it. Left-clicks and off-hand clicks do not redeem tokens.
- A token can only be redeemed while its record is active. Redeeming marks it as redeemed; redeemed tokens cannot be restored.
- If a token does not fit in the recipient's inventory, it drops nearby.
- The plugin periodically scans for duplicate credit-token items and tracks token history. Back up both data files described under [Data and backups](#data-and-backups).

## Commands

The registered root commands are `/sinnercred` (aliases `/money`, `/cred`, `/balance`) and `/credits` (alias `/credit`). Subcommand aliases are shown below.

### Player commands

| Command | Description |
| --- | --- |
| `/sinnercred balance` (`bal`, `check`) or `/credits balance` | Show your Credits and Coins balances. Player-only. |
| `/sinnercred withdraw <amount>` or `/credits withdraw <amount>` (`take-item`) | Withdraw Credits as a token. Player-only. |
| `/sinnercred inspect [<token>]` or `/credits inspect [<token>]` | Inspect the held token when no token is supplied, or inspect a token record by ID. |
| `/sinnercred lookup <token>` or `/credits lookup <token>` (`info`) | Show the token's tracking history. Requires `sinnercred.lookup`. |

### Admin commands

All commands in this section require `sinnercred.admin`.

| Command | Description |
| --- | --- |
| `/sinnercred addcredits <player> <amount>` (`givecredits`) | Add Credits. |
| `/sinnercred setcredits <player> <amount>` | Set a player's Credits balance. |
| `/sinnercred takecredits <player> <amount>` (`removecredits`) | Take Credits. |
| `/credits add <player> <amount>` (`give`) | Add Credits using the `/credits` command. |
| `/credits set <player> <amount>` | Set Credits using the `/credits` command. |
| `/credits take <player> <amount>` | Take Credits using the `/credits` command. |
| `/sinnercred addcoins <online-player> <amount>` (`givecoins`) | Add Coins. |
| `/sinnercred setcoins <online-player> <amount>` | Set a player's Coins balance. |
| `/sinnercred takecoins <online-player> <amount>` (`removecoins`) | Take Coins. |
| `/sinnercred coins add <online-player> <amount>` | Add Coins using the grouped syntax. `set` and `take` are also available. |
| `/sinnercred restore <token>` or `/credits restore <token>` | Restore an active token to your inventory. Player-only; inventory overflow drops nearby. |
| `/sinnercred reload` | Reload `config.yml`. |

Credit administration can target an offline player if the server knows their name. Coin administration requires the target to be online. Amounts must be valid, finite values with no more fractional digits than configured; balance changes must be positive except that a balance can be set to zero.

There is currently no player-to-player payment command. Payment-related message entries in the default configuration do not enable payments.

## Permissions

| Permission | Default | Description |
| --- | --- | --- |
| `sinnercred.use` | Everyone | Use player economy commands. |
| `sinnercred.admin` | Operators | Change balances, restore tokens, and reload configuration. |
| `sinnercred.lookup` | Nobody | View credit-token history with `lookup`. |

## Configuration

The default configuration is copied to `plugins/SinnerCred/config.yml`.

| Key | Default | Purpose |
| --- | --- | --- |
| `currency.singular` / `currency.plural` | `Credit` / `Credits` | Credit names in messages. |
| `currency.coins-singular` / `currency.coins-plural` | `Coin` / `Coins` | Coin names in messages. |
| `currency.symbol` | `$` | Present in config; it currently does not affect the displayed balance. |
| `currency.decimals` | `2` | Maximum decimal places accepted for amounts. |
| `currency.starting-balance` | `0.00` | Present in config, but new accounts currently start at zero regardless of this value. |
| `credit-item.material` | `PAPER` | Material used for credit tokens. |
| `credit-item.custom-name` | `&6&lCredit Token` | Display name for credit tokens; legacy `&` color codes are supported. |
| `credit-item.lore` | Owner, amount, status, token lines | Lore template. Available placeholders: `{owner}`, `{amount}`, `{status}`, `{token}`. |
| `commands.label` / `commands.aliases` | `sinnercred` / `money`, `cred` | These config entries do not register or change commands. The registered command names and aliases are defined in `plugin.yml`; changing them requires rebuilding and restarting. |
| `messages.*` | See `config.yml` | Configurable message strings and prefix. Some command responses are hardcoded, so not every entry changes every response. |

`/sinnercred reload` reloads the configuration only. It does not reload balances or token records, and command names take effect only after restart.

## Integrations

- **Vault:** When Vault is enabled, SinnerCred registers an economy provider named `SinnerCred`. Vault balance, deposit, and withdrawal operations use **Credits**, not Coins. Bank operations are not supported; world-specific calls use the same balance as normal calls.
- **PlaceholderAPI:** The plugin declares PlaceholderAPI as a soft dependency, but it does not currently implement user-facing placeholders.

## Data and backups

SinnerCred stores data in its plugin folder:

- `plugins/SinnerCred/balances.yml` — separate `coins` and `credits` balances keyed by player UUID.
- `plugins/SinnerCred/credit-items.yml` — token records, including owner, amount, status, redemption details, and tracking history.
- `plugins/SinnerCred/config.yml` — plugin configuration.

Back up these YAML files regularly, especially `balances.yml` and `credit-items.yml`, which together represent the economy and its physical credit tokens.
