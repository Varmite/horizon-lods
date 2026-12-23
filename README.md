# Horizon LODs

A server-side Fabric mod that lets players on the [Horizon](https://github.com/horizon-rust/horizon) client see far
terrain made by [Distant Horizons](https://gitlab.com/distant-horizons-team/distant-horizons).

- **Horizon players** get the server's Distant Horizons LODs, up to 1024 chunks away. They install nothing.
- **Players with Distant Horizons** are served by Distant Horizons itself, as on any server that has it.
- Everyone else can join as usual.

This is an unofficial project, not affiliated with either.

## Install

You need a Fabric server on Minecraft 26.4 or 26.4.1. Put these in its `mods` folder:

1. [Fabric API](https://modrinth.com/mod/fabric-api)
2. [Distant Horizons](https://modrinth.com/mod/distanthorizons) 3.4.1 (or a later 3.4.x)
3. `horizon-lods-1.0.0.jar` from the [releases](https://github.com/Varmite/horizon-lods/releases)

**On 26.4.1 only:** Distant Horizons 3.4.1 says it needs exactly 26.4, so Fabric refuses to start it. Copy
[`fabric_loader_dependencies.json`](server-config/fabric_loader_dependencies.json) into the server's `config` folder.

In Horizon, set **LOD Distance** above 0.

## Good to know

- How far players can see is limited by `maxGenerationRequestDistance` in `config/DistantHorizons.toml`, and by each
  player's own LOD Distance.
- Terrain that was never generated appears over the first seconds or minutes, nearest first.
- Builds made far away show up after a rejoin: Horizon does not ask again for terrain it already has.
- Players on another Minecraft version work through ViaVersion when it runs on this server. On a proxy it does not:
  the mod cannot see the player's version there.
- Requests are held to 100 a second per player, which stays under ViaVersion's default packet limit.
- Modded blocks look like stone or water from afar.
- Distant Horizons 3.4.1 reads biomes at the wrong height on 26.4, so the mod corrects that. LODs saved before the mod
  was installed keep the wrong biomes until you delete `DistantHorizons.sqlite` in each dimension's `data` folder;
  they are then generated again.
- The mod uses Distant Horizons' internal code, so a new version of it may need a new version of this mod.

## Build

Needs Java 25.

```
./gradlew build
```

The jar is in `build/libs`.

## License

[MIT](LICENSE). Distant Horizons and Horizon have their own licenses; neither is included here.
