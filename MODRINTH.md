# Modrinth listing metadata

These are project-page and version settings, not a file that Modrinth imports
from the JAR. The JAR separately contains `META-INF/neoforge.mods.toml`.

| Field | Value |
| --- | --- |
| Project name | Terrain Place |
| Suggested slug | terrainplace |
| Project type | Mod |
| Summary | Place structures on actual custom terrain instead of seed-predicted heights, with an undo command. |
| Category | Utility |
| Environment | Server-side; usable in single-player |
| Client installation | Optional; needed locally for single-player, not for joining a server running the mod |
| Server installation | Required for the command on a dedicated server |
| License | MIT |
| Source | https://github.com/CaptainHaddock2016/terrainplace |
| Issues | https://github.com/CaptainHaddock2016/terrainplace/issues |
| License URL | https://github.com/CaptainHaddock2016/terrainplace/blob/main/LICENSE |
| Version number | 1.0.1 |
| Version title | Terrain Place 1.0.1 — NeoForge 1.21.1 |
| JAR Minecraft version range | 1.21.1 and later, no upper limit |
| Modrinth version selection | 1.21.1 build target; add individual later versions after validating them |
| Loader | NeoForge |
| Required loader version | 21.1.93 and later, no upper limit |
| Java | 21 |
| Primary file | terrainplace-1.0.1.jar |
| Additional mod dependencies | None; any mod supplying a requested structure must be installed separately |

## Description

Terrain Place adds `/placeterrain structure` for custom maps, including worlds
made with WorldPainter. It uses the terrain currently in the world to position
structures, helping avoid floating or buried buildings caused by the vanilla
command using seed-predicted terrain.

Install the JAR in your NeoForge server's `mods` folder, or your NeoForge client
for single-player. The metadata allows Minecraft 1.21.1+ and NeoForge 21.1.93+ with no upper
limits. The build targets Minecraft 1.21.1 / NeoForge 21.1.93 and Java 21. Later
versions have not been verified and may require code changes or newer Java. Players joining a server do not need the mod on their client.

With operator permissions or single-player cheats enabled:

```text
/placeterrain structure minecraft:desert_pyramid ~ ~ ~
/placeterrain structure minecraft:village_plains ~ ~ ~ 10
/placeterrain undo
```

The optional size argument (1–20) controls jigsaw depth; individual structures
can impose a smaller overall distance limit. Modded structures require their
providing mods to be installed.

Placement can still look awkward on steep or unusual terrain. Back up your world
first. Undo retains up to eight placements per dimension until restart; very
large placements are not retained. It restores block states, not original
block-entity contents such as items in chests.

## Disclosures and publication notes

This listing text and the September 2026 metadata update were prepared with AI
assistance. Apply Modrinth's **Contains AI-generated content** disclosure when
using this text; it does not establish the authorship of the earlier code.
Accurately include any other AI involvement in the project. Modrinth separately
restricts public listing of primarily or entirely AI-generated projects; a
metadata update alone cannot establish eligibility.

Use actual in-game screenshots if adding a gallery or icon; do not use
AI-generated images. Specify actual additional mod dependencies per version if
any are introduced. This metadata update does not represent in-game testing or
Modrinth approval.

Sources checked September 8, 2026:

- https://modrinth.com/legal/rules (description, metadata, dependencies, disclosures)
- https://docs.modrinth.com/api/operations/modifyproject/ (project fields)
- https://support.modrinth.com/en/articles/16551575-disclosure-and-usage-of-ai
