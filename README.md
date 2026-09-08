# Terrain Place

A small NeoForge mod that adds **`/placeterrain`** which acts as an alternative to the
vanilla '/place' command for custom terrain (e.g. WorldPainter-generated worlds)

The Vanilla `/place` command uses Minecraft's ChunkGenerator for the height map of
the area where the structure is to be placed, and in turn the ChunkGenerator calculates
this heightmap based on the world seed. However, for custom terrain the heightmap is modified
so using `/place` will result in either floating or underground structures. This mod overrides
the ChunkGenerator's heightmap calculations and instead takes a snapshot of the actual terrain.
`/placeterrain` reads the **loaded terrain heightmap** instead of the seed, so the
structure wraps onto the real surface (crudely).

**WARNING: This method is by no means perfect and can result in awkward structure placements.
For this reason, a `/placeterrain undo` command exists to undo structure placements (up to the last 8)**

## Usage

```
/placeterrain structure <structure_id> [pos] [size]
```

- `<structure_id>` is any currently loaded structure registry id (e.g. `minecraft:village_plains` or `terralith:fortified_village`),
- `[pos]` is optional target block position (defaults to the block where the user is standing).
- `[size]`, optional `1`–`20`. For **jigsaw structures** this is
  the jigsaw "max depth": how far the structure expands from its start. Most villages
  default to ~6. Ignored for non-jigsaw structures. The actual spread is still
  capped by the structure's own `max_distance_from_center`, so very large values stop
  growing once that radius is reached. Most of the time, the `max_distance_from_center`
  overrides this so don't expect it to work for most structures.

`/placeterrain undo` reverts the most recent placement in the current dimension, restoring
the previous block states. Original block-entity data (such as chest contents) is not preserved. It keeps the last 8 placements per dimension,
so you can undo repeatedly. History is in-memory only — it's cleared on server restart,
and very large placements aren't kept.

### Examples

```
/placeterrain structure minecraft:desert_pyramid ~ ~ ~
/placeterrain structure minecraft:village_plains ~ ~ ~ 10        # a big plains village
```

## Build

Targets **Minecraft 1.21.1 / NeoForge 21.1.x**, Java 21, built with ModDevGradle.

```bash
./gradlew build
```

## Porting to another Minecraft version

The only version-sensitive code is the block of generator forwarding methods at the bottom of
[`TerrainAwareChunkGenerator`](src/main/java/com/example/terrainplace/gen/TerrainAwareChunkGenerator.java)
(`applyCarvers`, `buildSurface`, `fillFromNoise`, etc.). They are never called by the
command, but `ChunkGenerator` requires them to be implemented. If you bump the version and
the build complains there, align those signatures with the new `ChunkGenerator`. Most of the
height logic and command should carry over unchanged.

## Known limitations

- This mod reads the **runtime** heightmap, so it reflects only whatever is currently in the world,
  including player-placed blocks and trees. For most structures `WORLD_SURFACE` is what you
  want; if a structure looks like it's sitting one block too high in a forest, that's the
  heightmap counting leaves.
## Installation and compatibility

The metadata permits Minecraft Java **1.21.1 and later** and **NeoForge 21.1.93
and later**, with no upper version limit. The mod is compiled against Minecraft
1.21.1 / NeoForge 21.1.93 using Java 21; later versions are allowed but have not
been verified and may require code changes or a newer Java runtime. Other loaders
are not supported. Put the release JAR in the `mods` folder of your NeoForge server,
or your NeoForge client for single-player. In multiplayer, the command runs on
the server; players do not need this mod installed on their clients. Commands
require operator permission level 2 (or cheats enabled in single-player).

Back up your world before placing structures. Undo history is limited to eight
placements per dimension, is lost on restart, and excludes very large placements.
Undo does not restore original block-entity contents.

## Links and license

- [Source](https://github.com/CaptainHaddock2016/terrainplace)
- [Report an issue](https://github.com/CaptainHaddock2016/terrainplace/issues)
- [Downloads](https://github.com/CaptainHaddock2016/terrainplace/releases)
- [MIT license](LICENSE)
- [Modrinth listing metadata and publishing notes](MODRINTH.md)
