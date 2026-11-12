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
4. Configure `config.yml`, `ChatMessages.yml`, and `Commands.yml` in `plugins/SinnerCred`. Reload messages with `/sinnercred reload`; restart after changing commands.

## Build

Use Java 25 and Gradle 9.2.1 or newer:

```shell
gradle build
```

The versioned JAR is written to `build/libs/SinnerCred-0.1.0.jar`. Run the tests with:

```shell
gradle test
```

For a combined isolated-server smoke check, see [runtime-check](../runtime-check/README.md). It requires acceptance of the Minecraft EULA and does not install optional integrations.

## Currencies and credit tokens

- **Credits** and **Coins** are independent balances.
- Players can check their balances with `/sinnercred balance` or `/credits balance`.
- Withdrawing Credits creates a physical token. Right-click a valid token while holding it in your main hand to redeem it. Left-clicks and off-hand clicks do not redeem tokens.
- A token can only be redeemed while its record is active. Redeeming marks it as redeemed; redeemed tokens cannot be restored.
- If a token does not fit in the recipient's inventory, it drops nearby.
- The plugin periodically scans for duplicate credit-token items and tracks token history. Back up both data files described under [Data and backups](#data-and-backups).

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
| `credit-item.lore` | Owner, amount, status, token lines | Lore template. Available placeholders: `{owner}`, `{amount}`, `{status}`, `{token}`. |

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

SinnerCred stores data in its plugin folder:

- `plugins/SinnerCred/balances.yml` — separate `coins` and `credits` balances keyed by player UUID.
- `plugins/SinnerCred/credit-items.yml` — token records, including owner, amount, status, redemption details, and tracking history.
- `plugins/SinnerCred/config.yml` — plugin configuration.
- `plugins/SinnerCred/ChatMessages.yml` — message and dialog templates.
- `plugins/SinnerCred/Commands.yml` — root and subcommand labels.

Back up these YAML files regularly, especially `balances.yml` and `credit-items.yml`, which together represent the economy and its physical credit tokens.

## Verification

On November 12, 2026, both plugins passed their Gradle tests and an isolated Paper 26.3 / Java 25 server check using the supplied Vault 1.7.4-custom, PlaceholderAPI 2.12.3, and BetterGUI 10.7 JARs. Server-side checks covered both Vault currencies, SinnerChat purchases, customized commands and colors, loaded menus, and persistence across a restart. Purchases used a simulated player; player-to-player payments and GUI clicks were not tested in-game.
