# Changelog

## 1.5.0

### Added

- Creatures in structures: a creature place in a template lets creatures arrive when a player comes near. They come once, again until a total is reached, or without an end. An author chooses groups by weight, NBT data, riders, the most alive at a time and the wait.
- Creatures get the stats that their own mod and the pack give them, as if the game had made them.
- Structures without code: a pack maker or player adds a building with files in `config/structureabstractions/templates/`. See the guide `docs/structures-without-code.md`.
- Loot tables of a pack in the same folder, for every world.
- Loot changes: a small file gives other loot to the chests of any structure that this library places, also one from a mod.
- Commands `files`, `files check` and `creatures stop <id>`; `capture ... creatures` saves the living creatures of a building; `declare` knows creature places.
- Config option `general.structureCreatures` turns all of these creatures off.

### Changed

- `inspect` shows the creature places of a structure and what each still waits for.
- A very long line of a command answer is cut in the chat. The server log has the whole line.

### Compatibility

- Tested on Cleanroom 0.7.21-alpha.
- **[Balance Kit](https://www.curseforge.com/minecraft/mc-mods/balance-kit)** - its changes of health and other stats count for creatures of structures. Tested with 1.0.0.
- **[Scaling Health](https://www.curseforge.com/minecraft/mc-mods/scaling-health)** - its difficulty raises the health of creatures of structures. Tested with 1.3.42.
- **[Ice and Fire: RotN Edition](https://www.curseforge.com/minecraft/mc-mods/ice-and-fire-rotn-edition)** - its dragons get the health of its config file, also when they are older than 125 days. Tested with 2.1.0.
- The API only adds to that of 1.4.0.
- Worlds saved by 1.0.0 to 1.4.0 load unchanged. When a mod adds creatures to its structures later, only new structures get them.
- 1.4.0 can open a world of 1.5.0 again. Creatures that already came stay, but 1.4.0 forgets the numbers of creature places in land that it saves. It does not know structure files: finished structures from files stay, and half built ones stop. After a new update to 1.5.0, `resolve retry <id>` finishes them. A mod that needs the new API, or a sidecar file of format 3, does not work with 1.4.0.

### Known Issues

- After a crash, a creature that just walked into another chunk can be there twice or be gone.
- A maximum health that an author writes for a slime or a magma cube does not stay after its land loads again. The game counts it from the size.
- A game attribute stops at 1024, so a dragon with 1000 health and a doubling from another mod gets 1024, unless a mod raises that limit.
- The limits of 1.4.0 with gateways of the End, dungeons of the Aether and trees in front of a tunnel stay.

## 1.4.0

### Added

- Structures in the Nether and the End, for types that name them: `allowDimensions(-1)` or the new `allowDimensionTypes("the_nether")`. Existing types without a list stay out.
- Tested in [the Aether](https://www.curseforge.com/minecraft/mc-mods/aether) 1.5.4.1. New setting `avoidStructures` for structures of other mods by name; it holds the Aether's silver and gold dungeons.
- New kinds: cave floor (`caveFloor`), ceiling (`ceiling`), ship (`ship`), coast (`coast`) and mountain side (`mountainSide`).
- Ways into underground structures: `cavePath` and `surfacePath`, with `waySize` and `wayLining`.
- Bridges (`bridge`) that take the length of the gap, and dungeons of random rooms (`randomRooms`).
- `softSlope()`: a slope beside a ground structure where its floor stands higher than the land.
- Doors and a front in the sidecar file, format 2: `declare <name> door` and `declare <name> front`.
- Adapters for [Natura Legacy](https://www.curseforge.com/minecraft/mc-mods/natura-legacy) (redwoods), [BetterNether: RotN Edition](https://www.curseforge.com/minecraft/mc-mods/betternether-rotn-edition), [Unseen's Nether Backport](https://www.curseforge.com/minecraft/mc-mods/unseens-nether-backport), [End Expansion](https://www.curseforge.com/minecraft/mc-mods/end-expansion-the-lamented-islands), [Unseen's Dungeon Additions](https://www.curseforge.com/minecraft/mc-mods/unseens-dungeon-additions), [Realistic Terrain Generation Plus](https://www.curseforge.com/minecraft/mc-mods/realistic-terrain-generation-plus) (springs and ponds) and [Biomes O' Plenty](https://www.curseforge.com/minecraft/mc-mods/biomes-o-plenty) (lakes and quicksand).

### Changed

- Clouds of the Aether and very thin floating land no longer count as ground, so types can take other spots there than in 1.3.0.

### Fixed

- On land of Realistic Terrain Generation Plus, a spring could stop an underground structure half built. In a test with 1.3.0 this happened to 5 of 33.
- A chest that a mod fills at a marker could stay empty when the world was saved before a large structure was finished, for example at a server stop. Chests that are already empty in a world stay empty.
- A lake or quicksand pit of [Biomes O' Plenty](https://www.curseforge.com/minecraft/mc-mods/biomes-o-plenty) could stop a structure on the ground half built. The same could happen with a pond of Realistic Terrain Generation Plus in a world of another type.
- A branch of a tree whose logs have a block class of their own, such as those of Natura Legacy, counted as ground and could stop a building half built.
- A tree that another mod sets with its trunk into the ground no longer leaves a structure half built. With Realistic Terrain Generation Plus in an overworld of another world type, this happened to 6 of 35 structures of 32 by 32 in the test worlds. The same holds for a tree above an underground structure.
- A boulder that another mod sets on the ground after the spot is chosen no longer leaves a structure half built when the land under it is good. Part of the boulder can stay inside the structure where the template does not clear the space.
- A tree or a patch of gravel that breaks the thin roof of a cave under a structure on the ground no longer leaves it half built. The library builds over the hole.

### Compatibility

- Tested on Cleanroom 0.7.21-alpha, with the same builds of the older supported mods as 1.3.0.
- The API only adds to that of 1.3.0. A mod that switches over `PlacementMode` or `RejectionReason` can meet the new values.
- Worlds saved by 1.0.0 to 1.3.0 load unchanged. 1.3.0 can open a dimension again as long as it has none of the new things. If a mod requested one of them, 1.3.0 places nothing in any dimension.

### Known Issues

- In the End, a gateway or a small floating island of the game can damage a structure.
- The Aether's bronze dungeon, and the platinum dungeon of [Lost Aether Content](https://www.curseforge.com/minecraft/mc-mods/aether-lost-content), can cut into a structure.
- A tree or a boulder can come in front of a tunnel or a gate in a mountain side after the spot is chosen.
- Trees and boulders of Realistic Terrain Generation Plus can replace a few blocks of a structure that is already built.
- The fire that burns by itself in the Nether can burn wood of a structure.
- Slow redstone in a ship, or in rooms of a coast below the water, can let the sea in while the structure is not finished.
- The README states how long one decision can take for each size, also in the End, in the Aether and with RTG. The old number for RTG was too low.
- The known issues of 1.3.0 are still there.

## 1.3.0

### Added

- Sky structures: `sky(minY, maxY)` places a structure type in the air, with `skyFreeDistance` free blocks below it (32 by default). They are never above a village, temple, mansion or ocean monument, or above a recorded structure of a supported mod, and world generation keeps them 32 columns away from the world spawn. New rejection reason: `spawn`.
- Islands: `island()` places a structure type in the sea and fills the water below it down to the sea floor, with `waterDepth` and `islandFill`. They also fit in frozen oceans.
- Structure types up to 128 by 128 columns, 64 by 64 before. Above 64 columns the default ground variation is 8 and the default foundation depth 10. Template capture allows the same size.
- `TypeStatus.tooBigForRequest()`, and the word `big` at the end of `testplace`.
- `types`, `inspect` and `stats` show the placement mode.

### Changed

- A request may write at most 600,000 blocks: template blocks, cells of `clear` boxes, and the foundation or fill. A bigger one is refused with the new reason `too big`; 1.2.0 tried to build it. `testplace` has the same limit unless you add `big`. World generation has none.
- Structures are built much faster, by requests and by world generation. The light is worked out once for each part. In high places, structures no longer leave wrong light below them.
- Large template files need much less memory when the game starts. A file that is damaged or too large turns off only its own structure type.

### Fixed

- Torches, signs, ladders and other blocks that hang on a wall could fall off where two parts of a large structure meet. Structures that are already built do not change.
- Redstone lamps that are lit and powered in the template were often dark in the world.

### Compatibility

- Tested on Cleanroom 0.7.21-alpha, with the same builds of the supported mods as 1.2.0.
- The API only adds to that of 1.2.0. A mod that switches over `PlacementMode` or `RejectionReason` can meet the new values.
- Worlds saved by 1.0.0, 1.1.0 and 1.2.0 load unchanged. 1.2.0 can open a world again as long as it has no sky structure and no island. After that, older versions place nothing in that dimension.

### Known Issues

- Ore and dirt veins of the game can appear in natural stone of a structure, also in the stone fill of an island, and gravel veins in that of a ground structure. Near the sea floor, sand, clay and gravel can replace dirt and grass. The log then says that later world generation changed the structure. Use bricks, planks or sandstone where this matters.
- Sand or gravel on the sea floor above a cave can fall when an island is built on it. A few blocks of air then lie below the fill. Players see this only from inside the cave.
- When a block of another mod fails while a part is written, `resolve retry` answers that the ground changed. Release that placement.
- The known issues of 1.2.0 are still there.

## 1.2.0

### Added

- Placement on request: a mod can place one structure at a position and rotation that it chooses, with `StructureAbstractionsApi.request`. The rules of world generation apply, except the chance roll, and the whole structure is built before the call returns. `requiredChunks` says which chunks must be there first; a request loads none.
- Each request has a key that the mod chooses. One key starts at most one build in a dimension of a save, also after a restart or a crash. `lookup` says what became of it, with the facts of the placement (`PlacementView`, now with `highestCorner()`, which together with `anchor()` gives the box of the whole turned template) and the position and facing of each marker. When the library cannot prove after a crash that the build finished, the answer is `UNRESOLVED`, and nothing is built again.
- Two refusal reasons, for requests only: `visited` when a player ever had a chunk of the spot in view distance, and `occupied` when a block with saved data, such as a chest or a furnace, is in the structure's space.
- `onlyOnRequest()` for structure types that world generation never places.
- Pack templates: with `packTemplate`, the pack maker provides the template as a file in `config/structureabstractions/templates/`. The files are read when the game starts and checked like those in a jar.
- `typeStatus` says whether a structure type is enabled, and if not, why. `templateMarkers` gives the markers of its templates before anything is placed.
- The command `requests` lists the keys used in a dimension with their answers. `inspect` shows the key of a requested structure.

### Changed

- `testplace` of a structure type with several templates now needs the chunks of every template, not only of the one it places. So it can ask you to stand nearer to the spot than in 1.1.0.
- Messages about a wrong template name its file, or the sidecar file when the fault is there.
- `capture` without `contents` also empties the chests of Colossal Chests, and the crafting grid of the Storage Request Table and the Controller of Simple Storage Network. It no longer names blocks that only hold an empty stack. Capture again what you exported from such blocks with an older version.
- A template with a filled chest of Colossal Chests at a marker is refused at load, as it is for a vanilla chest.

### Compatibility

- Tested on Cleanroom 0.7.21-alpha, with the same builds of the supported mods as 1.1.0.
- The API only adds to that of 1.1.0.
- Worlds saved by 1.0.0 and 1.1.0 load unchanged. Do not open a world with requested structures in 1.1.0 again: 1.1.0 does not know them, so it does not keep other structures away from them. 1.0.0 places no structures in a world saved by 1.2.0.

### Known Issues

- In a few cases the library cannot know that a player was at a spot, and a request there is not refused with `visited`: a short visit under 1.1.0 or older that ended in a crash, and the far edge of a player's view when the server stopped while the player was there.
- Positions and directions that a block of another mod keeps in its saved data still point at the place where the structure was captured. The README shows how a mod can correct them, with Simple Storage Network and Colossal Chests as the example.
- The known issues of 1.1.0 are still there.

## 1.1.0

### Added

- Structure types up to 64 by 64 columns. A type wider than 16 columns gets larger default terrain limits: up to 32 columns, ground variation 4 and foundation depth 6; up to 64 columns, ground variation 6 and foundation depth 8.
- An underground placement mode for structure types: `underground(minY, maxY)`, with `undergroundShell` and `undergroundCover`, and the rejection reason `cave`.
- `PlacementView.partsBuilt()` and `PlacementView.partsPending()`. No API method returns a `PlacementView` yet.
- Structure types wider than 16 columns generate: each candidate is decided once, with the ground of chunks not generated yet read from a preview of the world's own generator, reserved whole, and built one part per population area as each area populates. A part is checked before it is written; a player's or an explosion's change in its space, a supported mod's structure recorded in its space since the plan, or ground outside the type's limits, suspends the placement. A candidate too close to a recorded supported mod's structure is refused before its ground is read. A test placement of such a type is checked in the same order as generation: dimension, biome, supported mods' structures, spacing and vanilla structures before the ground. Markers are handed off once when the last part is built, or when their chunk next loads.
- The game's lakes and springs are kept out of the chunks around a structure built in parts, while it exists.
- Underground structure types generate: each candidate is decided once and tries every anchor height of its range, from a seeded start, until its structure space, shell and cover are all solid ground (bedrock counts as solid; cobblestone, mossy cobblestone, bone blocks and spawners do not, since dungeons and fossils are made of them). It is refused with `liquid` or `cave` when no height fits. It keeps 8 blocks below villages and temples, measured from their deepest possible floor. No other structure of the library is placed in its shell or cover, whatever the types' spacing. It is built one part per population area, and a part whose ground has opened since the plan suspends the placement.
- Candidates of structure types wider than 16 columns and of underground types are ranked by their seeded chance roll. Of two such candidates that cannot both be reserved where they would stand, the lower-ranked one is refused with `spacing` when the higher-ranked one passes its own dimension, biome, ground and vanilla structure checks there, so in most cases exploration order does not decide between them.
- The game's lakes, lava lakes, dungeons, springs, fossils and gravel veins are kept out of an underground structure's space, shell and cover, while it exists. The other ores are not.
- Test placement of structure types wider than 16 columns, and of underground types, built at once.
- `stats` shows in how many chunks the game was stopped from trying to place dungeons, fossils and gravel veins near underground placements. Lakes and springs are counted with those kept away from every structure built in parts.
- With detailed logging on, the line for a supported mod's structure that is cancelled names the library placement it would meet, and for a placement built in parts how many of its parts are built.
- `inspect`, `stats` and `suspended` show the parts of placements built in parts; `debug verify <id|all>` compares a placement's template blocks with the world.
- `resolve retry` works for a suspended structure built in parts: with the chunks of its parts loaded, it checks the stopped part again on the real blocks, and the parts whose chunks populated while it was suspended, and writes them when all pass. A structure with a part not yet built where a player or an explosion changed a block is not retried; release it instead.

### Changed

- `stats` counts each structure's first outcome since the server started once, also when a retry stops it again or completes it, and `unfinished` leaves those structures out. The markers a retry hands off are counted, and a retry's build time is not, whichever server run approved the structure. In 1.0.0 this depended on that run.
- The ground height now passes over fire, as it passes over air. Where fire burns on the ground, a structure can sit one block lower than in 1.0.0.
- The ground height now passes over huge mushrooms, as it passes over trees. In a roofed forest or on a mushroom island, a structure is no longer placed or refused as if a mushroom cap were ground.
- Template capture allows up to 64 by 64 blocks.
- The saved placement records use a new format. Worlds saved by 1.0.0 load unchanged. A world saved by this version cannot be opened again with 1.0.0: 1.0.0 refuses the newer records and places nothing in that dimension.

### Fixed

- When a structure's clear space cut through a tree or a huge mushroom, its top was left floating over the structure. Now the part left above the cut is removed, with the leaves that no log keeps and the vines that hung from what was removed. The library changes only the columns the build writes: during world generation, the population area being populated; for a structure built in one step, its own columns in a test placement, `resolve retry`, or a build finished after a server restart. It also leaves a template's preserve spaces as they are. So a part of the tree beyond those columns or inside a preserve space stays; loose leaves there may then decay, as they do when a player cuts a tree. For a structure built in parts, trees are cut one part at a time, each part in its own population area, also in a test placement or a retry, so loose leaves can stay over a newly built part until the game's leaf decay removes them, once a player is near. A cut tree part that rests on a preserve space also stays, even if it is left floating. A cut top that a log joins to a standing tree stays with that tree. For one build, or one part of a structure built in parts, the library looks at no more than 32,768 blocks of the trees next to its cuts; past that, cut tree parts may be left, and the server log shows a warning.

### Compatibility

- Tested on Cleanroom 0.7.14-alpha, with the same builds of the supported mods as 1.0.0.

### Known Issues

- In mega taiga biomes, the game places its forest rocks after a structure built in parts is planned. A rock on the ground of a part not built yet can put that ground outside the type's limits, and the structure is then suspended unfinished.
- On a superflat world with lakes, lava lakes or dungeons turned on, the game makes those without the events the library uses, so they are not kept out of underground structures or structures built in parts. Such a structure can get water, lava or air in it. When a part finds this before it is built, the structure is suspended. Normal worlds are not affected.
- A lower-ranked candidate (of a structure type wider than 16 columns, or underground) is refused when a higher-ranked one that cannot stand with it passes its own dimension, biome, ground and vanilla structure checks at that moment. The higher-ranked one can still be refused when it is decided itself, before or after: for old terrain, for a third structure nearby, or even by those same checks. Then neither stands. A structure of the library already built where the higher-ranked one would stand can also change whether it counts. In these cases the order in which the world is explored decides which structures stand.
- When writing one part of a structure built in parts fails with an error during world generation, the error is logged and the structure stays unfinished: some of that part's blocks may be written, but the part is not recorded as built, and generation does not try it again. Unless the structure is suspended later for another reason, for example when another of its parts fails its check, it does not complete, and `resolve release` cannot free its space and occurrence slot.
- Rarely, a few leaves of a cut tree stay floating near the edge of a structure and do not decay. On each test route of 35 to 39 structures, this happened at no more than 3 of them, with 1 to 8 leaves at each; the cause is not established for all of them.

## 1.0.0

### Added

- Structure placement for other mods on new terrain: structure types with templates, chance, biome and dimension rules, spacing, column sharing, rotations, occurrence limits, foundations and optional hillside excavation.
- Template sidecar files declaring structure space, clear and preserve spaces, terrain-change space, entrance routes and markers.
- Marker handlers that receive each completed placement's markers once.
- Avoidance of vanilla structures and of land generated before the library was installed.
- Recovery of placements interrupted by a normal server stop, and suspension with operator release or retry when a placement cannot be finished safely.
- Clash reports in the server log when other generation changes a finished library structure.
- Adapters for Additional Structures 2.5.0, Ancient Warfare 2: Tweaked 2.9.20, Castle Dungeons 2.2p1, Chocolate Quest Repoured 2.8.0B, Doomlike Dungeons 1.14.17, Dungeons2 2.1.0, Ice and Fire: RotN Edition 2.1.0 and Recurrent Complex 1.4.8.7. These are the tested versions. With another version or file, an adapter is used when all its hooks fit that version, with a warning in the server log, and turns off with a warning when one does not.
- Operator commands under `/structureabstractions` (or `/sa`), including test placement and template capture, declaration and validation.
- Configuration switches for each adapter, clash reports and detailed logging.

### Compatibility

- Server side only; clients without the library can join.
- Tested on Cleanroom 0.7.14-alpha.

### Known Issues

- With library placements, Ancient Warfare 2: Tweaked can generate much more terrain and need more server memory.
