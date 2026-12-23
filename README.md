# Horizon LODs

A server-side Fabric mod that lets players on the [Horizon](https://github.com/horizon-rust/horizon) client see far
terrain made by [Distant Horizons](https://gitlab.com/distant-horizons-team/distant-horizons).

- **Horizon players** get the server's Distant Horizons LODs, up to 1024 chunks away. They install nothing.
- **Players with Distant Horizons** are served by Distant Horizons itself, as on any server that has it.
- Everyone else can join as usual.

This is an unofficial project, not affiliated with either.

## Install

You need a Fabric server. Put these in its `mods` folder, each for your Minecraft version:

1. [Fabric API](https://modrinth.com/mod/fabric-api)
2. [Distant Horizons](https://modrinth.com/mod/distanthorizons) 3.4.1 (or a later 3.4.x)
3. The jar for your version from the [releases](https://github.com/Varmite/horizon-lods/releases)

| Minecraft | Jar ends in |
|---|---|
| 26.4, 26.4.1 | `+26.4.jar` |
| 26.3 | `+26.3.jar` |
| 26.2 | `+26.2.jar` |
| 26.1, 26.1.1, 26.1.2 | `+26.1.2.jar` |
| 1.21.11, 1.21.10, 1.21.9, 1.21.8, 1.21.6, 1.21.5, 1.21.4, 1.21.3 | the same version |
| 1.21, 1.21.1 | `+1.21.1.jar` |
| 1.20.6 | `+1.20.6.jar` |

There is no Distant Horizons 3.4.1 for 1.21.7, 1.21.2 or 1.20.5. Before 1.20.2, Minecraft has no step in which the
server could tell Horizon that it has LODs.

**If the server is not on the same Minecraft version as Horizon**, players also need these on the server to join:
[ViaFabric](https://modrinth.com/mod/viafabric) and [ViaVersion](https://modrinth.com/mod/viaversion) for a Horizon
newer than the server, plus [ViaBackwards](https://modrinth.com/mod/viabackwards) for an older one.

**On 26.4.1 only:** Distant Horizons 3.4.1 says it needs exactly 26.4, so Fabric refuses to start it. Copy
[`fabric_loader_dependencies.json`](server-config/fabric_loader_dependencies.json) into the server's `config` folder.

In Horizon, set **LOD Distance** above 0.

## Good to know

- How far players can see is limited by `maxGenerationRequestDistance` in `config/DistantHorizons.toml`, and by each
  player's own LOD Distance.
- Terrain that was never generated appears over the first seconds or minutes, nearest first.
- Builds made far away show up after a rejoin: Horizon does not ask again for terrain it already has.
- ViaVersion has to run on this server, not on a proxy: the mod cannot see the player's version there.
- Requests are held to 100 a second per player, which stays under ViaVersion's default packet limit.
- Modded blocks look like stone or water from afar.
- The last ViaFabric builds for 1.21 to 1.21.10 stop the server when ViaVersion is 5.9 or newer. The jars for those
  versions carry a small fix for that.
- Distant Horizons 3.4.1 reads biomes at the wrong height on 26.4, so the mod corrects that. LODs saved before the mod
  was installed keep the wrong biomes until you delete `DistantHorizons.sqlite` in each dimension's `data` folder;
  they are then generated again.
- The mod uses Distant Horizons' internal code, so a new version of it may need a new version of this mod.

## Build

Needs Java 25. This builds the jar for every Minecraft version; `./gradlew :26.3:build` builds one.

```
./gradlew build
```

The jars are in `versions/<version>/build/libs`.

## License

[MIT](LICENSE). Distant Horizons and Horizon have their own licenses; neither is included here.
