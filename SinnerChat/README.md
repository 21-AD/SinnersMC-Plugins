# SinnerChat

SinnerChat is a Paper 26.3 chat plugin built for Java 25. It replaces Paper's normal player-chat rendering when `chat.force-default` is enabled.

## Build

Run the build with Gradle 9.2.1 or newer and Java 25:

```powershell
gradle build
```

The plugin jar is written to `build/libs/SinnerChat-0.1.0.jar`.

## Formatting

Chat templates, prefixes, and suffixes use MiniMessage. Hex colors, gradients, rainbow colors, and text decorations are supported. Player message formatting is controlled by `chat.allow-player-formatting`.

Admin commands:

```text
/sinnerchat prefix set <online-player> <MiniMessage>
/sinnerchat prefix clear <online-player>
/sinnerchat suffix set <online-player> <MiniMessage>
/sinnerchat suffix clear <online-player>
/sinnerchat reload
```

Prefix and suffix profiles are saved in `plugins/SinnerChat/profiles.yml`. The `sinnerchat.admin` permission is required for these commands.

## Chat Colors

Set `chat.default-color` to the free color ID. Additional entries under `chat-colors` define a display name, hex color, and `cost-credits` price. Players can use:

```text
/chatcolor list
/chatcolor current
/chatcolor buy <color>
/chatcolor enable <color>
```

Selected and unlocked color IDs are saved with each player's chat profile. Paid color purchases use Vault only when the active provider name matches `integrations.credits-economy` (default `SinnerCred`); this expects SinnerCred's Credits economy, not a Coins balance. If that provider is unavailable, the purchase is refused without charging.

When BetterGUI is installed, player-side `/chatcolor` or `/chatcolor gui` opens a generated menu at `plugins/BetterGUI/menu/sinnerchat-chatcolor.yml`. The menu contains separate select and unlock buttons for each configured color. SinnerChat refreshes it on startup, config reload, and gradient changes. Without BetterGUI, `/chatcolor` falls back to the text list and the buy/enable commands remain available.

Staff with `sinnerchat.admin` can add reusable gradient colors with `/chatgradient add <id> <credits> <#hex1> <#hex2> [#hex3...]`, inspect them with `/chatgradient list`, or remove one with `/chatgradient remove <id>`. Players then use the normal `/chatcolor buy <id>` and `/chatcolor enable <id>` commands.

When PlaceholderAPI is installed, its placeholders are resolved in the configured chat template and profiles. SinnerChat also provides `%sinnerchat_prefix%` and `%sinnerchat_suffix%`.

## Extensions

Other plugins can listen for `SinnerChatMessageEvent`, register a `SinnerChatHook` service to resolve placeholders or decorate formatted messages, or register a higher-priority `ChatTransport` service to route messages through a proxy or network transport. The bundled transport only broadcasts to players on the current Paper server; cross-server chat requires a proxy/network bridge.

## Resource Packs And GIFs

Drop `.gif` files in `plugins/SinnerChat/gifs`, then run `/sinnerchat gif generate`. SinnerChat samples the animation, emits a Minecraft 26.3 resource-pack ZIP, maps frames to `<gif:name>` MiniMessage tags, and updates the pack SHA-1 in config. The command reports the ZIP location and hash.

Host the ZIP at an HTTPS URL and set `resource-pack.url` so clients receive it. Set `resource-pack.required: true` to disconnect players who reject it. Animated glyphs use a version-specific core text shader override; packs that replace `assets/minecraft/shaders/core/text.fsh` may conflict, and Minecraft updates can require shader adjustments. The generated pack targets format 97.1 (Minecraft 26.3).