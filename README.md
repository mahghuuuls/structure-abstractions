# Structure Abstractions

A Minecraft 1.12.2 library that places other mods' structures on new terrain without clashing with each other, with vanilla structures, or with the supported structure mods listed below. It adds no structures of its own.

- Player and pack author page: [MOD-PAGE.md](MOD-PAGE.md)
- Release history: [CHANGELOG.md](CHANGELOG.md)
- License: [MIT](LICENSE); third-party notices: [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)

## Identity and installation

- Mod ID `structureabstractions`, version 1.1.0, Java 8 bytecode, Forge 1.12.2 artifact.
- Tested on [Cleanroom](https://github.com/CleanroomMC/Cleanroom) 0.7.14-alpha dedicated servers. On standard Forge, only a short dedicated server start without MixinBooter was tested: structures were placed, and the adapters stayed off.
- Server side only. The library registers no blocks, items or packets, so clients without it can join (`acceptableRemoteVersions = "*"`). A mod that uses the library may still need its own client install for its own blocks or items.
- No required dependencies. The adapters for the supported mods, except Recurrent Complex, need [MixinBooter](https://www.curseforge.com/minecraft/mc-mods/mixin-booter), which Cleanroom includes. Without it, those adapters report `off: Mixin runtime missing` and the rest of the library works.
- Only chunks generated while the library is installed get structures. Existing land is never changed.

## For mod developers

Everything in the package `com.mahghuuuls.structureabstractions.api` is the public API. Other packages are internal and can change. The API covers registration and the marker callback only: there is no call to look up placements or to place a structure from code, and `PlacementView` and `RejectionReason` are not returned by any API method yet.

There is no Maven repository. Compile against the release jar, for example through [CurseMaven](https://www.cursemaven.com/) (`curse.maven:<slug>-<project id>:<file id>`) with your build's deobfuscation step (`rfg.deobf` on RetroFuturaGradle, `deobfCompile` on ForgeGradle 2.3). The `required-after` dependency makes the library load first and be present at runtime. The 1.1.0 API only adds to the 1.0.0 API. A type wider than 16 columns, or one that calls `underground`, needs 1.1.0: declare `required-after:structureabstractions@[1.1.0,)`.

### Register a structure type

Declare the dependency, subscribe to `StructureRegistrationEvent` before post-initialization, and register one `StructureTypeSpec` per structure type. The library posts the event once, during its own post-initialization. A registration after the event returns is refused and logged.

```java
@Mod(modid = "examplemod", dependencies = "required-after:structureabstractions")
public class ExampleMod {
    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void registerStructures(StructureRegistrationEvent event) {
        ResourceLocation ruin = new ResourceLocation("examplemod", "ruin");
        event.register(ruin, StructureTypeSpec.builder()
                .template(ruin)
                .allowDimensions(0)
                .chance(0.02)
                .onMarker("loot", ExampleMod::fillLootChest)
                .build());
    }

    private static void fillLootChest(MarkerContext context) {
        TileEntity tile = context.world().getTileEntity(context.pos());
        if (tile instanceof TileEntityChest) {
            ((TileEntityChest) tile).setLootTable(LootTableList.CHESTS_SIMPLE_DUNGEON, context.world().rand.nextLong());
        }
    }
}
```

The values are checked once, after the event. A type with a problem is disabled with a warning that names the problem, and the other types keep working. `/structureabstractions types` shows every type and its settings.

### Structure type options

All are methods of `StructureTypeSpec.builder()`.

| Method | Meaning | Default |
| --- | --- | --- |
| `template(ResourceLocation)` | Adds a template variant. Variants share the type's limits. At least one is required. | none |
| `chance(double)` | Chance from 0 to 1 that an eligible chunk gets a candidate. 0 means the type appears only through test placement. | 0 |
| `allowDimensions(Integer...)`, `denyDimensions(Integer...)` | Dimension whitelist and blacklist. The blacklist wins. Dimensions without sky light are never eligible. | all dimensions with sky light |
| `allowBiomes(ResourceLocation...)`, `denyBiomes(...)` | Biome registry names. Deny lists win, and a biome must pass every allow list that is not empty, so a name list and a type list together must both accept it. | all biomes |
| `allowBiomeTypes(String...)`, `denyBiomeTypes(...)` | Forge `BiomeDictionary` type names, such as `PLAINS`. | all types |
| `biomeCheck(StructureTypeSpec.BiomeCheck)` | `FOOTPRINT` checks every footprint column; `ANCHOR` checks only the anchor column. | `FOOTPRINT` |
| `spacing(int)` | Empty columns kept between this type's structure space and any other placement's. When two types ask different spacing, the larger applies. | 32 |
| `spacingGroup(String)`, `shareColumnsWith(String...)` | Lets two placements stand closer when one stands above the other over a common column without their spaces meeting, and both groups allow it. | no group |
| `rotations(Rotation...)` | Allowed rotations: `NONE` (north), `CLOCKWISE_90` (east), `CLOCKWISE_180` (south), `COUNTERCLOCKWISE_90` (west). | all four |
| `occurrenceLimit(int, StructureTypeSpec.LimitScope)` | Upper bound per save (`SAVE`) or per dimension (`DIMENSION`). 0 means no limit. A slot is never freed by looting or breaking the structure. Test placements do not count. | no limit |
| `maxGroundVariation(int)` | Largest ground height difference across the footprint. | 2; 4 for a type up to 32 columns wide, 6 up to 64 |
| `foundationDepth(int)` | Deepest foundation the library may build under floor columns. It fills air, liquids, plants, leaves, logs, snow, and sand or gravel that would fall. 0 means none. | 4; 6 for a type up to 32 columns wide, 8 up to 64 |
| `hillsideExcavation(boolean)` | Off: the ground layer sits on the highest ground and no ground above it is removed. On: it sits on the lowest ground and clear spaces may cut into the slope, within the ground variation limit. | off |
| `allowWater(boolean)` | Accepts footprint columns topped with water. Lava is never accepted. | off |
| `onMarker(String, MarkerHandler)` | Calls the handler once for each marker of that name in each completed placement. | none |
| `underground(int minY, int maxY)` | Places the type underground: its structure space lies fully below the ground surface, from `minY` to `maxY`, in solid ground. `minY` is at least 5. Ground variation, foundation, hillside excavation and water do not apply. | on the surface |
| `undergroundShell(int)` | Solid blocks kept around an underground structure space, on every side and below it. | 1 |
| `undergroundCover(int)` | Solid blocks kept above every column of an underground structure space. | 4 |

A template's structure space, terrain-change space and access protection must fit inside 64 by 64 columns in every rotation. Library structures also keep 4 blocks away from vanilla structures and from structures that the supported mods recorded.

### Large and underground types

A surface type up to 16 columns wide is placed in one step, as in 1.0.0. A wider type, or an underground type, is planned once and built in parts:

- The candidate is decided once, when the first chunk its spaces can reach populates. The ground of chunks not generated yet is read from a preview of the world's own generator; no chunk is generated or loaded for it. A candidate that reaches an explored chunk that is not loaded is refused with `old terrain`.
- When it is approved, its whole space and its occurrence slot are reserved at once. It is then built one part per population area (the 16 by 16 columns one chunk's population writes into), as each area populates. It keeps its reservation and slot while parts wait.
- Each part is checked before it is written. A player's or an explosion's change in its space, a supported mod's structure recorded there since the plan, ground outside the type's limits, or an opening in an underground part's ground, suspends the placement. `resolve retry` checks it again on the real blocks.
- Markers are handed off once, when the last part is built, or when the marker's chunk next loads.
- While such a placement exists, the game's lakes and springs are kept out of the chunks around it. Around an underground placement the game's dungeons, fossils and gravel veins are also kept out; the other ores are not.

An underground candidate tries every height of its range, from a seeded start, and is never moved sideways. A height fits when the structure space, shell and cover are all solid ground: air, liquids, caves and blocks that can fall do not count, and neither do cobblestone, mossy cobblestone, bone blocks and spawners, which dungeons and fossils are made of. Bedrock counts. When no height fits, the candidate is refused with `liquid` or `cave`. Underground placements keep 8 blocks below villages and temples.

Candidates of these types are ranked by their seeded chance roll. Of two that cannot both stand, the lower-ranked one is refused with `spacing` when the higher-ranked one passes its own dimension, biome, ground and vanilla structure checks. In some cases the order in which the world is explored still decides which one stands; see the Known Issues in [CHANGELOG.md](CHANGELOG.md).

A test placement of such a type is checked in the same order as generation and built at once.

Wider types fit far less often than small ones, because the ground must suit a larger area. Wide underground types rarely find room with mods that add many more caves. `stats` shows why candidates are refused.

### Templates and sidecar files

A template is a vanilla structure file at `assets/<namespace>/structures/<path>.nbt` in your mod. Entities in it are ignored; place them through markers. Template air is not written: wherever the template has air, the world's blocks stay (grass, flowers, snow, a slope), with two exceptions. Blocks in `clear` boxes are removed when the structure is built. And when a `clear` box cuts through a tree or a huge mushroom, the part left above the cut is removed too, with the leaves that no log keeps and the vines that hung from what was removed, outside `preserve` boxes. Only the columns the build writes change, so a tree part beyond them stays; see 1.1.0 in [CHANGELOG.md](CHANGELOG.md) for the other limits.

An optional sidecar `assets/<namespace>/structures/<path>.sa.json` declares the spaces. Positions are template coordinates, measured from the template's lowest corner in its unrotated orientation, and a box is `[[x1,y1,z1],[x2,y2,z2]]`. Unknown keys disable the type.

| Key | Meaning | Default |
| --- | --- | --- |
| `format` | Sidecar format. This version reads 1. | 1 |
| `ground_level` | The template layer placed at the height of the top ground block, replacing it. Blocks such as plants, leaves, snow and tree trunks do not count as ground. | 0 |
| `structure_space` | Boxes other placements must not disrupt. | the box around the non-air blocks |
| `markers` | `{"name": ..., "pos": [x,y,z], "facing": ...}` entries for your marker handlers. `facing` defaults to `north`. | none |
| `access` | `{"route": box, "support": [box, ...]}` entries: the space a player walks through, which must stay free, and the blocks walked on. | none |
| `clear` | Boxes where existing blocks are removed to make the intended empty space. | none |
| `preserve` | Boxes where the library writes and removes nothing. A cut tree part that rests on one stays. The game's own leaf decay can still remove loose leaves there after a tree nearby is cut. | none |
| `terrain_change` | Extra boxes the placement may change. Foundations are added on their own. | none |

```json
{
  "format": 1,
  "ground_level": 4,
  "markers": [{"name": "loot", "pos": [2, 1, 6], "facing": "east"}],
  "access": [{"route": [[4, 5, 0], [4, 6, 2]], "support": [[[4, 4, 0], [4, 4, 2]]]}],
  "clear": [[[0, 5, 0], [8, 7, 8]], [[2, 1, 2], [6, 3, 6]]]
}
```

To make a template from blocks in a world: `capture <name> <x1> <y1> <z1> <x2> <y2> <z2>` saves `<name>.nbt`, `<name>.sa.json` and `<name>.capture.json` to `structureabstractions/exports/` in the server folder, with containers emptied unless you add `contents`. `declare <name> marker|access|clear|preserve|terrain_change|structure_space|ground_level ...` adds declarations using world positions, and `validate export <name>` runs the registration checks on it. `validate template <id>` and `validate type <id>` check a template or a registered type that your mod ships. Copy the `.nbt` and `.sa.json` files into `assets/<namespace>/structures/` in your mod; the `.capture.json` file only records where it was captured.

### Markers

`MarkerHandler.onMarker(MarkerContext)` runs once per marker of each completed placement, after every block is built and the entrances are checked. The context gives the world, the position, the facing after rotation, the marker name, the structure type and the placement id. It is valid only during the call.

A handler is not called again after a reload or a normal restart. After a crash or a forced stop, a call can be repeated or missed. A handler that throws counts as called. When an entrance is blocked, or a container at a marker already holds items or a loot table, the placement is suspended and no marker is handed off. A template whose marker container already holds items or a loot table is refused at load, which disables its type.

## Commands

`/structureabstractions`, also `/sa` when no other mod owns that name. Operator level 2; `resolve` needs level 3. No command loads or generates terrain.

- `types`: each structure type, its settings, or why it is disabled.
- `locate <type>`: completed placements of a type in your dimension, nearest first.
- `inspect [id]`: one placement, or the one you stand in, with its spaces and markers, and its built, pending and failed parts.
- `stats`: counts since the server started, rejections per reason, and check and build times. Each structure's first outcome since the server started, completed or suspended, is counted once, also after a retry; markers handed off count every hand-off, a retry's too; build times count world generation and the recovery of an interrupted build when its world loads, not a retry.
- `adapters`: each adapter's state and what it promises.
- `externals [radius]`: structures from supported mods recorded or cancelled near you.
- `testplace <type> <x> <z> [rotation]`: places a structure at a chosen spot under every placement rule. It is marked as a test and takes no occurrence slot.
- `suspended`, `resolve <release|retry> <id>`: list suspended placements, with the stopped part and the reason, then free their space or retry them. A structure built in parts is retried when the chunks of its parts are loaded.
- `clashes`: placements that later world generation changed.
- `capture`, `declare`, `validate`: make and check a template from an area of a world. Files go to `structureabstractions/exports/` in the server folder.
- `debug detailed <on|off>`, `debug vanilla [radius]`, `debug verify <id|all>`: one log line per candidate; vanilla structure boxes near you; a placement's template blocks compared with the world, in loaded chunks only.

## Configuration

`config/structureabstractions.cfg`. Changes take effect at the next start.

- `general.clashReports` (default `true`): log a warning when other generation changes a finished library structure.
- `general.detailedLogging` (default `false`): log one line per structure candidate.
- `general.developerPausePoints` (default `false`): for testing the library itself; leave it off.
- `adapters.<id>` (default `true` each): one switch per supported mod.

Structure types have no config entries. Their values come from the mod that registers them.

## Supported mods

Each adapter was tested against one build of its mod, listed below and identified by the jar's SHA-256. With another build, the adapter checks at startup, before any world loads, that each of its hooks fits that build's code. If all fit, the adapter is active and logs a warning that the build is untested (`active: untested build`); an untested build can act differently than the tested one. If one does not fit, the adapter stays off and logs a warning that names it (`off: hook did not attach (...)`), and the mod runs as usual. If a hook fails during play, that adapter turns off until the next start with a warning (`off: failed: ...`), and the mod goes on unchanged.

For every adapter, when a library placement was decided first, the other mod's structure is cancelled before it writes a block. When the other mod's structure was decided first, its space is recorded and library placements avoid it.

| Adapter id | Mod and tested build | Known limits |
| --- | --- | --- |
| `rexs` | [Additional Structures](https://www.curseforge.com/minecraft/mc-mods/additional-structures) 2.5.0, shown as Rex's Additional Structures | Structures generated before the adapter was active are unknown to the library. |
| `dungeons2` | [Dungeons2](https://www.curseforge.com/minecraft/mc-mods/dungeons2) 2.1.0 | As above. |
| `ancientwarfare` | [Ancient Warfare 2: Tweaked](https://www.curseforge.com/minecraft/mc-mods/ancient-warfare-2-tweaked) 2.9.20 | Towns are included. Its own forced chunk generation remains. A rare liquid cascade can pass the recorded space. With library placements it can generate much more terrain and need more memory. |
| `castle` | [Castle Dungeons](https://www.curseforge.com/minecraft/mc-mods/castle-dungeons) 2.2p1 | Its own reach into chunks up to 2 away remains. A rare chain of breaking plants can pass the recorded space. |
| `chocolatequest` | [Chocolate Quest Repoured](https://www.curseforge.com/minecraft/mc-mods/cqrepoured) 2.8.0B | Dungeons placed with its placer item or import command are unknown to the library. The Wall in the North's row and 4 blocks on each side are reserved from the first start with the wall on. A rare chain of breaking plants can pass the recorded space. |
| `doomlike` | [Doomlike Dungeons](https://www.curseforge.com/minecraft/mc-mods/project-74246) 1.14.17 | A dungeon planned again after a restart is decided again, and its parts built under the earlier plan stay. A rare chain of breaking plants or liquid cascade can pass the recorded space. |
| `recurrentcomplex` | [Recurrent Complex](https://www.curseforge.com/minecraft/mc-mods/recurrent-complex) 1.4.8.7 | Static and child structures cannot be cancelled; they are recorded, and reported when they hit a library placement. Its replacement trees, big mushrooms and cacti are cancelled only where they would meet a library placement. Parts its world scripts build without a name are not seen. |
| `iceandfire` | [Ice and Fire: RotN Edition](https://www.curseforge.com/minecraft/mc-mods/ice-and-fire-rotn-edition) 2.1.0 | Dragon dens and myrmex hives are decided on their largest possible size, so many are cancelled near library placements. Its structure locator can still point at a cancelled den, hive or pixie village. Dragons breaking blocks later is not covered. |

`/structureabstractions adapters` prints the full known-limits text of each adapter. Adapters act only for library placements. They do not stop clashes between two other mods or with vanilla. Other generators are not prevented; when one changes a finished library structure, the server log says so, without naming the mod.

## Saved data

- `data/structureabstractions_ledger.dat` in each dimension's folder: placements, reservations and recorded structures.
- `data/structureabstractions_counts.dat` in the world folder: placement ids and occurrence counts.
- Each chunk generated with the library carries the tag `StructureAbstractionsNewTerrain`.

An unreadable data file is copied aside as `<file>.unreadable` and never overwritten. Placement in that dimension stays off until the server starts with readable data.

1.1.0 saves the ledger in a new format. Worlds saved by 1.0.0 load unchanged. A world saved by 1.1.0 cannot be opened again with 1.0.0: 1.0.0 refuses the newer ledger and places nothing in that dimension.

## Building

`gradlew build` writes the mod to `build/libs/`. The test-only pilot and meter mods are built to `build/pilot-libs/` and `build/meter-libs/` and are not part of a release.
