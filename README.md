# Structure Abstractions

A Minecraft 1.12.2 library that places other mods' structures on new terrain without clashing with each other, with vanilla structures, or with the supported structure mods listed below. It adds no structures of its own. Players and pack authors can add their own buildings with files, without a mod.

- Player and pack author page: [MOD-PAGE.md](MOD-PAGE.md)
- Structures without code: [docs/structures-without-code.md](docs/structures-without-code.md)
- Release history: [CHANGELOG.md](CHANGELOG.md)
- License: [MIT](LICENSE); third-party notices: [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)

## Identity and installation

- Mod ID `structureabstractions`, version 1.5.0, Java 8 bytecode, Forge 1.12.2 artifact.
- Tested on [Cleanroom](https://github.com/CleanroomMC/Cleanroom) 0.7.21-alpha dedicated servers, and briefly in a single-player world. On standard Forge, only a short dedicated server start without MixinBooter was tested: structures were placed, and the adapters stayed off.
- Server side only. The library registers no blocks, items or packets, so clients without it can join (`acceptableRemoteVersions = "*"`), also clients without Forge. A mod that uses the library may still need its own client install for its own blocks or items.
- No required dependencies. The adapters for the supported mods, except Recurrent Complex, need [MixinBooter](https://www.curseforge.com/minecraft/mc-mods/mixin-booter), which Cleanroom includes. Without it, those adapters report `off: Mixin runtime missing` and the rest of the library works.
- Only chunks generated while the library is installed get structures. Existing land is never changed.

## For mod developers

Everything in the package `com.mahghuuuls.structureabstractions.api` is the public API. Other packages are internal and can change. It has three parts: register structure types, get a call for each marker, and [place a structure on request](#place-a-structure-on-request).

There is no Maven repository. Compile against the release jar, for example through [CurseMaven](https://www.cursemaven.com/) (`curse.maven:<slug>-<project id>:<file id>`) with your build's deobfuscation step (`rfg.deobf` on RetroFuturaGradle, `deobfCompile` on ForgeGradle 2.3). The `required-after` dependency makes the library load first and be present at runtime. The APIs of 1.1.0 to 1.5.0 only add to the API before them. A type wider than 16 columns, or one that calls `underground`, needs 1.1.0: declare `required-after:structureabstractions@[1.1.0,)`. Requests and pack templates (`StructureAbstractionsApi`, `onlyOnRequest`, `packTemplate`) need 1.2.0. Sky and island types, and types wider than 64 columns, need 1.3.0: declare `required-after:structureabstractions@[1.3.0,)`. Everything under [Where a type can stand](#where-a-type-can-stand) that is marked 1.4.0, bridges, random rooms, ways in, the soft slope, and structures in the Nether and the End need 1.4.0. `creatures(...)` and creature places need 1.5.0: declare `required-after:structureabstractions@[1.5.0,)`.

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

To make the template file, see [Templates and sidecar files](#templates-and-sidecar-files). To see the first result, start a new world, run `types` to check that your type is enabled, and then `testplace examplemod:ruin <x> <z>` a few chunks away from you. It places the structure without the chance, or says why the spot does not fit.

### Structure type options

All are methods of `StructureTypeSpec.builder()`.

| Method | Meaning | Default |
| --- | --- | --- |
| `template(ResourceLocation)` | Adds a template variant from your jar. Variants share the type's limits. At least one variant is required. | none |
| `packTemplate(ResourceLocation)` | Adds a template variant that the pack maker provides as a file, see [Pack templates](#pack-templates). | none |
| `chance(double)` | Chance from 0 to 1 that an eligible chunk gets a candidate. 0 means world generation never places the type. | 0 |
| `onlyOnRequest()` | World generation never places the type, whatever its chance. Only a request or a test placement does. | off |
| `allowDimensions(Integer...)`, `denyDimensions(Integer...)` | Dimension whitelist and blacklist, by number. The blacklist wins. A dimension without sky light, such as the Nether (-1) and the End (1), gets a type only when the type names it. | all dimensions with sky light |
| `allowDimensionTypes(String...)`, `denyDimensionTypes(...)` | The same by the name of the dimension type, such as `the_nether`, `the_end` or `AetherI`. A pack can give a mod's dimension another number, but not another name. Capital letters count. | none |
| `allowBiomes(ResourceLocation...)`, `denyBiomes(...)` | Biome registry names. Deny lists win, and a biome must pass every allow list that is not empty, so a name list and a type list together must both accept it. | all biomes |
| `allowBiomeTypes(String...)`, `denyBiomeTypes(...)` | Forge `BiomeDictionary` type names, such as `PLAINS`. | all types |
| `biomeCheck(StructureTypeSpec.BiomeCheck)` | `FOOTPRINT` checks every footprint column; `ANCHOR` checks only the anchor column. | `FOOTPRINT` |
| `spacing(int)` | Empty columns kept between this type's structure space and any other placement's. When two types ask different spacing, the larger applies. | 32 |
| `spacingGroup(String)`, `shareColumnsWith(String...)` | Lets two placements stand closer when one stands above the other over a common column without their spaces meeting, and both groups allow it. | no group |
| `rotations(Rotation...)` | Allowed rotations: `NONE` (north), `CLOCKWISE_90` (east), `CLOCKWISE_180` (south), `COUNTERCLOCKWISE_90` (west). | all four |
| `occurrenceLimit(int, StructureTypeSpec.LimitScope)` | Upper bound per save (`SAVE`) or per dimension (`DIMENSION`). 0 means no limit. A slot is never freed by looting or breaking the structure. Test placements do not count. | no limit |
| `maxGroundVariation(int)` | Largest ground height difference across the footprint. | 2; 4 for a type wider than 16 columns, 6 above 32, 8 above 64 |
| `softSlope()` | Raises the land beside a ground structure to a slope, one block lower in each column farther out, where the floor stands higher than the land. It is as wide as `maxGroundVariation` less 1, at most 7 columns, and only adds blocks. Its space is reserved with the structure. | off |
| `foundationDepth(int)` | Deepest foundation the library may build under floor columns. It fills air, liquids, plants, leaves, logs, snow, and sand or gravel that would fall. 0 means none. | 4; 6 for a type wider than 16 columns, 8 above 32, 10 above 64; coast 20; mountain side 6 |
| `hillsideExcavation(boolean)` | Off: the ground layer sits on the highest ground and no ground above it is removed. On: it sits on the lowest ground and clear spaces may cut into the slope, within the ground variation limit. | off |
| `allowWater(boolean)` | Accepts footprint columns topped with water. Lava is never accepted. | off |
| `onMarker(String, MarkerHandler)` | Calls the handler once for each marker of that name in each completed placement. | none |
| `creatures(String, CreatureSet)` | Says which creatures arrive at each creature place of that name, see [Creatures](#creatures). | none |
| `underground(int minY, int maxY)` | Places the type underground: its structure space lies fully below the ground surface, from `minY` to `maxY`, in solid ground. `minY` is at least 5. Rooms need a `clear` box in the sidecar file, or they stay full of stone. Ground variation, foundation, hillside excavation and water do not apply. | on the surface |
| `undergroundShell(int)` | Solid blocks kept around an underground structure space, on every side and below it. | 1 |
| `undergroundCover(int)` | Solid blocks kept above every column of an underground structure space. | 4 |
| `sky(int minY, int maxY)` | Places the type in the air: the lowest layer of the template gets a height from `minY` to `maxY`. The whole template must end at y 255 or below. Ground variation, foundation, hillside excavation and water do not apply. | on the surface |
| `skyFreeDistance(int)` | Free blocks between a sky structure and the ground or water below every column, at least 1. | 32 |
| `island()` | Places the type in the sea: the `ground_level` layer of the template is level with the top water block, y 62 in a normal world. Ground variation, foundation, hillside excavation and water do not apply. | on the surface |
| `waterDepth(int min, int max)` | The depths the water may have under an island, a ship, or the front third of a coast type, from the surface to the floor, the surface block counted. For a ship and a coast only `min` counts. | `min`: for an island the template layers below `ground_level`, at least 1; for a ship 2 more than those layers, also when you set less; for a coast 2. No `max` |
| `groundHeights(int minY, int maxY)` | The heights of the ground for a ground type in a dimension with a roof, such as the Nether. No effect under an open sky. | every height |
| `caveFloor(int minY, int maxY)` | Places the type on the floor of a cave, with rock above every column. At least half of its columns must be free. Rock in the others is removed only in `clear` boxes. | on the surface |
| `ceiling(int minY, int maxY)` | Hangs the type from the rock ceiling of a cave. The library fills the gap between its highest layer and the rock, up to `maxGroundVariation`. | on the surface |
| `ceilingFreeDistance(int)` | Free blocks between a ceiling type and the ground or liquid below, at least 1. | 4 |
| `ship()` | Lets the type float in the sea. `ground_level` is its water line. Nothing is written below it. | on the surface |
| `coast()` | Places the type half in the sea and half on land, turned until its `front` faces the sea. | on the surface |
| `mountainSide()` | Places the type into the side of a mountain, turned until its `front` is open and its back is in rock. | on the surface |
| `cavePath()`, `cavePath(int)` | Gives an underground type a tunnel to a cave, at most this many blocks long, 4 to 64. | none; 32 blocks |
| `surfacePath()`, `surfacePath(int)` | Gives an underground type a tunnel up to the surface, at most this many blocks long, 4 to 64. | none; 64 blocks |
| `waySize(int width, int height)` | The free space inside a tunnel, 1 to 5 wide and 2 to 5 high. | 3 by 3 |
| `wayLining(IBlockState)` | A block for the floor, walls and roof of a tunnel. | natural rock stays |
| `bridge(first, middle, second, int most)`, `bridgeLength(int)` | Makes the type a [bridge](#bridges-and-random-rooms) from three pieces. The length is that of the whole bridge, both ends included, up to 128. | none; 64 blocks long |
| `randomRooms(RoomSet)` | Makes the type a dungeon of [random rooms](#bridges-and-random-rooms). | none |
| `islandFill(IBlockState)` | The block between an island and the sea floor. It must be a full solid block without saved data. | stone |

A template's structure space, terrain-change space and access protection must fit inside 128 by 128 columns in every rotation, with the widest slope and the longest tunnel where the type has them. Library structures also keep 4 blocks away from vanilla structures and from structures that the supported mods recorded.

### Types built in parts

A surface type up to 16 columns wide without `softSlope()` is placed in one step, as in 1.0.0. A wider type, one with a soft slope, and every type of another kind, is planned once and built in parts:

- The candidate is decided once, when the first chunk its spaces can reach populates. The ground of chunks not generated yet is read from a preview of the world's own generator; no chunk is generated or loaded for it. A candidate that reaches an explored chunk that is not loaded is refused with `old terrain`.
- When it is approved, its whole space and its occurrence slot are reserved at once. It is then built one part per population area (the 16 by 16 columns one chunk's population writes into), as each area populates. It keeps its reservation and slot while parts wait.
- Each part is checked before it is written. A player's or an explosion's change in its space, a supported mod's structure recorded there since the plan, ground outside the type's limits, or an opening in an underground part's ground, suspends the placement. `resolve retry` checks it again on the real blocks.
- Markers are handed off once, when the last part is built, or when the marker's chunk next loads.
- While such a placement exists, the game's lakes and springs are kept out of the chunks around it. This is not done for a structure that is built in one step, so a later lake can cut a corner of a small one; the server log then says so. Other world generation can break the thin roof of a cave under a planned structure on the ground, for example a tree or a patch of gravel from a land mod such as [Novam Terram](https://www.curseforge.com/minecraft/mc-mods/novam-terram-continuation). The library then builds over the hole as planned and does not fill the hole. When more than 64 columns of one part lost their ground, the structure stays half built. Around a placement of every kind but the ground, and in the Nether around those on the ground too, the game's dungeons, fossils and gravel veins are also kept out; the other ores are not.

An underground candidate tries every height of its range, from a seeded start, and is never moved sideways. A height fits when the structure space, shell and cover are all solid ground: air, liquids, caves and blocks that can fall do not count, and neither do cobblestone, mossy cobblestone, bone blocks and spawners, which dungeons and fossils are made of. Bedrock counts. When no height fits, the candidate is refused with `liquid` or `cave`. Underground placements keep 8 blocks below villages and temples.

Candidates of these types are ranked by their seeded chance roll. Of two that cannot both stand, the lower-ranked one is refused with `spacing` when the higher-ranked one passes its own dimension, biome, ground and vanilla structure checks. In some cases the order in which the world is explored still decides which one stands; see the Known Issues in [CHANGELOG.md](CHANGELOG.md).

A test placement of such a type is checked in the same order as generation and built at once.

Wider types fit far less often than small ones, because the ground must suit a larger area. Wide underground types rarely find room with mods that add many more caves. `stats` shows why candidates are refused.

### Sky and island types

```java
event.register(castle, StructureTypeSpec.builder()
        .template(castle)
        .allowDimensions(0)
        .chance(0.002)
        .sky(84, 110)
        .build());

event.register(island, StructureTypeSpec.builder()
        .template(island)
        .allowDimensions(0)
        .chance(0.01)
        .island()
        .islandFill(Blocks.SANDSTONE.getDefaultState())
        .build());
```

**Sky types**

- A candidate tries every height of the range, from a seeded start, and is never moved sideways. Trees and plants below do not count as ground.
- Nothing is written below the template. Build the underside in the template.
- World generation reads the land from a preview, so it asks for 5 free blocks more than `skyFreeDistance`, and for 53 more near ice spikes. With the range above, the land must be at y 72 or lower.
- A sky structure never stands above a village, temple, mansion or ocean monument, above another library structure, or above a structure that a supported mod recorded. When the sky structure is there first, a supported mod's structure below it is cancelled.
- World generation keeps sky structures 32 columns away from the world spawn, so that new players do not start on a roof. A server with a `spawnRadius` above 32 (10 is normal) can still put a new player on one. A request may place one at the spawn.

**Island types**

- You build the land: beach, soil, trees and the part below the water. Set `ground_level` in the sidecar file to the layer at the surface of the sea, or the island stands too high.
- The whole footprint must be open water of an allowed depth. One column of land refuses the candidate. Ice on the sea counts as water.
- Only columns whose lowest block is at or below `ground_level` are filled down to the sea floor. The water under a pier stays.
- Template air below the surface keeps the water. Put a `clear` box around a cellar to keep it dry; an entrance route below the surface needs one too. The log says how many air cells stay under water.

### Where a type can stand

Each type has one kind. The kinds marked 1.4.0 are new in that version.

| Kind | Overworld | Nether | End | Spots whose land passed in the tests |
| --- | --- | --- | --- | --- |
| Ground | yes | 1.4.0 | 1.4.0 | With a soft slope, 32 by 32 passes in 3 to 18 of 100 tries in the overworld. Nether: 16 by 16 in 3 of 100, 32 by 32 almost never. End: 16 by 16 in 5 of 100, 32 by 32 in 2. |
| `underground` | yes | 1.4.0 | 1.4.0 | Overworld: caves are in the way, so large ones are rare. Nether: 32 by 32 in 32 of 100 tries, 64 by 64 in 9. End: 32 by 32 in 5 of 100, 64 by 64 in 1. |
| `sky` | yes | no | 1.4.0 | Overworld: 128 by 128 in about 93 of 100 tries. End and Aether: 128 by 128 in every try. |
| `island` | yes | no | no | 128 by 128 in about 32 of 100 tries in a large ocean. |
| `caveFloor` | 1.4.0 | 1.4.0 | 1.4.0 | Overworld caves are narrow: 8 by 8 passes in 3 to 14 of 100 tries, 16 by 16 in 1 to 3, larger ones almost never. In the Nether 16 by 16 passes in 13 to 16. |
| `ceiling` | 1.4.0 | 1.4.0 | 1.4.0 | Nether: 16 by 16 in 14 of 100 tries, 32 by 32 in 4. In overworld caves only small ones, and rarely. |
| `ship` | 1.4.0 | no | no | Needs a wide sea. |
| `coast` | 1.4.0 | no | no | 32 by 32 passes in 1 to 3 of 100 tries in a coast region. |
| `mountainSide` | 1.4.0 | no | 1.4.0 | 32 by 32 passes in 2 to 7 of 100 tries in mountains, and almost never in the End. |
| `bridge` | 1.4.0 | no | 1.4.0 | About 1 of 1,000 tries in the overworld, more in uneven land. Give a bridge a high chance. |
| `randomRooms` | 1.4.0 | 1.4.0 | 1.4.0 | Overworld: 32 by 32 passes in 96 of 100 tries, 64 by 64 in at least 18, 128 by 128 in at least 4. Up to 64 by 64: Nether 38 of 100, End 16. |

Dimensions of other mods with sky light work as the overworld. [The Aether](https://www.curseforge.com/minecraft/mc-mods/aether) 1.5.4.1 was tested. A type that names a dimension in which its kind cannot stand is named in the log when the server starts.

**The Nether.** The ground there is natural ground with free space above it. No lava lies in a structure or beside it. Magma blocks that were there before can stay in the rock around an underground structure. A structure that is built in parts is not placed beside land that the game is still decorating, because hidden lava can still come there; so fewer spots pass when a player walks to the west or the north than to the east or the south. The natural fire of the Nether can burn wood of a structure; use stone or nether brick.

**The End.** Nothing is placed by world generation within 1,024 blocks of the middle, and nothing by request within 192. The game's gateways and small floating islands ask nobody, and one can damage a structure.

**Biomes.** The biome lists work with biomes of other mods, by name or by `BiomeDictionary` type. That includes the biomes that mods add to the Nether and the End through [Nether API](https://www.curseforge.com/minecraft/mc-mods/nether-api).

**Ships**

- At least one block of water stays below the hull. Air in the template at or below the water line keeps the water, so put a `clear` box around a hold.
- Redstone that changes some time after it was placed (repeaters, comparators, clocks, buttons, plates) can let the sea into a hold while the ship is not finished, and that water stays. Keep it 3 blocks away from the hull.
- In a dark hold mushrooms can grow, as in any dark place. Light it.

**Coasts and mountain sides**

- Declare the `front` of the template. For a coast it is the side in the sea, for a mountain side the open side.
- A coast needs sea in 70 of 100 columns of its front third and land in 70 of 100 of its back third. Rivers and lakes do not count. No land may be higher above the sea than `maxGroundVariation`. The biome lists are asked only for the back third. Below the floor behind the front third the library builds a foundation up to 20 blocks deep, so a harbor over deep water can stand on a high wall. Build the piles below the front yourself.
- A mountain side needs rock in 60 of 100 columns of its back third, 8 blocks high. Declare every room as `clear`, or it stays full of rock.

**Ways in**

- `cavePath` and `surfacePath` lead from a door of the kind `way_in` of the template to a cave or to the open land. A spot without such a way is refused, so every structure of the type has one. With both, the shorter one is built. In the Nether there is no surface, so a type with only `surfacePath` never stands there.
- A tunnel is straight. It goes up or down at most one block for each block forward, so players walk it without digging. It keeps away from water, lava and every known structure.
- A tree or a boulder can come in front of the end later. In the tests this happened at about 3 of 50 ends on the surface.

### Bridges and random rooms

A bridge has two ends and a middle. The library repeats the middle until the second end stands on the other side.

```java
event.register(bridge, StructureTypeSpec.builder()
        .bridge(new ResourceLocation("examplemod", "bridge_north"),
                new ResourceLocation("examplemod", "bridge_middle"),
                new ResourceLocation("examplemod", "bridge_south"), 12)
        .allowDimensions(0)
        .chance(0.01)
        .build());
```

- Capture the pieces so that they join from north to south. All three need the same width and the same `ground_level`, which is the deck.
- The gap must be at least 5 blocks wide and 4 deep, or hold water, lava or nothing. It must begin within the length of one middle from the first end. The deck and 3 blocks above it stay free. Nothing is built below a middle.

Random rooms give another dungeon at every place. You build the rooms; the library picks, turns and joins them.

```java
RoomSet rooms = RoomSet.builder(new ResourceLocation("examplemod", "rooms/start"))
        .room(new ResourceLocation("examplemod", "rooms/hall"), 3, 0, RoomSet.NO_LIMIT) // weight, least, most
        .room(new ResourceLocation("examplemod", "rooms/stairs"), 1, 0, 2)
        .room(new ResourceLocation("examplemod", "rooms/treasure"), 1, 1, 1)
        .rooms(6, 14)
        .build();
event.register(dungeon, StructureTypeSpec.builder()
        .randomRooms(rooms)
        .underground(12, 50)
        .surfacePath()
        .allowDimensions(0)
        .chance(0.01)
        .build());
```

- Capture each room with its doors closed, and declare each door: `declare <name> door <door> <x1> <y1> <z1> <x2> <y2> <z2> [kind]`. Doors of the same size and kind join. A door that has no neighbor at its place stays wall. A door that no door of another room in the set could ever join turns the type off.
- `cavePath` and `surfacePath` start in the start room, as in the example. That room needs a door of the kind `way_in`. Such a door never joins another room.
- Rooms stand underground only. A room with doors at two heights leads to another level. A structure has up to 60 rooms and is up to 64 blocks wide, or up to 128 with `size(width, height)` of the `RoomSet` builder; a height of 0 means no limit but that of the type. With a way in, this width and the longest tunnel together may be at most 128: for a width of 100, use `surfacePath(28)` or less. Otherwise the type is off.
- `PieceFile.pack(name)` names a room or a bridge piece that the pack maker provides, `PieceFile.jar(name)` one from your jar.
- In a marker handler, `piece()` names the room or bridge piece the marker lies in, and `copy()` which copy of it, from 0.
- For a request, the anchor of a bridge is that of the longest one the type can make. For random rooms it is the lowest corner of the whole structure.
- `TypeStatus.kind()` and `largestSize()` tell your code the kind of a type and how wide it can become, without its tunnel and soft slope; 0 when the type is off.
- When the game starts, the library tries the set with 200 seeds. A set that never works turns the type off, and a set that fails for more than half of the seeds is named in the log.
- The same world seed gives the same rooms at the same place, as long as the set, its files, the settings of the type and the version of the library stay the same. A structure that has begun keeps its rooms.

### Large types

- Use a low chance for types wider than 64 columns: 0.02 or less. With a chance of 1 the server can stop for seconds.
- Do not expect types of 128 by 128 on the ground, underground in one piece, or in caves. The test runs found almost no room for one. Use them in the sky, in the sea, or by request.
- These are the slowest single decisions of the test runs with a chance of 0.02. The server stops for that time. Most decisions are much faster; in an overworld made by RTG, half of those for 128 by 128 underground or in the sky took more than 0.35 seconds.
  - Up to 64 by 64: 0.25 seconds or less. Exceptions: an underground type with four doors took 0.4 seconds at 32 by 32 and 0.5 seconds at 64 by 64. In an overworld made by RTG, a type with a soft slope took 0.6 seconds, and types on the ground, in a mountain side, in the sky, and underground with four doors took 0.3 to 0.35 seconds.
  - 128 by 128 in the sky: 0.45 seconds in the normal overworld, 0.4 seconds in the End, 0.65 seconds in the Aether, and 2.2 seconds in an overworld made by RTG.
  - 128 by 128 underground: 0.8 seconds in an overworld made by RTG, and 0.6 seconds in a world without caves.
  - 128 by 128 of the other kinds: 0.35 seconds or less.
- With a high chance the slowest decisions take longer, because the server tries many more places. Bridges need a high chance; nearly all decisions for a bridge took less than a millisecond, the slowest one 0.7 seconds. The slowest one of all types up to 64 by 64 took 1.4 seconds. On a busy computer the slowest took 2.2 seconds, and 5 seconds in an overworld made by RTG.
- The types of all mods add up. With 18 types in the overworld and chances between 0.05 and 1, the server stopped for up to 2.6 seconds while two players explored, and it fell a minute behind. A dedicated server that falls that far behind can be stopped by the game. With a chance of 0.02 for every one of these types, the longest stop was 0.5 seconds, apart from saving the world.
- Capturing a very large area needs much free memory. Give the game more than usual for it.

### Templates and sidecar files

A template is a vanilla structure file at `assets/<namespace>/structures/<path>.nbt` in your mod. Entities in it are ignored; living creatures come from [creature places](#creatures), and other entities through markers. Template air is not written: wherever the template has air, the world's blocks stay (grass, flowers, snow, a slope), with two exceptions. Blocks in `clear` boxes are removed when the structure is built. And when a `clear` box cuts through a tree or a huge mushroom, the part left above the cut is removed too, with the leaves that no log keeps and the vines that hung from what was removed, outside `preserve` boxes. Only the columns the build writes change, so a tree part beyond them stays; see 1.1.0 in [CHANGELOG.md](CHANGELOG.md) for the other limits.

An optional sidecar `assets/<namespace>/structures/<path>.sa.json` declares the spaces. Positions are template coordinates, measured from the template's lowest corner in its unrotated orientation, and a box is `[[x1,y1,z1],[x2,y2,z2]]`. Unknown keys disable the type.

| Key | Meaning | Default |
| --- | --- | --- |
| `format` | Sidecar format. This version reads 1 to 3; `doors` and `front` need 2, `creatures` needs 3. | 1 |
| `ground_level` | The template layer placed at the height of the top ground block, replacing it. Blocks such as plants, leaves, snow and tree trunks do not count as ground. | 0 |
| `structure_space` | Boxes other placements must not disrupt. | the box around the non-air blocks |
| `markers` | `{"name": ..., "pos": [x,y,z], "facing": ...}` entries for your marker handlers. `facing` defaults to `north`. | none |
| `access` | `{"route": box, "support": [box, ...]}` entries: the space a player walks through, which must stay free, and the blocks walked on. | none |
| `clear` | Boxes where existing blocks are removed to make the intended empty space. | none |
| `preserve` | Boxes where the library writes and removes nothing. A cut tree part that rests on one stays. The game's own leaf decay can still remove loose leaves there after a tree nearby is cut. | none |
| `terrain_change` | Extra boxes the placement may change. Foundations are added on their own. | none |
| `doors` | `{"name": ..., "cells": box, "kind": ...}` entries at an outside wall, one block thick. `kind` is `way_in` for a tunnel, or a word of your own for rooms. | none |
| `front` | `north`, `south`, `east` or `west`: the open side of a coast or mountain type. | none |
| `creatures` | Places where creatures arrive, see [Creatures](#creatures). | none |

```json
{
  "format": 1,
  "ground_level": 4,
  "markers": [{"name": "loot", "pos": [2, 1, 6], "facing": "east"}],
  "access": [{"route": [[4, 5, 0], [4, 6, 2]], "support": [[[4, 4, 0], [4, 4, 2]]]}],
  "clear": [[[0, 5, 0], [8, 7, 8]], [[2, 1, 2], [6, 3, 6]]]
}
```

To make a template from blocks in a world: `capture <name> <x1> <y1> <z1> <x2> <y2> <z2>` saves `<name>.nbt`, `<name>.sa.json` and `<name>.capture.json` to `structureabstractions/exports/` in the server folder, with containers emptied unless you add `contents`, and with living creatures left out unless you add `creatures`. It empties containers that save their items as vanilla does, the chests of Colossal Chests, and the crafting grid of the Storage Request Table and the Controller of Simple Storage Network. Other blocks of mods can keep items, such as the upgrades in a storage cable; the command then names their positions. `declare <name> marker|door|front|access|clear|preserve|terrain_change|structure_space|ground_level ...` adds declarations using world positions (`creature` too, see [Creatures](#creatures)), and `validate export <name>` runs the registration checks on it. `validate template <id>` and `validate type <id>` check a template or a registered type that your mod ships. Copy the `.nbt` and `.sa.json` files into `assets/<namespace>/structures/` in your mod; the `.capture.json` file only records where it was captured.

### Pack templates

With `packTemplate` the pack maker, not your jar, provides the template for a type that your mod registers. A pack maker can also register a whole type with a structure file; that needs no mod and is described in [Structures without code](docs/structures-without-code.md). The file of `examplemod:houses/oak` is `config/structureabstractions/templates/examplemod/houses/oak.nbt`, with its optional sidecar `oak.sa.json` beside it. For the pack maker:

- The files are read once, when the game starts. A change needs a restart. On a server, only the files of the server count.
- Use small letters, digits, `_`, `-` and `.` in folder and file names. Windows also finds a file with capital letters; a server on Linux does not.
- The files are checked like those in a jar. When one is missing or wrong, that structure type is off and the others keep working. The log names the type, the reason and the path of the file.
- `validate type <id>` checks the files as they are now. The type in the game does not change before the next start. `validate template` is only for templates in a jar.
- `capture` makes these files, see [Templates and sidecar files](#templates-and-sidecar-files). Copy the `.nbt` and the `.sa.json` file from `structureabstractions/exports/` to the folder above, under the name that the mod asks for, and start the game again.

Your mod can read the result after the library's post-initialization, without a world, for example in `FMLLoadCompleteEvent`: `StructureAbstractionsApi.typeStatus(type)` says whether the type is enabled, and if not, why. `StructureAbstractionsApi.templateMarkers(type)` gives the markers of each template as built, not turned, so your mod can refuse a house without its `spawn` marker. The answer for a type from a structure file is provisional until a world is loaded, because its loot tables can be different in each world. Ask again then.

### Creatures

A creature place is a spot in a template where creatures arrive when a player comes near. The sidecar file (the guide calls it the settings file) names the place, and either the file or your code says which creatures belong to it. The form of the file, and what authors must know about stats, room, random extras and the cost for a server, stand in [Structures without code](docs/structures-without-code.md#creatures). In code:

```java
StructureTypeSpec.builder()
        .template(new ResourceLocation("examplemod", "crypt"))
        .underground(20, 50)
        .chance(0.02)
        .creatures("guards", CreatureSet.returning(20).mostAlive(4).wait(10, 40)
                .group(3, CreatureEntry.of(new ResourceLocation("minecraft:skeleton")).count(2, 3))
                .group(1, CreatureEntry.of(new ResourceLocation("minecraft:zombie")))
                .build())
        .creatures("boss", CreatureSet.once()
                .group(1, CreatureEntry.of(new ResourceLocation("minecraft:wither_skeleton"))
                        .data("{CustomName:\"Keeper\",Attributes:[{Name:\"generic.maxHealth\",Base:80.0}]}"))
                .build())
```

- The sidecar file of `crypt` then has `"format": 3` and `"creatures": [{"name": "guards", "pos": [4, 1, 4]}, {"name": "boss", "pos": [8, 1, 8]}]`. A place that gets its groups from the file and from code, or from neither, disables the type.
- One group is chosen at random for each arrival, by weight. `once()` places make their group one time for each structure. `returning(total)` and `withoutEnd()` places make groups again.
- `mostAlive` and `wait` are only for places that come again. A wait is 1 to 1,000,000 seconds.
- A creature gets the stats of its mod and of the pack, as one that the game makes. Values that you write in `data` count, and mods that multiply stats multiply them too.
- Cost, measured on one computer: with 300 living creatures in three castles a server tick took 3.5 ms on average, 0.02 ms of it in the library. While 116 creatures arrived in one castle, the longest tick was 42 ms. A place that finds no room tries again and again: 40 such places together, each with a spread of 16, cost 0.8 ms in each tick on average.
- `optional()` leaves a creature out when its mod is not there. Without it, the type is disabled.
- More options: `distance` is how near a player must be (1 to 128 blocks, 32 by default), `spread` is how far from the place a creature may appear (0 to 16 blocks, 2 by default), and `withoutExtras()` leaves out the random things that the game gives a creature.
- Creatures do not disappear when players go away, they can leave the building, and they do not count in the game's limit for natural monsters. You do not need `PersistenceRequired`.
- The library does not tell your mod when a creature arrives or dies, or which structure it came from. The API has no event for it. To know a creature again in your own event code, give it a tag of your own in `data`, for example `{Tags:["examplemod_keeper"]}`.
- What a place made is saved with its land. The creatures themselves are read from the present template and code, also for structures that stand already.

### Chest loot and your handlers

A structure file or a loot change of the pack maker can give loot to the chests of a type, see [Change the loot of other structures](docs/structures-without-code.md#change-the-loot-of-other-structures). It is given when the structure is complete. In each chunk your marker handlers run first, also in a chunk that loads later. The loot takes the place of what the template and those handlers put in. A handler that fills a chest later wins. A chest that must hold a certain item, such as a key, is best filled later, or the item given in another way.

### Place a structure on request

Your mod can ask the library to place a structure at a spot and in a turn that you choose. The library checks the spot with the rules of world generation, without the chance, and builds the whole structure before the call returns.

```java
static final ResourceLocation HOUSE = new ResourceLocation("examplemod", "house");
static final String KEY = "examplemod:first_house";

/**
 * Tries one spot. Call it from a server tick or a command, never from a world generator.
 * False means: call it again in a later tick; after a refusal, with another spot.
 */
static boolean placeHouse(WorldServer world, int x, int z) {
    PlacementAnswer answer = StructureAbstractionsApi.lookup(world, KEY);
    if (!answer.status().keyUsed()) {
        Rotation rotation = Rotation.CLOCKWISE_90;
        RequiredChunks needed = StructureAbstractionsApi.requiredChunks(HOUSE, x, z, rotation);
        if (needed == null) {
            LOGGER.warn("No house: {}, rotation {}", StructureAbstractionsApi.typeStatus(HOUSE), rotation);
            return true;
        }
        if (StructureAbstractionsApi.typeStatus(HOUSE).tooBigForRequest() != null) { // for a type with one template, no spot can help
            LOGGER.warn("No house: {}", StructureAbstractionsApi.typeStatus(HOUSE).tooBigForRequest());
            return true;
        }
        for (int cx = needed.minChunkX(); cx <= needed.generateMaxChunkX(); cx++) {
            for (int cz = needed.minChunkZ(); cz <= needed.generateMaxChunkZ(); cz++) {
                world.getChunk(cx, cz);
            }
        }
        answer = StructureAbstractionsApi.request(world, HOUSE, x, z, rotation, KEY);
    }
    switch (answer.status()) {
        case COMPLETED: // also when the house was built earlier, for example before a restart
            for (MarkerPosition marker : answer.markers()) {
                if (marker.name().equals("spawn")) {
                    useHouse(marker.pos());
                }
            }
            return true;
        case NOT_READY:
            return false;
        case REJECTED:
            if (answer.rejectionReason() != RejectionReason.DIMENSION && answer.rejectionReason() != RejectionReason.LIMIT) {
                return false;
            }
            break;
        default: // also a status that a later version adds
            break;
    }
    LOGGER.warn("No finished house: {}", answer);
    return true;
}
```

- **The spot.** `x` and `z` are the lowest corner of the turned template. The library finds the height. When the type has several templates, the library picks one of them, and `placement().template()` says which. To choose it yourself, register one type for each template.
- **The land.** A request never loads or generates land. `requiredChunks` says which chunks must be there. Load all of them, up to `generateMaxChunkX` and `generateMaxChunkZ`, because the game decorates a chunk only when its neighbours exist.
- **The moment.** Ask on the server thread, from a server tick or a command. While the game makes land, for example in a world generator or in a marker handler of a structure that world generation placed, the answer is "not ready", also for another spot. Ask again in a later tick.
- **The key.** The key is your name for this one structure. One key starts at most one build in a dimension of a save, also after a restart or a crash. Nothing frees a used key. Start it with your mod id. It has 1 to 200 characters and no control characters, such as a line break.
- **Two more rules.** A request is refused with `visited` when a player ever had a chunk of the spot in view distance, and with `occupied` when a block with saved data, such as a chest, a spawner or a furnace, is in the space that the structure fills or changes. The library does not see a structure of an unsupported mod that has no such block. In a few cases it cannot know of a visit: a short visit under 1.1.0 or older that ended in a crash, and the far edge of a player's view when the server stopped while the player was there.
- **Size.** A request may write at most 600,000 blocks, because the server waits while it builds. Blocks of the template, cells of its `clear` boxes, and the foundation or fill below count; boxes that overlap count twice. Above the limit the answer is `REJECTED` with the reason `TOO_BIG`. A spot with less water or less slope below may still fit. `typeStatus(type).tooBigForRequest()` names the templates that are too big at every spot. To offer several sizes, register one type for each template and ask for the next smaller one. World generation has no such limit.
- **Time.** On the test computer, a structure just below the limit took 0.25 to 0.6 seconds. Making new land takes more time. In a world with 500 requested houses, each build took 0.07 to 0.08 seconds more.
- **Exceptions.** `request` and `lookup` throw an `IllegalStateException` on another thread than the server thread and for a client world. Every method of `StructureAbstractionsApi` throws one before the library's post-initialization.

`request` and `lookup` give the same kind of answer. A lookup loads no chunk, changes nothing, and works also when the structure type or its template is gone.

| Status | Meaning | Key | What your mod does |
| --- | --- | --- | --- |
| `COMPLETED` | The structure is finished. `placement()` has its facts, and `markers()` each marker with its position and facing in the world. | used | Use the structure. |
| `SUSPENDED` | The build started and stopped. `text()` has the reason. | used | Do not use the place. `resolve retry` can finish some of these builds; `resolve release` frees the space, never the key. |
| `UNRESOLVED` | A build started, and nothing shows that it finished, for example after a crash. Or the saved keys cannot be read; then `placement()` is null and nothing is built. | used | Do not use the place, and do not ask under another key: there may be a whole structure or a part of one. |
| `NOT_FOUND` | Only from `lookup`: no build ever started under this key. | free | Ask for the structure. |
| `REJECTED` | A rule refused the spot. `rejectionReason()` names it. Nothing changed. | free | Try another spot with the same key. Another spot does not help against `dimension` and `limit`, and against `too big` only when less foundation or fill is needed there. |
| `NOT_READY` | A chunk is not loaded or not decorated, or the game makes land now. Nothing changed. | free | Load the chunks of `requiredChunks()` and ask again later. |
| `ERROR` | The request cannot be answered, for example for a disabled type. `text()` has the reason. Nothing changed. | free | Tell the user. Asking again gives the same answer until the cause is gone. |

A later version can add a status. Treat a status you do not know as "not completed", and ask `status().keyUsed()` whether the key is used.

After a crash or a forced stop the library never builds a second structure under the same key, and it answers `UNRESOLVED` when it cannot prove that the build finished. It does not finish or repair the build, and it makes no promise after a power loss or with a damaged save.

### Furniture and blocks of other mods

A template can hold full chests, beds, doors, signs and blocks of other mods. Capture it with `contents` to keep what is in the containers. The library writes the saved data of each block as captured, with its new x, y and z, and turns the block as the game or the block's own mod supports it.

**Other positions and directions inside a block's saved data are not changed.** They still point at the place where you captured the structure. Two examples, tested with Simple Storage Network 2.0.1 and Colossal Chests 1.7.3:

- **Simple Storage Network.** Each cable saves its own position, the position of the network's master, and the side of its inventory. In a turned house the network found nothing at first.
- **Colossal Chests.** The interface of a big chest saves the position of the chest's core. The core saves the positions of its interfaces, and the turn and the middle of the chest for drawing it. The items are in the chest, but a network joined to the interface never found them. In the world where the house was captured, the network used the chest at the old place instead.

Your mod can put such data right: for a request, right after it returns and in the same tick; for world generation, in a marker handler. After a request, find the blocks from `placement().anchor()` to `placement().highestCorner()`, both corners included: that is the box of the whole turned template, and it stays the same when the template changes later. In a marker handler, work from the marker's position and facing. Read the saved data of the block, write the new positions, the dimension and the turned directions, make a new tile entity from that data, and set it in the world. A new one is needed, because the old one can already have used the old position. In the test, done after a request, this was enough: the network reached the items of the chest in all four turns, also after a restart. The test mod's code is in [StorageRepair.java](src/pilot/java/com/mahghuuuls/structureabstractions/pilot/StorageRepair.java). It is for one network and one big chest in a house. Nobody looked at the repaired chest in a game client, and other blocks of these mods were not tested.

Rails choose their own direction when they are placed, as with the game's own structure blocks. A line of rails keeps its line. One rail alone always lies north to south.

### Markers

`MarkerHandler.onMarker(MarkerContext)` runs once per marker of each completed placement, after every block is built and the entrances are checked. The context gives the world, the position, the facing after rotation, the marker name, the structure type and the placement id. It is valid only during the call. The library saves the chunk of the marker after the call. A handler that fills a container in another chunk must call `markDirty()` on that chunk itself, because setting a loot table does not do it.

A handler is not called again after a reload or a normal restart. After a crash or a forced stop, a call can be repeated or missed. A handler that throws counts as called. When an entrance is blocked, or a container at a marker already holds items or a loot table, the placement is suspended and no marker is handed off. A template whose marker container already holds items or a loot table is refused at load, which disables its type.

## Commands

`/structureabstractions`, also `/sa` when no other mod owns that name. Operator level 2; `resolve` and `creatures` need level 3. No command loads or generates terrain.

- `types`: each structure type, its settings, or why it is disabled.
- `files [check [name]]`: every structure file, loot file and loot change of the pack template folder and what is wrong with it; `check` reads the files as they are now.
- `creatures stop <id>`: no creature arrives any more in the places of one placement. Needs level 3.
- `locate <type>`: completed placements of a type in your dimension, nearest first.
- `requests [page]`: the keys under which mods requested a structure in your dimension, each with its answer, type and place.
- `inspect [id]`: one placement, or the one you stand in, with its key when a mod requested it, its spaces and markers, and its built, pending and failed parts.
- `stats`: counts since the server started, rejections per reason, and check and build times. Each structure's first outcome since the server started, completed or suspended, is counted once, also after a retry; markers handed off count every hand-off, a retry's too; build times count world generation and the recovery of an interrupted build when its world loads, not a retry.
- `adapters`: each adapter's state and what it promises.
- `externals [radius]`: structures from supported mods recorded or cancelled near you.
- `testplace <type> <x> <z> [rotation] [seed=<number>] [big]`: places a structure at a chosen spot under every placement rule. It is marked as a test and takes no occurrence slot. It has the size limit of a request; `seed=` arranges the rooms of a type with random rooms in another way, and `big` at the end builds a larger one anyway, and the server can stop for some seconds.
- `suspended`, `resolve <release|retry> <id>`: list suspended placements, with the stopped part and the reason, then free their space or retry them. A structure built in parts is retried when the chunks of its parts are loaded.
- `clashes`: placements that later world generation changed.
- `capture`, `declare`, `validate`: make and check a template from an area of a world. Files go to `structureabstractions/exports/` in the server folder.
- `debug detailed <on|off>`, `debug vanilla [radius]`, `debug verify <id|all>`: one log line per candidate; vanilla structure boxes near you; a placement's template blocks compared with the world, in loaded chunks only.

## Configuration

`config/structureabstractions.cfg`. Changes take effect at the next start.

- `general.clashReports` (default `true`): log a warning when other generation changes a finished library structure.
- `general.detailedLogging` (default `false`): log one line per structure candidate, and one per request of a mod that is answered "not ready". Other answers to requests are always logged.
- `general.developerPausePoints` (default `false`): for testing the library itself; leave it off.
- `general.structureCreatures` (default `true`): when it is off, no creature arrives at a creature place. Places keep their numbers and go on when it is on again.
- `general.avoidStructures` (default `SilverDungeon` and `GoldDungeon`, of the Aether): structures of other mods that the library keeps clear of, one name on each line. A name is the file name in the `data` folder of the dimension, without `.dat`; capital letters count. It works for structures that a mod records as the game records its own.
- `adapters.<id>` (default `true` each): one switch per supported mod.

Structure types have no config entries. Their values come from the mod or the structure file that registers them.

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
| `natura` | [Natura Legacy](https://www.curseforge.com/minecraft/mc-mods/natura-legacy) 4.6.2 | Redwoods of world generation only. None grows within about 25 blocks of a library placement, also above a deep one. Trees that players plant are not touched. A redwood that stood first keeps structures on and above the ground away; an underground one can stand between its roots. |
| `betternether` | [BetterNether: RotN Edition](https://www.curseforge.com/minecraft/mc-mods/betternether-rotn-edition) 0.1.9.4 | Cities, small buildings and altars. Its smoothing and its gravel leave the ground of a placement alone. Bone piles and plants are not covered. Its command can still name a cancelled city. |
| `netherbackport` | [Unseen's Nether Backport](https://www.curseforge.com/minecraft/mc-mods/unseens-nether-backport) 0.9 | Bastions and the ruined portals of the Nether. Not its ruined portals of the overworld, its plants and its basalt deltas: one can put lava or basalt into the floor below a planned structure in a cave and leave it half built. Its command can still name a cancelled bastion. |
| `endexpansion` | [End Expansion](https://www.curseforge.com/minecraft/mc-mods/end-expansion-the-lamented-islands) 1.3 | Its fortress, islands, vaults, towers, mines and crypts. Not its caves, camps, small ruins, trees and hills of ash. In the Ash Wastelands such a hill can cover a finished structure, and a cave or a hill can leave a structure half built. |
| `dungeonadditions` | [Unseen's Dungeon Additions](https://www.curseforge.com/minecraft/mc-mods/unseens-dungeon-additions) 1.7.5 | All its large structures. Small things are not covered. |
| `rtg` | [Realistic Terrain Generation Plus](https://www.curseforge.com/minecraft/mc-mods/realistic-terrain-generation-plus) 9.0.4 | Its springs, and the ponds it digs in overworlds of other world types: they stay away from structures that are built in parts. Its trees and boulders can replace a few blocks of a structure. |
| `biomesoplenty` | [Biomes O' Plenty](https://www.curseforge.com/minecraft/mc-mods/biomes-o-plenty) 7.0.1.2445 | Its lakes only, of water, quicksand and other liquids: they stay away from structures that are built in parts. The lava flows of its volcanic island, its trees, plants and other features are not covered. |

The dungeons of [the Aether](https://www.curseforge.com/minecraft/mc-mods/aether) need no adapter: the library keeps clear of the silver and the gold dungeon by name (`avoidStructures`). It cannot know its bronze dungeon, or the platinum dungeon of [Lost Aether Content](https://www.curseforge.com/minecraft/mc-mods/aether-lost-content), before they are built, so these can cut into a structure.

`/structureabstractions adapters` prints the full known-limits text of each adapter. Adapters act only for library placements. They do not stop clashes between two other mods or with vanilla. Other generators are not prevented; when one changes a finished library structure, the server log says so, without naming the mod.

## Saved data

- `data/structureabstractions_ledger.dat` in each dimension's folder: placements, reservations and recorded structures.
- `data/structureabstractions_counts.dat` in the world folder: placement ids and occurrence counts.
- `data/structureabstractions_requests.dat` in the world folder: the structures that mods requested, with their keys. It is saved before the first block of each build.
- `data/structureabstractions_creatures.dat` in each dimension's folder: creatures that are not in the chunk of their place. The places themselves are saved in their chunks, with the tag `StructureAbstractionsCreatures`.
- Each chunk generated with the library carries the tag `StructureAbstractionsNewTerrain`, a chunk that was in a player's view `StructureAbstractionsVisited`, and a chunk with a finished requested structure `StructureAbstractionsBuilds`.

After a server crash or a forced stop, land that the game had not saved is made again, and a structure or a part of one that stood there is then missing. The library does not build it again.

An unreadable data file is copied aside as `<file>.unreadable` and never overwritten. Until the server starts with readable data, placement stays off: in that dimension for a ledger file, in every dimension for a file in the world folder.

1.1.0 saves the ledger in a new format. Worlds saved by 1.0.0 load unchanged. A world saved by 1.1.0 cannot be opened again with 1.0.0: 1.0.0 refuses the newer ledger and places nothing in that dimension.

1.2.0 keeps that format and adds the file of requested structures. Worlds saved by 1.0.0 and 1.1.0 load unchanged. 1.0.0 cannot open a world saved by 1.2.0 either. Do not open a world with requested structures in 1.1.0 again: 1.1.0 does not know them, so it does not keep other structures away from them.

1.3.0 loads worlds saved by 1.0.0, 1.1.0 and 1.2.0 unchanged. As long as a dimension has no sky structure and no island, 1.2.0 can open it again. After that, older versions refuse its ledger and place nothing there.

1.4.0 loads worlds saved by 1.0.0 to 1.3.0 unchanged. 1.3.0 can open a dimension again as long as it has none of the new things: a new kind, a tunnel, a slope, a bridge, random rooms, or any structure in the Nether or the End. After that, 1.3.0 refuses its ledger and places nothing there. One requested structure of a new kind makes 1.3.0 refuse the whole file of requests, and then it places nothing in any dimension.

1.5.0 loads worlds saved by 1.0.0 to 1.4.0 unchanged. Structures that stand already get no creatures when a mod adds creature places to their template later; new ones do.

1.4.0 can open a world of 1.5.0 again, with these limits:
- Creatures that already came stay in the world. 1.4.0 forgets the numbers of creature places in land that it saves, so no more creatures come to finished structures there, also not after a new update to 1.5.0. A half built structure can still get creatures in the parts that 1.5.0 builds later.
- A chest that waits for its new loot, because its land is not loaded, keeps waiting in 1.4.0 and gets the loot in 1.5.0.
- 1.4.0 does not know structure files. Finished structures from them stay. Half built ones are suspended with the reason `missing definition`; after a new update to 1.5.0, `resolve retry <id>` finishes them.
- A mod that needs the new API of 1.5.0, or a sidecar file of format 3, does not work with 1.4.0.

## Building

`gradlew build` writes the mod to `build/libs/`. The test-only pilot and meter mods are built to `build/pilot-libs/` and `build/meter-libs/` and are not part of a release.
