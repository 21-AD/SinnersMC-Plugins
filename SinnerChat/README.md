# SinnerChat

SinnerChat is a Paper 26.3 chat plugin built for Java 25. It replaces Paper's normal player-chat rendering when `chat.force-default` is enabled.

## Install

1. Build the plugin (see below), or obtain a built SinnerChat JAR.
2. Put the JAR in the server's `plugins` directory. Vault and SinnerCred are required for paid color purchases; BetterGUI and PlaceholderAPI are optional.
3. Start or restart the server, then edit `plugins/SinnerChat/config.yml`. Run `/sinnerchat reload` to apply configuration changes.

## Build

Run the build with Gradle 9.2.1 or newer and Java 25:

```powershell
gradle build
```

The plugin JAR is written to `build/libs/SinnerChat-0.1.0.jar`. Run `gradle test` for the automated tests. The combined [runtime-check](../runtime-check/README.md) starts both plugins on an isolated server but does not install optional integrations.

On pushes to `main` that change the plugin build or source, GitHub Actions copies the built jar to `Update/SinnerChat.jar`.
The SinnerChat update workflow also posts an embed announcement to Discord when the repository Actions secret `DISCORD_WEBHOOK_URL` is configured.

## Formatting

Chat templates, prefixes, and suffixes use MiniMessage. Hex colors, gradients, rainbow colors, and text decorations are supported. Player message formatting is controlled by `chat.allow-player-formatting`.

The `chat.format` template supports `<prefix>`, `<player>`, `<message>`, and `<suffix>`. For example, `<#ff8800>text</#ff8800>` uses a hex color and `<gradient:#ff0000:#0000ff>text</gradient>` creates a gradient. Configured chat templates, default prefixes/suffixes, and resource-pack prompts also accept Minecraft legacy codes such as `&c`, `&l`, and hex forms `&#ff8800` or `&x&f&f&8&8&0&0`. Quote YAML values containing ampersands. SinnerCred's `ChatMessages.yml` configures SinnerCred messages only; SinnerChat command responses are not configured there.

Admin commands:

```text
/sinnerchat prefix set <online-player> <MiniMessage>
/sinnerchat prefix clear <online-player>
/sinnerchat suffix set <online-player> <MiniMessage>
/sinnerchat suffix clear <online-player>
/sinnerchat reload
```

Prefix and suffix profiles are saved in `plugins/SinnerChat/profiles.yml`. Target players must be online or cached. The `sinnerchat.admin` permission is required for these commands.

## Chat Colors

Set `chat.default-color` to the free color ID. Additional entries under `chat-colors` define a display name, hex color, `cost-credits`, and optionally `cost-coins`. Players can use:

```text
/chatcolor list
/chatcolor current
/chatcolor buy <color> [credits|coins]
/chatcolor enable <color>
```

Selected and unlocked color IDs are saved with each player's chat profile. `/chatcolor buy <color>` defaults to Credits. Specify `coins` to use the configured `cost-coins`; colors without that price cannot be bought with Coins. The bundled example prices use a 1:1 numeric ratio, which can be changed per color; no currency conversion occurs. Add `cost-coins` to existing custom colors to enable the option.

An entry can use `gif: <name>` instead of `hex` or `gradient` to animate the chat text with a GIF palette. Each GIF frame is reduced to its average visible color; the custom client resource pack animates that color over every character. To add a GIF, put the file in `plugins/SinnerChat/gifs` and add a named color entry:

```yaml
chat-colors:
  my-color:
    display-name: "&bMy Color"
    gif: my-color
    cost-credits: 0
    cost-coins: 0
```

The `gif` value is the GIF filename without `.gif`. Run `/sinnerchat gif generate` after adding or replacing a GIF, then host the generated ZIP at a URL reachable by clients. Players can unlock a custom color with `/chatcolor buy my-color` and select it using `/chatcolor enable my-color`. GIF colors take precedence over `gradient` and `hex` when more than one is present.

Fresh configs use the free `white` color by default. The animated `ember` color remains available as a free option, and existing selected defaults are preserved. The bundled color animation is “Color changing gradient rainbow” by FormalDude, from [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Color_changing_gradient_rainbow.gif), licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). SinnerChat scales the GIF into resource-pack textures; the source attribution and license are included in the plugin and in the generated resource pack.

Example color in `config.yml`:

```yaml
chat-colors:
  aqua:
    display-name: Aqua
    hex: "#55FFFF"
    cost-credits: 25
    cost-coins: 50
```

Paid purchases require Vault and SinnerCred. SinnerChat independently discovers SinnerCred-owned providers named by `integrations.credits-economy` and `integrations.coins-economy` (defaults `SinnerCred` and `SinnerCred-Coins`). If the chosen provider is unavailable or rejects the payment, the color is not unlocked. If saving the unlock fails after charging, SinnerChat attempts a refund and logs any refund failure. The balance and profile are separate files, so back up both and note that an unexpected server crash between charging and saving cannot be automatically reconciled.

When BetterGUI is installed, player-side `/chatcolor` or `/chatcolor gui` opens a generated menu at `plugins/BetterGUI/menu/sinnerchat-chatcolor.yml`. The menu contains select and unlock buttons. On an unlock button with both prices, left-click pays Credits and right-click pays Coins. The menu supports up to 26 colors; additional colors remain available through commands. SinnerChat regenerates the file on startup, config reload, and gradient changes, replacing manual edits. Without BetterGUI, `/chatcolor` falls back to the text list and the buy/enable commands remain available.

Staff with `sinnerchat.admin` can add reusable gradient colors with `/chatgradient add <id> <credits> <#hex1> <#hex2> [#hex3...]`, inspect them with `/chatgradient list`, or remove one with `/chatgradient remove <id>`. This command sets only the Credits price: add `cost-coins` to the gradient in `config.yml` and reload to enable Coins. Players then use the normal `/chatcolor buy <id>` and `/chatcolor enable <id>` commands.

When PlaceholderAPI is installed, its placeholders are resolved in the configured chat template and profiles. SinnerChat also provides `%sinnerchat_prefix%` and `%sinnerchat_suffix%`.

## Permissions and data

- `sinnerchat.use` (everyone by default) allows the main chat and color commands.
- `sinnerchat.admin` (operators by default) allows profile management, gradients, GIF generation, and reloads.
- Back up `plugins/SinnerChat/config.yml` and `plugins/SinnerChat/profiles.yml`. The profile file contains prefixes, suffixes, selected colors, and unlocks. Back up SinnerCred balances alongside it when purchases are enabled.

## Extensions

Other plugins can listen for `SinnerChatMessageEvent`, register a `SinnerChatHook` service to resolve placeholders or decorate formatted messages, or register a higher-priority `ChatTransport` service to route messages through a proxy or network transport. The bundled transport only broadcasts to players on the current Paper server; cross-server chat requires a proxy/network bridge.

## Resource Packs And GIFs

Drop `.gif` files in `plugins/SinnerChat/gifs`, then run `/sinnerchat gif generate`. SinnerChat samples the animation, emits a Minecraft 26.3 resource-pack ZIP, maps frames to `<gif:name>` MiniMessage tags and to GIF-backed chat colors, and updates the pack SHA-1 in config. The command reports the ZIP location and hash. `/sinnerchat gif list` lists the generated GIF names. The image tag `<gif:name>` displays the GIF itself; the `gif: name` chat-color config option instead uses each frame's average visible color to color regular text.

Host the ZIP at a publicly reachable HTTPS URL and set `resource-pack.url` so clients receive it. `localhost` refers to each player's own computer, so it only works when the Minecraft client can access the same local web server. Clients must accept/download the server pack to see the animated glyphs and colors. Set `resource-pack.required: true` to disconnect players who reject it. Animated glyphs use a version-specific core text shader override; packs that replace `assets/minecraft/shaders/core/text.fsh` may conflict, and Minecraft updates can require shader adjustments. The generated pack targets format 97.1 (Minecraft 26.3).

The shader reserves colors `#xx01FE` for GIF text palettes and `#FEccii` for GIF glyphs, where `cc` is a generated frame count and `ii` a frame index smaller than that count. Avoid these exact colors in ordinary text while the pack is active.

## Verification

On November 12, 2026, both plugins passed their Gradle tests and an isolated Paper 26.3 / Java 25 server check using the supplied Vault 1.7.4-custom, PlaceholderAPI 2.12.3, and BetterGUI 10.7 JARs. Server-side checks covered both purchase currencies, failed purchases, PlaceholderAPI, loaded menus, and persistence across a restart. Purchases used a simulated player; player-to-player payments and GUI clicks were not tested in-game.