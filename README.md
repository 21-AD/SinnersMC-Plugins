# SinnersMC-Plugins
Storage for "SinnersMC Plugins".

## Plugin projects

- [SinnerCosmeticsSystem](SinnerCosmeticsSystem/README.md) contains the Paper cosmetics plugin and the standalone SinnerAntiDupe service.
- [SinnerNPC](SinnerNPC/README.md) is an independent, early-stage Paper NPC plugin.

## Versions and update checks

The source-backed Sinner plugins check their GitHub `Update/version.txt` manifest asynchronously on startup and log when a newer version is available, including its download link. They do not replace a running JAR automatically.

Each successful GitHub update build advances the minor version by `0.1.0` (for example, `0.1.0` to `0.2.0`). The version in the plugin metadata, stable JAR, GitHub manifest, and Discord announcement is generated from the same Gradle version.

`SinnerCredProxy` currently has no tracked source or update workflow in this repository, and the early-stage `SinnerNPC` does not yet include an update checker.
