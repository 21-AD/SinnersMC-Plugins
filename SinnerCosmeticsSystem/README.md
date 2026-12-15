# SinnerCosmetics and SinnerAntiDupe

These are separate Paper plugins. SinnerAntiDupe is a reusable item-token service and does not depend on SinnerCred. SinnerCosmetics requires that service and uses it to issue and redeem one-use tickets.

## Requirements and build

- Paper 26.3 on Java 25.
- EcoItems 2026.50 or a compatible version for cosmetic icons, models, and pack migration.
- Gradle 9.6.1 or newer.

From this directory, build both plugins and run their tests:

```powershell
.\gradlew.bat build
```

Artifacts:

- `SinnerAntiDupe/build/libs/SinnerAntiDupe-<version>.jar`
- `SinnerCosmetics/build/libs/SinnerCosmetics-<version>.jar`

The Paper API dependency follows the repository's existing `26.3.build.+` convention. EcoItems is accessed through its public API via a compatibility-safe reflective hook; its JAR is not bundled or required at compile time.

## Install and network storage

Install **both JARs on every Paper backend**. Do not install them on BungeeCord: item inventories, equipment, and wing visuals are Paper-side. Install EcoItems on those backends too to enable the cosmetics catalog and resource-pack import. SinnerAntiDupe can run without EcoItems.

For a single backend, the default SQLite databases are suitable. For a network, configure **both** plugins on every backend to use the same MySQL server and database settings for that plugin. Keep the SinnerAntiDupe database shared across servers so token issuance, consumption, copy votes, and revocations are network-wide. Keep the SinnerCosmetics database shared so ownership, trades, and equipped selections are network-wide. Do not share SQLite database files between servers.

EcoItems is an optional soft dependency for plugin startup, but it is required to resolve cosmetic items and import packs. SinnerCosmetics will stay enabled without EcoItems, but item-based cosmetics and ticket issuance will be unavailable.

## SinnerAntiDupe

The plugin stores a hidden, random token in each registered item's Paper Persistent Data Container and stores its status in SQLite or MySQL.

### Register and issue items

- Hold exactly one untagged item and run `/sinnerdupeguard tag [item-type]` to tag that item.
- Hold a template item and run `/sinnerdupeguard register <key>`. The template is saved in `plugins/SinnerAntiDupe/config.yml`.
- Run `/sinnerdupeguard give <key> <online-player>` to mint a new item with a fresh token. Use this command, rather than a static copied item, when configuring a crate reward.
- Other Paper plugins can use the registered `DupeGuardService` to issue uniquely-tokenized items and atomically consume them. Cosmetics uses this service for tickets.
- Inspect an item with `/sinnerdupeguard inspect` or a record with `/sinnerdupeguard inspect <token-id>`.

The item being tagged must be a single item. This gives each issuance a unique token; stackable copies are counted by the scanner and can be allowed through review.

### Duplicate review

The scanner checks online player inventories and ender chests, inventories in loaded chunks, dropped items, and item frames. It does not load offline player data or unloaded chunks, and does not recursively inspect items nested inside containers such as shulker boxes.

- `/sinnerdupeguard cases` lists open cases.
- `/sinnerdupeguard vote <token-id> <keep|revoke>` lets each player vote once per case. The default threshold is three matching votes; change `anti-dupe.vote.threshold` in the plugin config.
- `/sinnerdupeguard resolve <token-id> <keep|revoke|dismiss>` lets staff make the final decision directly.
- A `keep` decision updates the token's allowed copy count and remaining uses to the observed total. If the case reopens with a larger count, the prior votes are cleared.
- A `revoke` decision invalidates the token and removes matching copies visible on that backend. Other backends remove their visible copies when their next scan sees the shared revocation. Revocation does not automatically punish the token's original owner: staff can use `/sinnerdupeguard confirm <revoked-token-id> <known-player>` after identifying the responsible player. This records a confirmed infraction and runs `anti-dupe.punishments` through the console; the list is empty by default. Commands support `{player}`, `{uuid}`, and `{count}` placeholders. Use `/sinnerdupeguard infractions <known-player>` to check the confirmed count.
- `dismiss` closes a case without changing the item record.

Revocation only removes items in locations the backend can currently inspect. Integrations should validate/consume protected items through the service rather than trusting their visible appearance.

## SinnerCosmetics

### Add cosmetics to the catalog

After EcoItems has migrated the pack, add its exact EcoItems item ID to `plugins/SinnerCosmetics/cosmetics.yml` or use:

```text
/sinnercosmetics add <id> <armor|tools|wings|future_items> <subsection> <slot> <ecoitem-id> [tradeable] [reskin|wearable]
```

Valid slots:

- Armor: `HEAD`, `CHEST`, `LEGS`, `FEET`
- Tools: `HAND`, `OFF_HAND`
- Wings: `WINGS`
- Future items: `NONE`

Example:

```yaml
cosmetics:
  infernal-hat:
    name: Infernal Rune Moth Hat
    category: ARMOR
    subsection: Head
    slot: HEAD
    ecoitem: your-actual-ecoitems-id
    equipment-mode: RESKIN
    tradeable: true
  aether-wings:
    name: Aether Wings
    category: WINGS
    subsection: Wings
    slot: WINGS
    ecoitem: your-actual-wing-ecoitems-id
    equipment-mode: WEARABLE
    tradeable: true
```

Use the exact IDs shown by your EcoItems setup; imported IDs can differ from the source pack IDs. Categories are **Armor**, **Tools**, **Wings**, and **Future Items**. `equipment-mode` is optional and defaults to `RESKIN`: `RESKIN` overlays the model on the item already in the slot; `WEARABLE` equips the EcoItems item itself in that slot and restores the displaced item when unequipped. Use `WEARABLE` for armor cosmetics and for wings when `wing-display.equip-as-armor` is enabled. A wearable EcoItems item must be configured to render in its selected armor slot. Armor and tools are grouped into subsections from the catalog. The GUI uses the corresponding EcoItems items as category and skin icons, and shows each skin as Locked, Unlocked, or Equipped.

### Import ItemsAdder resource-pack ZIPs

1. Back up the server and EcoItems configuration.
2. Copy one or more ItemsAdder-format ZIPs into `plugins/SinnerCosmetics/imports/`.
3. Run `/sinnercosmetics import <file.zip>` for one pack or `/sinnercosmetics import all` to stage every ZIP in that folder.

The importer accepts the ItemsAdder layouts used by the supplied packs (`plugins/ItemsAdder/` and `ItemsAdder Setup/ItemsAdder/`). It validates archive paths and expanded size, extracts into `plugins/EcoItems/migrations/ItemsAdder/<pack-name>/`, and dispatches EcoItems' native `/ecoitems migrate itemsadder` command. Review the EcoItems console output and migrated items before adding catalog entries. Migration converts the ItemsAdder content; it does not guess cosmetic categories, target slots, or resulting EcoItems IDs.

The source ZIPs and EcoItems JAR are not included in this repository. Custom resource-pack textures/models require the applicable EcoItems paid features.

### Tickets, trading, and equipment

- `/sinnercosmetics ticket <online-player> <cosmetic-id>` issues a uniquely tokenized ticket. Configure this command as a crate reward; it avoids a dependency on an unknown crate plugin.
- Set `wing-display.equip-as-armor: true` in `plugins/SinnerCosmetics/config.yml` to render an equipped wing cosmetic on the player's chest armor instead of as a separate display. With `equipment-mode: RESKIN`, the player must wear a chestplate and the wing model overlays it; with `WEARABLE`, the EcoItems item occupies the chest slot and the displaced item is restored when unequipped. This mode does not use passenger following. If both a chest cosmetic and wings are equipped, the wing model takes visual priority until the wings are unequipped.
- Set `flight.auto-start: false` to keep flight available while wings are equipped without immediately entering flight; players can toggle it with the jump key. This applies to both displayed and armor-style wings.
- Right-click a ticket or run `/sinnercosmetics redeem` to unlock the skin. Redemption uses the anti-dupe token and removes one ticket only after the unlock has been saved.
- `/sinnercosmetics menu` opens the category/subcategory GUI. Click an unlocked skin to equip it; a matching armor or tool item is needed for `RESKIN` cosmetics, while `WEARABLE` cosmetics occupy their armor slot.
- `/sinnercosmetics trade <cosmetic-id>` returns a new ticket for an owned skin configured with `tradeable: true`. The ownership is removed, so that skin becomes Locked again until its ticket is redeemed. Inventory overflow drops the ticket safely.
- `/sinnercosmetics equip <cosmetic-id>` and `/sinnercosmetics unequip <slot>` are also available.
- Run `/sinnercosmetics` for a readable command guide. Press Tab to cycle through available commands, cosmetic IDs, slots, categories, players, and import ZIPs.

Armor/tool skins overlay only the item's model components. The existing item stack, enchantments, and other metadata are preserved and restored when the skin is changed or removed. Wings use a separate Paper `ItemDisplay` aligned to the player's body yaw, so they do not replace the chestplate. Set `wing-display.mode` to `LAYERED` to place the display close to the chestplate as a visual overlay, or `DISPLAYED` to use the usual spacing. `wing-display.layered.behind` controls the layered offset; `wing-display.behind` controls displayed mode, and `wing-display.height` applies to both. `wing-display.follow-mode` defaults to `TELEPORT`, which follows the player every tick with interpolation. Set it to `PASSENGER` to let the server attach the display to the player; cross-world teleports detach it temporarily, and if another passenger prevents attachment the plugin warns and falls back to teleport following. Passenger mode can conflict with other plugins that use player passengers. Looking around does not rotate the wings with the camera. Flight is enabled while wings are equipped, and the player's prior flight state is restored on unequip or plugin shutdown. By default, flight starts automatically; set `flight.auto-start: false` to grant flight without starting it, so players can toggle flight with the jump key. The configurable `flight.permission` (default `essentials.fly`) is granted temporarily while wings are equipped via Bukkit's permission system, so LuckPerms can evaluate it without changing persistent user or group permissions. Set it to an empty string to disable this permission grant.

- To switch wing following to passenger mode, set `wing-display.follow-mode: PASSENGER` in `plugins/SinnerCosmetics/config.yml`.
- `/sinnercosmetics reload` reloads the config and cosmetic catalog, reconnects storage using the configured database settings, and reapplies saved equipment. It requires `sinnercosmetics.admin`.
- The command's default aliases are `cosmetics` and `sinnercos`. Change aliases in the `aliases` list under `sinnercosmetics` in the plugin's `plugin.yml`, or define additional aliases in the server's `commands.yml`. Restart the server after changing command aliases.

## Verification

Run `.\gradlew.bat build` from this directory. Tests cover one-use/idempotent token consumption, duplicate keep-vote copy counts and reopened cases, cosmetic trade locking/persistence, catalog validation, and safe ZIP extraction. A live EcoItems migration, resource-pack rendering, and multi-backend MySQL test still require a configured Paper test server.

Each successful GitHub update build advances the minor version of both plugins by `0.1.0`, updates their `Update/version.txt` manifests, and includes those versions in the Discord announcement. On startup, SinnerCosmetics and SinnerAntiDupe each check their GitHub manifest and log when a newer version is available.

The GitHub Actions workflow builds and tests both plugins on qualifying pushes to `main` or `SinnerCosmetics` and publishes stable JARs:

- [SinnerCosmetics.jar](https://github.com/21-AD/SinnersMC-Plugins/raw/refs/heads/SinnerCosmetics/SinnerCosmeticsSystem/SinnerCosmetics/Update/SinnerCosmetics.jar)
- [SinnerAntiDupe.jar](https://github.com/21-AD/SinnersMC-Plugins/raw/refs/heads/SinnerCosmetics/SinnerCosmeticsSystem/SinnerAntiDupe/Update/SinnerAntiDupe.jar)
