# Structure Abstractions

A Minecraft 1.12.2 library that places other mods' structures on new terrain without clashing with each other, with vanilla structures, or with the supported structure mods listed below. It adds no structures of its own.

- Player and pack author page: [MOD-PAGE.md](MOD-PAGE.md)
- Release history: [CHANGELOG.md](CHANGELOG.md)
- License: [MIT](LICENSE); third-party notices: [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)

## Identity and installation

- Mod ID `structureabstractions`, version 1.3.0, Java 8 bytecode, Forge 1.12.2 artifact.
- Tested on [Cleanroom](https://github.com/CleanroomMC/Cleanroom) 0.7.21-alpha dedicated servers, and briefly in a single-player world. On standard Forge, only a short dedicated server start without MixinBooter was tested: structures were placed, and the adapters stayed off.
- Server side only. The library registers no blocks, items or packets, so clients without it can join (`acceptableRemoteVersions = "*"`), also clients without Forge. A mod that uses the library may still need its own client install for its own blocks or items.
- No required dependencies. The adapters for the supported mods, except Recurrent Complex, need [MixinBooter](https://www.curseforge.com/minecraft/mc-mods/mixin-booter), which Cleanroom includes. Without it, those adapters report `off: Mixin runtime missing` and the rest of the library works.
- Only chunks generated while the library is installed get structures. Existing land is never changed.

## For mod developers

Everything in the package `com.mahghuuuls.structureabstractions.api` is the public API. Other packages are internal and can change. It has three parts: register structure types, get a call for each marker, and [place a structure on request](#place-a-structure-on-request).

There is no Maven repository. Compile against the release jar, for example through [CurseMaven](https://www.cursemaven.com/) (`curse.maven:<slug>-<project id>:<file id>`) with your build's deobfuscation step (`rfg.deobf` on RetroFuturaGradle, `deobfCompile` on ForgeGradle 2.3). The `required-after` dependency makes the library load first and be present at runtime. The 1.1.0, 1.2.0 and 1.3.0 APIs only add to the API before them. A type wider than 16 columns, or one that calls `underground`, needs 1.1.0: declare `required-after:structureabstractions@[1.1.0,)`. Requests and pack templates (`StructureAbstractionsApi`, `onlyOnRequest`, `packTemplate`) need 1.2.0. Sky and island types, and types wider than 64 columns, need 1.3.0: declare `required-after:structureabstractions@[1.3.0,)`.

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
| `allowDimensions(Integer...)`, `denyDimensions(Integer...)` | Dimension whitelist and blacklist. The blacklist wins. Dimensions without sky light are never eligible. | all dimensions with sky light |
| `allowBiomes(ResourceLocation...)`, `denyBiomes(...)` | Biome registry names. Deny lists win, and a biome must pass every allow list that is not empty, so a name list and a type list together must both accept it. | all biomes |
| `allowBiomeTypes(String...)`, `denyBiomeTypes(...)` | Forge `BiomeDictionary` type names, such as `PLAINS`. | all types |
| `biomeCheck(StructureTypeSpec.BiomeCheck)` | `FOOTPRINT` checks every footprint column; `ANCHOR` checks only the anchor column. | `FOOTPRINT` |
| `spacing(int)` | Empty columns kept between this type's structure space and any other placement's. When two types ask different spacing, the larger applies. | 32 |
| `spacingGroup(String)`, `shareColumnsWith(String...)` | Lets two placements stand closer when one stands above the other over a common column without their spaces meeting, and both groups allow it. | no group |
| `rotations(Rotation...)` | Allowed rotations: `NONE` (north), `CLOCKWISE_90` (east), `CLOCKWISE_180` (south), `COUNTERCLOCKWISE_90` (west). | all four |
| `occurrenceLimit(int, StructureTypeSpec.LimitScope)` | Upper bound per save (`SAVE`) or per dimension (`DIMENSION`). 0 means no limit. A slot is never freed by looting or breaking the structure. Test placements do not count. | no limit |
| `maxGroundVariation(int)` | Largest ground height difference across the footprint. | 2; 4 for a type wider than 16 columns, 6 above 32, 8 above 64 |
| `foundationDepth(int)` | Deepest foundation the library may build under floor columns. It fills air, liquids, plants, leaves, logs, snow, and sand or gravel that would fall. 0 means none. | 4; 6 for a type wider than 16 columns, 8 above 32, 10 above 64 |
| `hillsideExcavation(boolean)` | Off: the ground layer sits on the highest ground and no ground above it is removed. On: it sits on the lowest ground and clear spaces may cut into the slope, within the ground variation limit. | off |
| `allowWater(boolean)` | Accepts footprint columns topped with water. Lava is never accepted. | off |
| `onMarker(String, MarkerHandler)` | Calls the handler once for each marker of that name in each completed placement. | none |
| `underground(int minY, int maxY)` | Places the type underground: its structure space lies fully below the ground surface, from `minY` to `maxY`, in solid ground. `minY` is at least 5. Rooms need a `clear` box in the sidecar file, or they stay full of stone. Ground variation, foundation, hillside excavation and water do not apply. | on the surface |
| `undergroundShell(int)` | Solid blocks kept around an underground structure space, on every side and below it. | 1 |
| `undergroundCover(int)` | Solid blocks kept above every column of an underground structure space. | 4 |
| `sky(int minY, int maxY)` | Places the type in the air: the lowest layer of the template gets a height from `minY` to `maxY`. The whole template must end at y 255 or below. Ground variation, foundation, hillside excavation and water do not apply. | on the surface |
| `skyFreeDistance(int)` | Free blocks between a sky structure and the ground or water below every column, at least 1. | 32 |
| `island()` | Places the type in the sea: the `ground_level` layer of the template is level with the top water block, y 62 in a normal world. Ground variation, foundation, hillside excavation and water do not apply. | on the surface |
| `waterDepth(int min, int max)` | The depths the water may have under an island, from the surface to the floor, the surface block counted. | `min`: the template layers below `ground_level`, at least 1; no `max` |
| `islandFill(IBlockState)` | The block between an island and the sea floor. It must be a full solid block without saved data. | stone |

A template's structure space, terrain-change space and access protection must fit inside 128 by 128 columns in every rotation. Library structures also keep 4 blocks away from vanilla structures and from structures that the supported mods recorded.

### Types built in parts

A surface type up to 16 columns wide is placed in one step, as in 1.0.0. A wider type, and every underground, sky and island type, is planned once and built in parts:

- The candidate is decided once, when the first chunk its spaces can reach populates. The ground of chunks not generated yet is read from a preview of the world's own generator; no chunk is generated or loaded for it. A candidate that reaches an explored chunk that is not loaded is refused with `old terrain`.
- When it is approved, its whole space and its occurrence slot are reserved at once. It is then built one part per population area (the 16 by 16 columns one chunk's population writes into), as each area populates. It keeps its reservation and slot while parts wait.
- Each part is checked before it is written. A player's or an explosion's change in its space, a supported mod's structure recorded there since the plan, ground outside the type's limits, or an opening in an underground part's ground, suspends the placement. `resolve retry` checks it again on the real blocks.
- Markers are handed off once, when the last part is built, or when the marker's chunk next loads.
- While such a placement exists, the game's lakes and springs are kept out of the chunks around it. Around an underground, sky or island placement the game's dungeons, fossils and gravel veins are also kept out; the other ores are not.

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

As for the other types, dimensions without sky light, such as the Nether and the End, get none.

### Large types

- Use a low chance for types wider than 64 columns: 0.02 or less. On the test computer, a type of 128 by 128 with a chance of 0.01 to 0.02 stopped the server for 0.35 seconds at most while a player explored. With a chance of 1 it can stop for seconds.
- Do not expect types of 128 by 128 on natural land or underground. The test runs found no room for one. Use them in the sky, in the sea, or by request.
- One decision about an underground type of 128 by 128 can take 0.6 seconds in a world without caves. With another land generator, a decision about a large sky or island type can take about 0.5 seconds.
- Capturing a very large area needs much free memory. Give the game more than usual for it.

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

To make a template from blocks in a world: `capture <name> <x1> <y1> <z1> <x2> <y2> <z2>` saves `<name>.nbt`, `<name>.sa.json` and `<name>.capture.json` to `structureabstractions/exports/` in the server folder, with containers emptied unless you add `contents`. It empties containers that save their items as vanilla does, the chests of Colossal Chests, and the crafting grid of the Storage Request Table and the Controller of Simple Storage Network. Other blocks of mods can keep items, such as the upgrades in a storage cable; the command then names their positions. `declare <name> marker|access|clear|preserve|terrain_change|structure_space|ground_level ...` adds declarations using world positions, and `validate export <name>` runs the registration checks on it. `validate template <id>` and `validate type <id>` check a template or a registered type that your mod ships. Copy the `.nbt` and `.sa.json` files into `assets/<namespace>/structures/` in your mod; the `.capture.json` file only records where it was captured.

### Pack templates

With `packTemplate` the pack maker, not your jar, provides the template. The file of `examplemod:houses/oak` is `config/structureabstractions/templates/examplemod/houses/oak.nbt`, with its optional sidecar `oak.sa.json` beside it. For the pack maker:

- The files are read once, when the game starts. A change needs a restart. On a server, only the files of the server count.
- Use small letters, digits, `_`, `-` and `.` in folder and file names. Windows also finds a file with capital letters; a server on Linux does not.
- The files are checked like those in a jar. When one is missing or wrong, that structure type is off and the others keep working. The log names the type, the reason and the path of the file.
- `validate type <id>` checks the files as they are now. The type in the game does not change before the next start. `validate template` is only for templates in a jar.
- `capture` makes these files, see [Templates and sidecar files](#templates-and-sidecar-files). Copy the `.nbt` and the `.sa.json` file from `structureabstractions/exports/` to the folder above, under the name that the mod asks for, and start the game again.

Your mod can read the result after the library's post-initialization, without a world, for example in `FMLLoadCompleteEvent`: `StructureAbstractionsApi.typeStatus(type)` says whether the type is enabled, and if not, why. `StructureAbstractionsApi.templateMarkers(type)` gives the markers of each template as built, not turned, so your mod can refuse a house without its `spawn` marker.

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

`MarkerHandler.onMarker(MarkerContext)` runs once per marker of each completed placement, after every block is built and the entrances are checked. The context gives the world, the position, the facing after rotation, the marker name, the structure type and the placement id. It is valid only during the call.

A handler is not called again after a reload or a normal restart. After a crash or a forced stop, a call can be repeated or missed. A handler that throws counts as called. When an entrance is blocked, or a container at a marker already holds items or a loot table, the placement is suspended and no marker is handed off. A template whose marker container already holds items or a loot table is refused at load, which disables its type.

## Commands

`/structureabstractions`, also `/sa` when no other mod owns that name. Operator level 2; `resolve` needs level 3. No command loads or generates terrain.

- `types`: each structure type, its settings, or why it is disabled.
- `locate <type>`: completed placements of a type in your dimension, nearest first.
- `requests [page]`: the keys under which mods requested a structure in your dimension, each with its answer, type and place.
- `inspect [id]`: one placement, or the one you stand in, with its key when a mod requested it, its spaces and markers, and its built, pending and failed parts.
- `stats`: counts since the server started, rejections per reason, and check and build times. Each structure's first outcome since the server started, completed or suspended, is counted once, also after a retry; markers handed off count every hand-off, a retry's too; build times count world generation and the recovery of an interrupted build when its world loads, not a retry.
- `adapters`: each adapter's state and what it promises.
- `externals [radius]`: structures from supported mods recorded or cancelled near you.
- `testplace <type> <x> <z> [rotation] [big]`: places a structure at a chosen spot under every placement rule. It is marked as a test and takes no occurrence slot. It has the size limit of a request; `big` at the end builds a larger one anyway, and the server can stop for some seconds.
- `suspended`, `resolve <release|retry> <id>`: list suspended placements, with the stopped part and the reason, then free their space or retry them. A structure built in parts is retried when the chunks of its parts are loaded.
- `clashes`: placements that later world generation changed.
- `capture`, `declare`, `validate`: make and check a template from an area of a world. Files go to `structureabstractions/exports/` in the server folder.
- `debug detailed <on|off>`, `debug vanilla [radius]`, `debug verify <id|all>`: one log line per candidate; vanilla structure boxes near you; a placement's template blocks compared with the world, in loaded chunks only.

## Configuration

`config/structureabstractions.cfg`. Changes take effect at the next start.

- `general.clashReports` (default `true`): log a warning when other generation changes a finished library structure.
- `general.detailedLogging` (default `false`): log one line per structure candidate, and one per request of a mod that is answered "not ready". Other answers to requests are always logged.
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
- `data/structureabstractions_requests.dat` in the world folder: the structures that mods requested, with their keys. It is saved before the first block of each build.
- Each chunk generated with the library carries the tag `StructureAbstractionsNewTerrain`, a chunk that was in a player's view `StructureAbstractionsVisited`, and a chunk with a finished requested structure `StructureAbstractionsBuilds`.

An unreadable data file is copied aside as `<file>.unreadable` and never overwritten. Until the server starts with readable data, placement stays off: in that dimension for a ledger file, in every dimension for a file in the world folder.

1.1.0 saves the ledger in a new format. Worlds saved by 1.0.0 load unchanged. A world saved by 1.1.0 cannot be opened again with 1.0.0: 1.0.0 refuses the newer ledger and places nothing in that dimension.

1.2.0 keeps that format and adds the file of requested structures. Worlds saved by 1.0.0 and 1.1.0 load unchanged. 1.0.0 cannot open a world saved by 1.2.0 either. Do not open a world with requested structures in 1.1.0 again: 1.1.0 does not know them, so it does not keep other structures away from them.

1.3.0 loads worlds saved by 1.0.0, 1.1.0 and 1.2.0 unchanged. As long as a dimension has no sky structure and no island, 1.2.0 can open it again. After that, older versions refuse its ledger and place nothing there.

## Building

`gradlew build` writes the mod to `build/libs/`. The test-only pilot and meter mods are built to `build/pilot-libs/` and `build/meter-libs/` and are not part of a release.
