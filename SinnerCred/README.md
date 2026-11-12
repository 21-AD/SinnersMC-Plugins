# SinnerCred

SinnerCred is a Paper economy plugin with separate **Credits** and **Coins** balances. Credits can be withdrawn as physical tokens.

## Requirements

- Paper 26.3 or compatible.
- Java 25.
- Vault is optional. When installed, SinnerCred registers Credits and Coins providers.
- BetterGUI is optional and enables the economy menu.
- PlaceholderAPI is an optional soft dependency, but SinnerCred currently provides no PlaceholderAPI placeholders.

## Install

1. Build the plugin (see below), or obtain a built SinnerCred JAR.
2. Put the JAR in the server's `plugins` directory. Add Vault for economy integration, BetterGUI for the menu, and SinnerChat if you want to use its colors.
3. Start or restart the Paper server.
4. Configure `config.yml`, `ChatMessages.yml`, and `Commands.yml` in `plugins/SinnerCred`. Reload messages with `/sinnercred reload`; restart after changing commands or database settings. Paper downloads the JDBC libraries specified in the plugin metadata on first use.

## Build

Use Java 25 and Gradle 9.2.1 or newer:

```shell
gradle build
```

The versioned JAR is written to `build/libs/SinnerCred-0.1.0.jar`. Run the tests with:

```shell
gradle test
```

The GitHub Actions SinnerCred workflow builds and publishes `SinnerCred/Update/SinnerCred.jar`, then announces it on Discord using the repository Actions secret `DISCORD_WEBHOOK_URL`. If the secret is missing, the workflow warns and skips the announcement. The workflow can also be run manually from GitHub Actions.

For a combined isolated-server smoke check, see [runtime-check](../runtime-check/README.md). It requires acceptance of the Minecraft EULA and does not install optional integrations.

## Currencies and credit tokens

- **Credits** and **Coins** are independent balances.
- Players can check their balances with `/sinnercred balance` or `/credits balance`.
- Withdrawing Credits creates a physical token. Right-click a valid token while holding it in your main hand to redeem it. Left-clicks and off-hand clicks do not redeem tokens.
- A token can only be redeemed while its record is active. Redeeming marks it as redeemed; redeemed tokens cannot be restored.
- If a token does not fit in the recipient's inventory, it drops nearby.
- The plugin scans for duplicate credit-token items every 30 seconds and tracks token history in its database. It records a case before removing extra visible copies, keeping one copy. A stack containing multiple copies is also detected.
- Scans cover online players' inventories and ender chests, inventories in loaded chunks, dropped items and item frames. Offline inventories, unloaded chunks and items nested inside containers such as shulker boxes are not scanned until visible through a supported location. A second attempt to redeem an already-redeemed token is also recorded for review.

## Commands

The registered root commands are `/sinnercred` (aliases `/money`, `/cred`, `/balance`) and `/credits` (alias `/credit`). Subcommand aliases are shown below.
These are defaults; roots, aliases, and subcommand labels can be changed in `Commands.yml`.

### Player commands

| Command | Description |
| --- | --- |
| `/sinnercred balance` (`bal`, `check`) or `/credits balance` | Show your Credits and Coins balances. Player-only. |
| `/sinnercred pay <coins\|credits> <online-player> <amount>` | Transfer the selected currency to another online player. |
| `/sinnercred gui` | Open the BetterGUI menu, if installed. |
| `/sinnercred withdraw <amount>` or `/credits withdraw <amount>` (`take-item`) | Withdraw Credits as a token. Player-only. |
| `/sinnercred inspect [<token>]` or `/credits inspect [<token>]` | Inspect the held token when no token is supplied, or inspect a token record by ID. |
| `/sinnercred lookup <token>` or `/credits lookup <token>` (`info`) | Show the token's tracking history. Requires `sinnercred.lookup`. |
| `/sinnercred votes` | List open community votes. |
| `/sinnercred vote <vote-id> <ban\|keep>` | Vote once; the accused player cannot vote on their own case. |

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
| `/sinnercred cases [page]` | List unconfirmed duplicate cases and observed locations, 20 per page. |
| `/sinnercred confirm <case-id> <known-player>` | Confirm responsibility for a case and record an infraction for that player. |
| `/sinnercred dismiss <case-id>` | Close an unconfirmed case without recording an infraction. |
| `/sinnercred infractions <known-player>` | Show a player's confirmed count and their 20 most recent cases, including vote status. |
| `/sinnercred reload` | Reload `config.yml` and `ChatMessages.yml`. |

Credit administration can target an offline player if the server knows their name. Coin administration requires the target to be online. Payments must be positive, finite, and have no more fractional digits than configured. Other balance changes must be finite and positive except that a balance can be set to zero.

Payments require both players to be online and do not use Vault. A payment is rejected if the balances cannot be saved together.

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
| `currency.decimals` | `2` | Display precision and maximum decimal places accepted for payments. |
| `currency.starting-balance` | `0.00` | Present in config, but new accounts currently start at zero regardless of this value. |
| `credit-item.material` | `PAPER` | Material used for credit tokens. |
| `credit-item.custom-name` | `&6&lCredit Token` | Display name for credit tokens; legacy `&` color codes are supported. |
| `credit-item.lore` | Owner, amount, status lines | Lore template. Available placeholders: `{owner}`, `{amount}`, `{status}`. Lines containing `{token}` are omitted; the ID is stored in the item's persistent data. Old ID lore is removed when a token is encountered by a scan or its holder joins. |

### Database

`database.type: sqlite` is the default and creates `plugins/SinnerCred/sinnercred.db`. For MySQL, set `database.type: mysql` and configure the host, port, existing database, username and password under `database.mysql`. The account must be able to create and modify tables. MySQL tables must use InnoDB. `ssl-mode` defaults to `REQUIRED`; `VERIFY_IDENTITY` also checks the server certificate and hostname. Only use `DISABLED` for a trusted local connection. Protect the config file because it contains the password.

Before upgrading, back up `balances.yml` and `credit-items.yml`. On first startup, they are imported in one database transaction; the original files are retained and are not updated afterward. Balances, token records, location history, incidents and votes are then stored in the database. Token issuance and redemption update the balance and token record together. Database failures stop or reject transactions rather than minting or redeeming without a saved record.

Existing configuration and message files receive the new database, anti-duplication, and message settings without replacing existing values.

Use the database from only one SinnerCred server at a time. Database settings take effect after restart. Changing the selected database is blocked by `database-identity.yml` to prevent accidentally loading stale YAML or an empty database. To move databases, stop the server, back up and migrate **all** SinnerCred tables to the new database, verify them, then update the identity file before restarting. Its `database` value is `sqlite:<filename>` or `mysql:<host>:<port>/<database>`. There is no automatic database-to-database migration.

### Duplicate review and voting

A detected copy is evidence, not proof of who created it. The plugin warns observed holders when `anti-dupe.notify-players` is enabled and records the locations; an administrator must investigate and use `confirm` to attribute an infraction. Each case can be confirmed only once. Configure warning text and vote messages in `ChatMessages.yml`.

Restoring an active token while its original still exists creates a duplicate and can result in a case; verify the token's location before restoring it.

Under `anti-dupe.punishments`, add console commands at a specific confirmed infraction count; `{player}`, `{uuid}` and `{count}` are replaced. Lists are empty by default. Community voting is disabled by default; enable `anti-dupe.vote.enabled` to start a vote when a confirmed player's count reaches `threshold` (default 3). Set `duration-seconds`, `minimum-votes`, and `ban-reason` as needed. The vote requires a strict majority for a permanent ban; ties and insufficient participation do not ban. `keep` means no ban; duplicate-copy cleanup is not reversed. Votes and ballots survive restarts, and a pending ban is retried. Expired votes are processed on the next 30-second scan. A confirmed case and configured punishment commands are not reversed by a keep vote.

### ChatMessages.yml

Every SinnerCred chat response has a template in `ChatMessages.yml`. The file also contains the prefix and dialog text. Use `format: legacy` for `&` codes and `&#RRGGBB` hex colors, or `format: sinnerchat` for SinnerChat-style MiniMessage, such as `<#ff8800>text</#ff8800>` and `<gradient:#ff0000:#0000ff>text</gradient>`. When switching formats, update the prefix and templates to the chosen syntax.

With SinnerChat installed, MiniMessage templates can also use its configured palette: `<sinnercolor:gold>text</sinnercolor>`. Both solid colors and configured gradients are supported. Missing or invalid colors are logged and left unresolved. Placeholders such as `{player}`, `{amount}`, and `{balance}` are shown in the default templates; their values are inserted as plain text.

For example, after switching the remaining templates to MiniMessage syntax:

```yaml
format: sinnerchat
prefix: "<gray>[<gold>SinnerCred</gold>]</gray> "
balance: "<sinnercolor:gold>{credits-name}: {credits}</sinnercolor> <#55ffff>{coins-name}: {coins}</#55ffff>"
```

On first creation, compatible old `messages.*` values from `config.yml` are copied into `ChatMessages.yml`. Later edits belong in the new file.

### Commands.yml

Set `main.label` or `credits.label` and their `aliases` to change root commands. To hide the old root, set a different label and `hide-original: true`; this removes the original root and its SinnerCred namespaced fallback. Other plugins can still register a command with the same name. The new label retains its own namespaced fallback, for example `/sinnercred:wallet`.

For example, this registers `/wallet` and `/cash` instead of SinnerCred's `/sinnercred` root:

```yaml
main:
  enabled: true
  label: wallet
  aliases: [cash]
  hide-original: true
```

The `subcommands`, `credits-subcommands`, and `coins-subcommands` lists configure the accepted labels for each action. An empty list disables that subcommand route. Update the usage templates in `ChatMessages.yml` when renaming subcommands. Restart the server after changing `Commands.yml`; `/sinnercred reload` does not re-register commands or reload balances.

## Integrations

- **Vault:** SinnerCred registers `SinnerCred` (Credits, high priority) and `SinnerCred-Coins` (Coins, low priority). Standard Vault consumers normally use the high-priority Credits provider; SinnerChat explicitly discovers either provider by name. Other higher-priority providers may still take precedence. Bank operations are not supported; world-specific calls use the same balance as normal calls.
- **BetterGUI:** `/sinnercred gui` opens the generated `plugins/BetterGUI/menu/sinnercred.yml`. Buttons cover balance, payments, token actions, and admin commands; actions needing input use Paper dialogs. Normal permissions still apply. The generated menu can be edited; SinnerCred updates its marked command lines after root or GUI label changes without replacing other menu content. Unmarked existing menus are never overwritten.
- **SinnerChat:** Its named colors and gradients can be used in MiniMessage templates as described above.
- **PlaceholderAPI:** The plugin declares PlaceholderAPI as a soft dependency, but it does not currently implement user-facing placeholders.

## Data and backups

SinnerCred stores configuration in its plugin folder:

- `plugins/SinnerCred/sinnercred.db` — default SQLite database containing balances, tokens, tracking history, cases and votes. With MySQL, back up the configured database instead.
- `plugins/SinnerCred/database-identity.yml` — identifies the selected database and prevents accidental switching.
- `plugins/SinnerCred/balances.yml` and `credit-items.yml` — legacy YAML files retained after first import; these do not reflect later changes.
- `plugins/SinnerCred/config.yml` — plugin configuration.
- `plugins/SinnerCred/ChatMessages.yml` — message and dialog templates.
- `plugins/SinnerCred/Commands.yml` — root and subcommand labels.

Back up the active database regularly using a consistent database backup, as well as the configuration and identity files. Stop the server before copying an SQLite database file.

## Verification

On November 12, 2026, both plugins passed their Gradle tests and an isolated Paper 26.3 / Java 25 server check using the supplied Vault 1.7.4-custom, PlaceholderAPI 2.12.3, and BetterGUI 10.7 JARs. Server-side checks covered both Vault currencies, SinnerChat purchases, customized commands and colors, loaded menus, and persistence across a restart. Purchases used a simulated player; player-to-player payments and GUI clicks were not tested in-game.
