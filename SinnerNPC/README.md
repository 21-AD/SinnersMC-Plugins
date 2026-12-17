# SinnerNPC

SinnerNPC is an independent Paper plugin. It does not contain Citizens source,
read Citizens data, or implement the Citizens API. This initial foundation does
not yet provide Citizens feature parity: player-shaped NPCs, skins, persistent
waypoint navigation, traits, and Citizens add-ons are not supported.

## Requirements and build

- Paper 26.3
- Java 25

From the repository root, build and test using the existing Gradle wrapper:

```powershell
.\SinnerCosmeticsSystem\gradlew.bat -p SinnerNPC test jar
```

Place the [latest update JAR](Update/SinnerNPC.jar), or the JAR produced in
`SinnerNPC\build\libs`, in the server's `plugins` directory.
Back up `plugins\SinnerNPC\npcs.yml` before making changes.
Existing NPC worlds must be loaded when SinnerNPC starts.

On startup, SinnerNPC checks its GitHub version manifest and logs when an update
is available; it does not install updates automatically. Each successful GitHub
update build advances the minor version and announces the update on Discord if
the repository's `DISCORD_WEBHOOK_URL` Actions secret is configured.

## Commands

Operators have `sinnernpc.admin` by default.

- `/snpc create <mob-type> <name>` creates a stationary, protected living mob NPC.
- `/snpc list` lists NPCs and their full IDs.
- `/snpc menu` opens a paginated NPC list; click an entry to teleport to its
  saved spawn location.
- `/snpc walk <id>` asks a currently loaded mob NPC to walk to your current
  position using Paper pathfinding. The route and current position are not
  saved; on chunk unload or restart, the NPC returns to its saved spawn.
- `/snpc remove <id>` removes an NPC.
- `/snpc hologram <id> <text>` adds a hologram above the NPC;
  `/snpc hologram <id> clear` removes it. Hologram text is saved even if the
  optional DecentHolograms plugin is unavailable.
- `/snpc action <id> <command>` runs a command as the clicking player;
  `%player%` is replaced by the player's name. `/snpc action <id> clear`
  removes the action. Actions are subject to the clicking player's permissions.

NPCs persist across restarts and are spawned only while their chunks are loaded.
Vault is optional; its economy and permission providers are looked up
independently. No current NPC features require either provider.

Install [DecentHolograms 2.10.2](https://github.com/DecentSoftware-eu/DecentHolograms/releases/tag/2.10.2)
for holograms on 26.3. The integration creates temporary holograms for loaded
NPCs and moves them with the NPC; it removes them on unload or shutdown.
DecentHolograms is optional and is distributed separately under GPL-3.0.
