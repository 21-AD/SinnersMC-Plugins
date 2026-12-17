# SinnerNPC

SinnerNPC is an independent Paper plugin. It does not contain Citizens source,
read Citizens data, or implement the Citizens API. This initial foundation does
not yet provide Citizens feature parity: persistent waypoint navigation,
traits, and Citizens add-ons are not supported.

## Requirements and build

- Paper 26.3
- Java 25

From the repository root, build and test using the existing Gradle wrapper:

```powershell
.\SinnerCosmeticsSystem\gradlew.bat -p SinnerNPC test jar
```

Place the JAR produced in `SinnerNPC\build\libs` in the server's `plugins`
directory. The [published update JAR](Update/SinnerNPC.jar) may be older than
the current source and local build.
Back up `plugins\SinnerNPC\npcs.yml` before making changes.
Existing NPC worlds must be loaded when SinnerNPC starts.

On startup, SinnerNPC checks its GitHub version manifest and logs when an update
is available; it does not install updates automatically. Each successful GitHub
update build advances the minor version and announces the update on Discord if
the repository's `DISCORD_WEBHOOK_URL` Actions secret is configured.

## Commands

Operators have `sinnernpc.admin` by default. Create an NPC with
`/snpc create player Guide` or `/snpc create villager Guide`. Player models use
Paper's mannequin entity, not a real logged-in player. The creator automatically
selects the NPC. To select another, look directly at it within 16 blocks and
type `/snpc sel`, or use `/snpc sel Guide`. Blocks and other entities obstruct
selection. Names are case-insensitively unique for new NPCs; `/snpc list`
shows names and full IDs. Old data with duplicate names is kept intact: select
those NPCs by UUID, then give them unique names with `/snpc rename <new-name>`.
This changes only the selection name, not the visible name. Multi-word names
can be selected with `/snpc sel My Guide`; use a single-word name for direct
targeting and tab completion.

The following commands act on the selected NPC. Insert a single-word name or
full UUID after the subcommand to target one directly, e.g.
`/snpc skin Guide Notch` or `/snpc remove Guide`. Existing UUID commands
continue to work. Console commands must specify a target. Selection is per
player, is cleared on an unsuccessful selection, logout or NPC removal, and is
not saved across restarts.

- `/snpc skin <username|player-UUID|NameMC-profile-URL|clear>` sets or resets
  the skin. For example, `/snpc skin 069a79f4-44e9-4726-a5be-fca90e38aaf5`
  uses that player's current skin; UUIDs with or without hyphens and NameMC
  profile URLs containing a username or UUID are accepted. Clients dynamically
  resolve the account's current Minecraft skin, so use the UUID of the actual
  Java Edition account rather than an offline-mode UUID. NameMC individual
  `/skin/...` pages and arbitrary image URLs are not supported.
- `/snpc skinfile <filename.png> [classic|slim]` uses a local 64x64 skin PNG;
  resource-pack setup is required, as described below.
- `/snpc display <text>` changes the visible name without changing the
  selection name. `/snpc display reset` restores the selection name.
  `/snpc namevisible on` and `/snpc namevisible off` show or hide it.
- `/snpc looknear [on|off]` looks at the nearest player within 5 blocks;
  `/snpc lookfar [on|off]` uses 32 blocks, and `/snpc lookoff` turns tracking
  off. Only players in the NPC's world are considered. If none are in range,
  the NPC keeps its last facing direction.
- `/snpc gear <hand|offhand|head|chest|legs|feet> [clear]` copies your held
  item to that slot without consuming it. An empty hand or `clear` removes
  the item. The NPC must be loaded and support the slot; gear is persistent.
- `/snpc walk` walks a loaded mob or player-model NPC to your current position
  using Paper pathfinding. Player models use a temporary hidden pathfinding mob
  in an active, ticking chunk. Routes and current positions are not saved;
  the NPC returns to its saved spawn on chunk unload or restart.
- `/snpc remove` removes the NPC.
- `/snpc hologram <text|clear>` sets or removes the DecentHolograms text.
  Text is saved even if DecentHolograms is unavailable.
- `/snpc action <command|clear>` sets or removes the click command. It runs as
  the clicking player, with `%player%` replaced by their name, and remains
  subject to that player's permissions.
- `/snpc menu` opens the optional BetterGUI admin menu; without BetterGUI it
  opens the built-in paginated NPC list. `/snpc listmenu` always opens that
  list, where clicking an NPC teleports you to its saved spawn location.

## Local PNG skins

1. Put a 64x64 PNG in `plugins\SinnerNPC\skins`, using a lowercase filename
   containing only letters, numbers, `_` or `-`, for example `guide.png`.
2. Select the player-model NPC and run `/snpc skinfile guide.png slim` (omit
   `slim` or use `classic` for the wide-armed model).
3. Merge the generated `plugins\SinnerNPC\resource-pack\assets` directory into
   a valid Minecraft 26.3 resource pack. Distribute that pack to clients using
   your normal server resource-pack setup. Update and redistribute it whenever
   the PNG changes; all clients must load the pack to see the file skin.

SinnerNPC does not upload the image or host the resource pack. Without the pack,
clients cannot render the custom file texture. The server-side texture assignment
is tested, but client rendering has not been visually verified.

## Text and GUI customization

Edit `plugins\SinnerNPC\messages.yml` and restart the server. It contains command
messages, the prefix, and built-in menu text. Set `format: legacy` for `&`
colors or `format: minimessage` for MiniMessage, then use that format in the
messages and visible NPC names. Values inserted into message placeholders are
treated as plain text. Existing hologram text is formatted by DecentHolograms.

With BetterGUI installed, SinnerNPC generates
`plugins\BetterGUI\menu\sinnernpc.yml` if it does not already exist. Edit that
file to change the BetterGUI title, buttons, and their text; an existing file
is never overwritten. Run BetterGUI's `/reloadmenu` after editing it. The
menu and its commands require `sinnernpc.admin`. BetterGUI is optional, as are
Vault and DecentHolograms.

NPCs persist across restarts and are spawned only while their chunks are loaded.
Vault is optional; its economy and permission providers are looked up
independently. No current NPC features require either provider.

Install [DecentHolograms 2.10.2](https://github.com/DecentSoftware-eu/DecentHolograms/releases/tag/2.10.2)
for holograms on 26.3. The integration creates temporary holograms for loaded
NPCs and moves them with the NPC; it removes them on unload or shutdown.
DecentHolograms is optional and is distributed separately under GPL-3.0.
