# SinnerNPC

SinnerNPC is an independent Paper plugin. It does not contain Citizens source
or implement the Citizens API. It can partially import Citizens YAML saves, but
does not provide Citizens feature parity: advanced waypoint behaviors, most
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
targeting in other commands. Selection and editing also complete multi-word names.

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
- `/snpc viewerskin on` makes each viewer see their own account skin on a
  player-model NPC; `/snpc viewerskin off` restores its saved skin. The mode
  is specific to Paper 26.3 and uses version-dependent server metadata.
  If the server internals are incompatible, the mode cannot be enabled and
  existing NPCs using it are not spawned until it is turned off. The viewer's
  logged-in profile must contain their skin; profile changes are checked once
  per second. New viewers can briefly see the saved skin while tracking starts.
  `/snpc skin` and `/snpc skinfile` also turn viewer mode off.
- `/snpc skinrefresh` asynchronously re-resolves the configured username or
  UUID on a loaded player-model NPC, without changing its saved source.
  Resolution and clients may cache textures. For a PNG skin it recopies the
  source image into the resource-pack assets; redistribute the pack afterward.
  Imported signed texture snapshots have no account source and cannot be
  refreshed unless an account is assigned with `/snpc skin`.
- `/snpc display <text>` changes the visible name without changing the
  selection name. `/snpc display reset` restores the selection name.
  `/snpc namevisible on` and `/snpc namevisible off` show or remove the
  custom name from the entity, including when targeted. The configured display
  text is retained for when visibility is turned back on. Separate holograms
  are not affected; Minecraft or other plugins may still display an entity type.
- `/snpc looknear [on|off]` looks at the nearest player within 5 blocks;
  `/snpc lookfar [on|off]` uses 32 blocks, and `/snpc lookoff` turns tracking
  off. Only players in the NPC's world are considered. If none are in range,
  the NPC keeps its last facing direction.
- `/snpc age <ticks> <locked|unlocked>` sets the age of an ageable mob.
  Negative ages are babies. Unlocked age restarts from the configured value
  when the NPC respawns after a chunk unload or restart. `/snpc age clear`
  removes the override; the default age applies on its next spawn.
- `/snpc flag <glowing|silent|collidable|ridable|steerable|gravity> <on|off>` changes those NPC flags.
  Collision behavior can also depend on Minecraft and other plugins.
  When riding is enabled, right-click to mount; sneak-right-click runs the
  NPC's normal action instead. Players need `sinnernpc.ride` (default: all).
  Mounting pauses automatic navigation. Enable `steerable` as well for
  experimental WASD steering relative to the rider's view, and jump on the
  ground. It checks the NPC and rider's destination chunks before moving.
  Sneak dismounts normally. Steering depends on entity physics, and the server
  can reject mounting some entity types. Server-side movement has been probed
  for villagers and mannequins; real-client riding has not been tested.
- `/snpc flag <sitting|sheared|powered|chested|angry> <on|off>` sets a
  type-specific property on supported NPCs: sitting for sittable animals,
  sheared for sheep and bogged, powered for creepers, chested for chest-carrying
  horses, and angry for wolves. An angry wolf does not acquire targets: NPC
  targeting is suppressed. `saddled` applies to pigs and striders, `shivering`
  to striders, and `nectar` and `stung` to bees. Turn incompatible flags off
  before changing type.
- Additional type-specific flags are `goat_left_horn`, `goat_right_horn`,
  `goat_screaming`, `turtle_has_egg`, `ocelot_trusting`, `bat_awake`,
  `fox_crouching`, `fox_sleeping`, `polar_bear_standing`,
  `zombie_arms_raised`, `hoglin_zombification_immune`, `hoglin_huntable`,
  and `armor_stand_visible`, `armor_stand_arms`, `armor_stand_baseplate`,
  `armor_stand_small`, and `armor_stand_marker`. Marker armor stands have no
  normal interaction hitbox; select them by name. Some animation states can
  change as the entity ticks.
- `/snpc property <property> <value|clear>` configures additional mob
  properties. Supported properties are `sheep_color`, `collar_color`,
  `horse_color`, `horse_style`, `rabbit_type`, `fox_type`, `parrot_variant`,
  `panda_main_gene`, `panda_hidden_gene`, `axolotl_variant`, `llama_color`,
  `fish_body_color`, `fish_pattern_color`, `fish_pattern`, `salmon_variant`,
  `mushroom_cow_variant`, `pufferfish_puff` (0–2), and `slime_size` (1–64),
  plus registry-backed `villager_profession`, `villager_type`, `cat_variant`,
  `wolf_variant`, `frog_variant`, `pig_variant`, `cow_variant`,
  `chicken_variant`, `zombie_nautilus_variant`, and sound variants for cats,
  wolves, pigs, cows and chickens (`cat_sound_variant`, `wolf_sound_variant`,
  `pig_sound_variant`, `cow_sound_variant`, `chicken_sound_variant`). Also
  supported are `sniffer_state`, `llama_strength` (1–5), `villager_level`
  (1–5), `villager_experience` (nonnegative), and `anger_ticks` (nonnegative,
  for bees and zombified piglins). Anger naturally wears off and does not
  enable NPC targeting. Villager level changes do not generate trades.
  Armor stands also support `armor_stand_body_pose`, `armor_stand_head_pose`,
  `armor_stand_left_arm_pose`, `armor_stand_right_arm_pose`,
  `armor_stand_left_leg_pose`, and `armor_stand_right_leg_pose`: enter three
  comma-separated finite angles in degrees, such as `30,0,-15`.
  Registry values accept
  namespaced keys such as `minecraft:plains`, including available datapack
  entries. Tab completion shows properties and values for the selected type.
  `/snpc property list` shows saved overrides. Settings persist; `clear`
  removes an override and restores the default on the next spawn. Clear
  incompatible overrides before changing NPC type.
  Other mob-specific properties and Citizens traits are not yet supported.
- `/snpc gear <hand|offhand|head|chest|legs|feet> [clear]` copies your held
  item to that slot without consuming it. An empty hand or `clear` removes
  the item. The NPC must be loaded and support the slot; gear is persistent.
- `/snpc walk` walks a loaded mob or player-model NPC to your current position
  using Paper pathfinding. Player models use a temporary hidden pathfinding mob
  in an active, ticking chunk. One-off destinations and current positions are not saved;
  the NPC returns to its saved spawn on chunk unload or restart.
- `/snpc wander here <radius>` sets your current position as the anchor and
  enables wandering within a horizontal radius of 1–32 blocks. The saved spawn
  and current NPC position must both be inside that circle. Paths are checked
  against the boundary and loaded chunks; wandering pauses if the NPC or its
  pathfinder leaves the area. `/snpc wander stop` removes the setting;
  `/snpc wander start` resumes after a manual walk, route or ride paused it.
  Settings persist across restarts. Routes and one-off walks can leave the
  wander area; wandering resumes on respawn unless stopped.
- `/snpc route add [delay-ticks]` adds your current location as a waypoint;
  repeat to build a route. The optional delay is 0 to 1,728,000 ticks (24 hours).
  `/snpc route mode loop` wraps back to the first point;
  `/snpc route mode reverse` walks back and forth. `/snpc route list` shows
  numbered points, `/snpc route remove <number>` removes one, and
  `/snpc route clear` removes all points.
  `/snpc route stop` pauses it until `/snpc route start` or the NPC respawns.
  Points must be in the NPC's world; a route can have up to 128 points.
  Routes persist, but current progress does not. If pathfinding fails, the
  route stops and logs a warning. `/snpc walk` also pauses the route.
  Other waypoint triggers are not supported.
- `/snpc guide connect <first> <second>` links two numbered route waypoints
  bidirectionally; repeat to build a graph. `/snpc guide disconnect <first>
  <second>` removes a link, `/snpc guide list` lists links, and `/snpc guide
  clear` removes links without deleting the waypoints. `/snpc guide go <number>`
  travels from the nearest linked waypoint (or the destination itself) along
  the fewest graph edges, honoring waypoint delays. It stops on an unreachable
  path or unloaded waypoint or path segment; SinnerNPC does not explicitly
  request chunk loads. `/snpc guide stop` stops
  a guided journey. Links persist, but journeys do not resume after respawn;
  the NPC's usual route or wandering can resume instead.
  Deleting a route waypoint removes its links and renumbers the rest.
  `/snpc flag guide_only on` prevents the linear route from starting
  automatically on spawn; explicit `/snpc guide go` and `/snpc route start`
  remain available. Disabling the flag takes effect on the next spawn.
- `/snpc remove` removes the NPC.
- `/snpc center` saves the center of the NPC's current block as its spawn,
  preserving height and facing. If unloaded, its saved position is used.
  Passengers must dismount first; wander boundaries still apply.
- `/snpc server <server|clear>` configures or clears a BungeeCord-compatible
  proxy destination. The server name must exist on the proxy. Enable BungeeCord
  messaging compatibility on Velocity. Riding takes precedence unless the
  player sneaks; a configured server takes precedence over the click command.
  The proxy provides no delivery or connection confirmation to this plugin.
- `/snpc despawn` removes the visible NPC without deleting its data.
  `/snpc spawn` enables it again; it appears when its spawn chunk is loaded.
- `/snpc copy <new-name>` duplicates the selected NPC and supported settings
  at its saved spawn, with a new UUID. Players automatically select the copy.
  Players must select the source first; console must specify the source name or UUID.
- `/snpc type <type>` changes the entity type and respawns it if enabled.
  Clear incompatible skin, age or route settings first; they are not discarded.
- `/snpc tp` teleports you to the NPC (or its saved spawn if unloaded).
  `/snpc tphere` moves its saved spawn to you and respawns it if enabled.
  Clear its route first to move it to a different world.
- `/snpc hologram <text|clear>` sets or removes the DecentHolograms text.
  Text is saved even if DecentHolograms is unavailable.
- `/snpc action <command|clear>` sets or removes the click command. It runs as
  the clicking player, with `%player%` replaced by their name, and remains
  subject to that player's permissions.

- `/snpc menu` opens the optional BetterGUI admin menu; without BetterGUI it
  opens the built-in paginated NPC list. `/snpc listmenu` always opens that
  list, where clicking an NPC teleports you to its saved spawn location.
- `/snpc edit [name|id]` opens the selected NPC's built-in editor. It controls
  visibility, spawning, look mode, flags, equipment and basic route actions.
  For flags, left-click turns the setting on and right-click turns it off.
  Equipment buttons copy the held item on left-click (an empty hand clears it)
  or clear the slot on right-click.

### Plugin interaction API

Other Bukkit plugins can listen for `dev.sinnernpc.api.NpcInteractEvent`, fired
once for a main-hand NPC interaction before riding, proxy transfer, or the click
command. It exposes the NPC UUID, selection name, player, and hand; cancelling
it suppresses the built-in action. This is an in-process API, not an external
bot connection or ticket system. A separate trusted integration is needed to
forward events to a bot.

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
Newly generated menus include an editor button; add a button running
`sinnernpc:sinnernpc edit` to an existing customized BetterGUI menu if desired.

NPCs persist across restarts and are spawned only while their chunks are loaded.
Vault is optional; its economy and permission providers are looked up
independently. No current NPC features require either provider.

## Importing from Citizens

**This is a partial migration, not a Citizens replacement.** Do not remove
Citizens or its add-ons until you have checked every imported NPC on a test
server. Citizens scripts, click commands, advanced waypoint routes, inventory metadata,
traits and add-on behaviors are not automatically reproduced. Citizens can
also store data in NBT and in other plugins' files; this importer reads only the
standard YAML save and does not back up those other files.

1. Back up the entire server, including Citizens, add-on data and SinnerNPC.
   Save Citizens' NPCs and copy `plugins\Citizens\saves.yml` to
   `plugins\SinnerNPC\citizens-import\saves.yml`. Create the directory if needed.
   Saves larger than 32 MiB are not accepted.
2. Ensure every referenced world is loaded. Run
   `/snpc migrate citizens preview` and read the generated report. Preview
   changes no NPCs. Missing worlds, unsupported types, invalid
   records and UUID collisions are skipped. Existing NPCs are never overwritten.
3. Disable Citizens to prevent duplicate entities. Once you understand the
   limitations, run `/snpc migrate citizens import --partial`. The exact source
   bytes are backed up under `citizens-import\backups` before SinnerNPC data is
   saved. The original source file is not altered. Review the report and rebuild
   unsupported behaviors manually; the source backup does not activate them.
4. Verify the NPCs, their equipment and skins in game. Importing the same NPC
   UUID again is skipped; it does not update an existing SinnerNPC.

The importer preserves Citizens NPC UUIDs where present, and imports NPC spawn
state, names, supported types, positions, simple equipment, supported skin
references or signed textures, and an approximation of 5- or 32-block look
tracking, boolean nameplate visibility, glow/silence/collision flags, age settings
for ageable mobs, explicitly saved sheep color and sheared state, bat awake state,
armor-stand boolean settings and valid poses, and linear waypoint routes with delay
triggers and optional reverse mode. Routes with other triggers, unrecognized
legacy delay fields, direct-line movement, unsupported providers or fields
are not imported. Guided destination and helper points are imported for manual
journeys, with links approximated only when Citizens saved an explicit distance.
The report identifies destination indices and omitted behaviors; Citizens'
automatic random destination selection is not migrated. Imported paths are
approximate and can stop if Paper cannot find a route. Duplicate selection names receive
a suffix while the display name is retained. Complex equipment, hover-only nameplates,
commands, advanced pathing, extra location
settings, random/per-player look options, ownership, and other metadata are
reported but not applied. Signed skin texture data is passed through; SinnerNPC
does not validate Mojang signatures. Original data is retained in the backup,
not made functional by being archived.

Install [DecentHolograms 2.10.2](https://github.com/DecentSoftware-eu/DecentHolograms/releases/tag/2.10.2)
for holograms on 26.3. The integration creates temporary holograms for loaded
NPCs and moves them with the NPC; it removes them on unload or shutdown.
DecentHolograms is optional and is distributed separately under GPL-3.0.
