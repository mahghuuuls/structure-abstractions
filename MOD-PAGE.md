A library that places structures for mods built on it: on the ground, underground, in caves, in the sky, at the coast and in the sea, also in the Nether and the End. The structures can have creatures in them. It builds on new terrain only and keeps the structures from overlapping each other, vanilla structures, or structures from the supported mods below. It adds no structures of its own and changes nothing on its own. Install it when a mod you use requires it, or when you want to add your own buildings to a world [without writing a mod](https://github.com/mahghuuuls/structure-abstractions/blob/main/docs/structures-without-code.md).
<br>

<span style="color:#d6a100">**AI usage disclaimer:** This mod was developed with AI-agent assistance using [this agent workflow](https://github.com/mahghuuuls/minecraft-1.12.2-mod-agent-workflow). The project owner reviewed the work during development.</span>

## What a mod can place

The buildings in these pictures are examples made for this page. The library placed them in test worlds, most of them with a high chance, so they stand closer together than in a normal game. Neither the library nor any download here contains them. Most structures are one saved building, up to 128 by 128 blocks wide. A bridge and a dungeon of random rooms are joined from several saved pieces.

### In the sky

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/sky-castle.png" alt="A stone castle with green roofs on a floating rock above a forest with a river" width="640"></p>

A structure can float between two heights that its mod sets. At least 32 blocks stay free between it and the ground, or another distance that the mod sets. It never stands above a village, a temple, a mansion, an ocean monument, an End city or a structure of a supported mod. When a supported mod wants to build below it later, the library cancels that building where it can. World generation also keeps sky structures 32 blocks away from the world spawn, so that new players do not start on a roof.

### On an island in the sea

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/island.png" alt="A small island with a red and white lighthouse, a house, palm trees and a pier" width="640"></p>

The mod author builds the island: beach, soil, trees and buildings. The library looks for open water and puts the island there, also in a frozen ocean.

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/island-underwater.png" alt="The same island seen under water: the sand ends, and grey stone goes down to the sea floor" width="640"></p>

The same island under water, seen with night vision. Under water, the author built only the sand. The library filled in the grey stone, down to the sea floor. The mod can choose another block for the fill.

### At the coast

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/harbor.png" alt="A harbor at the edge of a forest: a storehouse on a stone quay, two wooden piers and a small boat in the sea" width="640"></p>

A harbor needs land behind it and the sea in front. The author marks the front, and the library turns the building until its front faces the sea. Lakes and rivers do not count as the sea. Under the back part, the library fills in ground up to 20 blocks deep, so a harbor can stand on a high wall.

### A ship at sea

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/ship.png" alt="A wooden ship with striped sails in the sea near a coast" width="640"></p>

A ship lies in the water at the depth that its author marked. The library fills nothing below it, and the rooms inside stay dry. It does not move.

### On the ground

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/inn.png" alt="A two-story inn on a hillside, with a soft slope of grass around its lower side" width="640"></p>

The library removes the trees in the space that the author marked, and keeps clear of villages. On a slope, it sets the building on the highest ground by default. Its lower side gets a wall of earth, or a soft slope when the mod turns that on, as in this picture. Spots that are too uneven, or under water when the structure does not allow it, are skipped.

### In the side of a mountain

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/mountain-gate.png" alt="A carved stone gate with a gold crown in the side of a mountain" width="640"></p>

The back of the building goes into the mountain, and its front looks out. The library finds a side that is steep enough and turns the building to it.

### Bridges

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/bridge.png" alt="A stone bridge with a tower at each end over a gap" width="640"></p>

The author saves two ends and a middle piece. The library finds a gap and repeats the middle piece until the bridge fits it. The whole bridge, with both ends, is at most 64 blocks long, or up to 128 when the mod says so.

### On cave floors and ceilings

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/cave-camp.png" alt="A small camp with two tents and a fire on the floor of a cave" width="640"></p>

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/nether-nest.png" alt="A round keep of nether brick that hangs from the ceiling of the Nether" width="640"></p>

A structure can stand on the floor of a cave or hang from its ceiling. The Nether has room for larger ones, up to about 32 by 32 blocks. Caves of the overworld are narrow, so only small structures fit there, and mods with bigger caves help.

### Underground

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/crypt.png" alt="A torch-lit crypt with stone pillars, a tomb in the middle, barred cells and a chest" width="640"></p>

A structure can lie fully inside solid ground, between two heights that its mod sets, with solid blocks kept around and above it. Spots with caves, water or lava in the way are skipped, so mods that add many more caves make these structures much rarer. Without a way in, players must dig to it.

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/surface-path.png" alt="A tunnel opens in the grass of a forest, and its steps go down" width="640"></p>

The mod can ask for a way in: a tunnel to a cave near the structure, a tunnel with steps up to the surface, or the shorter of the two. It starts at a door that the author marked. When no way works, the library does not build there. A tree or a boulder can sometimes come in front of a tunnel later.

### Dungeons of random rooms

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/random-rooms.png" alt="A dungeon room with lamps on pillars and a red carpet, with a doorway to the next room" width="640"></p>

The author saves single rooms and marks their doors. The library joins them underground, so each dungeon is different. The mod sets how many rooms there are, which ones are rare, and which ones must appear.

### At a spot the mod chooses

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/cottage.png" alt="A small wooden cottage with a brick roof beside the water" width="640"></p>

A mod asked for this cottage at this spot. A mod can do that for a starter house, for example. The library checks the spot by the rules of world generation and two more: the land was never in a player's view distance, and no chest or other block that stores data stands in the way. Then it builds the whole structure at once, or it refuses, builds nothing and tells the mod why. It never builds the same request twice, not even after a crash. If the game crashes during the build, a part of it can remain, and the library does not finish it.

### In the Nether, the End and other dimensions

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/nether-fort.png" alt="A fort of nether brick with four towers and fire bowls in the Nether" width="640"></p>

The mod names the dimensions of each structure. A structure whose mod names none can appear in the overworld and in every dimension of another mod that has sky light, but not in the Nether or the End. [The Aether](https://www.curseforge.com/minecraft/mc-mods/aether) 1.5.4.1 was tested, other dimensions of mods were not. The library keeps clear of the Aether's silver and gold dungeons. Its bronze dungeon, and the platinum dungeon of [Lost Aether Content](https://www.curseforge.com/minecraft/mc-mods/aether-lost-content), can cut into a structure.

- **Overworld:** everything on this page.
- **Nether:** on the ground, underground, on cave floors, on ceilings, random rooms. Natural fire there can burn wood of a structure, so authors should build with stone or nether brick.
- **End:** on the ground, underground, on cave floors, on ceilings, in the sky, in the side of a mountain, bridges, random rooms. World generation places them at least 1,024 blocks from the center. A gateway or a small floating island of the game can damage one.
- **Aether:** everything but islands, ships and harbors.

## Creatures in structures

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/creatures.png" alt="A boss in golden armor and skeletons around a tomb in an underground crypt" width="640"></p>

An author can mark places in a building where creatures appear. They arrive when a player is within 32 blocks, or another distance that the author sets. They appear inside the building, and only where there is room for them. In Peaceful no monster comes.

- **Once or again and again.** A boss comes one time. Guards can come back until a total is reached, or without an end. The author sets how many live at the same time and how long the wait is.
- **Different encounters.** Each place has one or more groups, some of them rarer than others. A creature can have its own name, armor, weapons, health and rider, written as NBT data.
- **Creatures of the game and of mods.** All creatures of the game with a spawn egg, the wither and all of Ice and Fire with a spawn egg were tested. The ender dragon was not. Creatures of other mods work by their name, but were not tested.
- **The stats of your pack.** A creature gets the health and the other stats that its mod and your pack give it, as if the game had made it. This was tested with [Ice and Fire: RotN Edition](https://www.curseforge.com/minecraft/mc-mods/ice-and-fire-rotn-edition) 2.1.0, [Balance Kit](https://www.curseforge.com/minecraft/mc-mods/balance-kit) 1.0.0 and [Scaling Health](https://www.curseforge.com/minecraft/mc-mods/scaling-health) 1.3.42. A health that the author writes is kept, but a mod that multiplies health multiplies it too.
- **Remembered.** The world remembers what each place already sent, also after a restart. A killed boss does not come back, and guards stop at their total. Guards without an end stop only when an operator stops them.
- **Free to move.** Creatures can leave the building, and they do not disappear when players go away.

Structures that stood before a mod added creatures to them stay empty. For your own building, you write the creatures into the `.sa.json` file beside it, as the guide below shows. The creatures of a mod's structure come from that mod, unless it asks you for the building. A pack cannot change them, only turn off the creatures of all structures.

## Add your own building without a mod

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/own-tower.png" alt="A round stone tower with a green roof on a grassy hill" width="640"></p>

1. Build it in a world and save it with `/structureabstractions capture`. Then mark the floor and the free space inside with `/structureabstractions declare`.
2. Put the saved files into `config/structureabstractions/templates/mypack/`.
3. Write a small text file beside them. This one puts the tower into the overworld:

```json
{
  "format": 1,
  "packTemplate": "mypack:tower",
  "allowDimensions": [0],
  "chance": 0.05,
  "spacing": 32
}
```

Save it as `tower.structure.json` and restart the game. The tower then appears in new land. `/structureabstractions files` says whether your file is right. The capture empties the chests. A `loot` line in this file fills them, with a loot table of the game or with your own; the guide shows how.

**[The guide](https://github.com/mahghuuuls/structure-abstractions/blob/main/docs/structures-without-code.md)** shows you each step with a small tower, with skeletons, a boss and your own chest loot. You need no code. All kinds of places on this page work with a file too, except a spot that a mod chooses.

## Change the loot of a structure

A pack can give other loot to the chests of any structure that this library places, also one from a mod. Put a small file, for example `richer.loot_change.json`, into `config/structureabstractions/templates/mypack/` and restart the game:

```json
{
  "format": 1,
  "type": "examplemod:crypt",
  "loot": {"all": "minecraft:chests/end_city_treasure"}
}
```

`type` is the name of the structure, here only an example. `/structureabstractions types` shows the names in your game. The change counts for structures that are finished after it. New loot takes the place of all old loot, so a key that a mod puts into its chest is gone. It does not work for structures of the game, or for those that another mod places itself, such as the supported mods below. The [guide](https://github.com/mahghuuuls/structure-abstractions/blob/main/docs/structures-without-code.md#change-the-loot-of-other-structures) has the details.

## What you see in your world

- **No overlaps between library structures.** Every structure placed through the library keeps its space and a gap of empty columns from the others, 32 by default and set by each mod.
- **Keeps clear of vanilla structures.** Library structures stay away from villages, desert and jungle temples, igloos, witch huts, mineshafts, strongholds, ocean monuments, woodland mansions, Nether fortresses and End cities. Sky structures can be above mineshafts and strongholds. Surface structures do not avoid small features such as dungeons and fossils.
- **Only new terrain.** Structures appear only in chunks generated while the library is installed. Older chunks are never changed, so in an existing world they appear in areas not generated yet.
- **Large structures grow in parts.** Until all the terrain around it exists, a large structure can look unfinished, and its mod adds no loot. When building a part cuts through trees, their loose leaves can hang over it for a few minutes, until the game's leaf decay removes them.
- **Rare spots.** Coasts, mountain sides, cave floors, gaps for a bridge and flat ground in the Nether are rare. A single building of 128 by 128 blocks found almost no spot on land and none underground, but it does in the sky and in a large ocean. The [README](https://github.com/mahghuuuls/structure-abstractions#where-a-type-can-stand) has the numbers.
- **Changed land can stop a build.** If a player, an explosion, another mod or the game changes the place of a part that is still to be built, the structure stays unfinished. If something blocks the marked entrance, the building stands. In both cases it is suspended, and its mod adds no loot. An operator can retry it or free its space.
- **Ore can appear in stone.** The game can put ore and dirt into natural stone of a structure, and gravel too when it stands on the ground.

## What a mod author leaves to the library

The author builds the structure in a world and saves it with a command. The author also marks a few things in it: the space to clear, the layer that is level with the ground or the sea, the entrance, doors, the front, and spots for loot and creatures. A room underground needs its space marked, or it stays full of stone. A few lines of code then say where the structure may appear. The library does the rest:

- **Finding a spot.** Chance, dimension, biome, height, ground and water are checked for the whole area of the structure, not only for one block.
- **Fitting it in.** Foundations and soft slopes, the fill below an island, tunnels to a cave or the surface, trees in the way, and up to four rotations.
- **Building it.** In world generation, only ground structures up to 16 blocks wide without a soft slope are built at once. All others are built part by part as the terrain around them generates. No extra terrain is loaded for it.
- **Protecting it.** The game's lakes and springs are kept out of structures built in parts, and dungeons out of all kinds but those on the ground. A marked entrance path stays free of other library structures.
- **Loot and other contents.** The author names a position in the structure, a marker. When the structure is complete, the library calls the mod for each marker, and the mod fills the chest. For a building from a file, the library puts the loot in.
- **Creatures.** The library makes them when a player comes near, counts them and remembers them.
- **Remembering it.** Each structure is saved with the world. After a restart, world generation goes on with an unfinished one.

These lines register a sky castle:

```java
@SubscribeEvent
public void registerStructures(StructureRegistrationEvent event) {
    ResourceLocation castle = new ResourceLocation("examplemod", "sky_castle");
    event.register(castle, StructureTypeSpec.builder()
            .template(castle)      // assets/examplemod/structures/sky_castle.nbt
            .allowDimensions(0)    // the overworld
            .chance(0.002)         // 1 of 500 chunks tries to place one
            .sky(84, 110)          // the height of its lowest layer
            .build());
}
```

With `.island()` instead of `.sky(84, 110)` it goes into the sea, with `.underground(10, 50)` into solid ground, with `.mountainSide()` into the side of a mountain, and without that line on the ground. The saved building needs the marks for it: a front for a mountain side, the sea level for an island, the space to clear for a room underground. The [README](https://github.com/mahghuuuls/structure-abstractions#for-mod-developers) has the full example, every option, and the steps to save a structure from a world and to test it.

## Supported structure mods

These mods' structures and library structures are kept apart. If a library structure was decided first, the other mod's structure there is cancelled before it builds. If the other mod's structure was decided first, library structures keep away from it. Tested with these versions:

- [Additional Structures](https://www.curseforge.com/minecraft/mc-mods/additional-structures) 2.5.0, shown in the game as Rex's Additional Structures
- [Ancient Warfare 2: Tweaked](https://www.curseforge.com/minecraft/mc-mods/ancient-warfare-2-tweaked) 2.9.20, structures and towns
- [Castle Dungeons](https://www.curseforge.com/minecraft/mc-mods/castle-dungeons) 2.2p1
- [Chocolate Quest Repoured](https://www.curseforge.com/minecraft/mc-mods/cqrepoured) 2.8.0B
- [Doomlike Dungeons](https://www.curseforge.com/minecraft/mc-mods/project-74246) 1.14.17
- [Dungeons2](https://www.curseforge.com/minecraft/mc-mods/dungeons2) 2.1.0
- [Ice and Fire: RotN Edition](https://www.curseforge.com/minecraft/mc-mods/ice-and-fire-rotn-edition) 2.1.0: many dragon dens and myrmex hives near library structures are cancelled, and its structure locator can still point at one that was cancelled
- [Recurrent Complex](https://www.curseforge.com/minecraft/mc-mods/recurrent-complex) 1.4.8.7: its static and child structures cannot be cancelled; when one hits a library structure, the server log reports it
- [Natura Legacy](https://www.curseforge.com/minecraft/mc-mods/natura-legacy) 4.6.2: a redwood that would stand near a library structure does not grow
- [BetterNether: RotN Edition](https://www.curseforge.com/minecraft/mc-mods/betternether-rotn-edition) 0.1.9.4: its cities
- [Unseen's Nether Backport](https://www.curseforge.com/minecraft/mc-mods/unseens-nether-backport) 0.9: its bastions
- [End Expansion](https://www.curseforge.com/minecraft/mc-mods/end-expansion-the-lamented-islands) 1.3: its large structures
- [Unseen's Dungeon Additions](https://www.curseforge.com/minecraft/mc-mods/unseens-dungeon-additions) 1.7.5: its large structures
- [Realistic Terrain Generation Plus](https://www.curseforge.com/minecraft/mc-mods/realistic-terrain-generation-plus) 9.0.4: its springs and ponds stay out of library structures that are built part by part
- [Biomes O' Plenty](https://www.curseforge.com/minecraft/mc-mods/biomes-o-plenty) 7.0.1.2445: its lakes and quicksand stay out of library structures that are built part by part

Other versions of these mods, and other files of the listed versions, are not tested. At startup, each integration checks that it still fits the installed version's code. If it fits, it is used, and the server log warns that this version was not tested; it can then act differently than with the tested version. If it does not fit, that integration turns off with a warning in the log, and that mod runs as usual but is not coordinated, so its structures can overlap library structures.

Structures these mods built before the library was installed, or while its integration was off, are not known to it. The library keeps only its own structures apart; it does not stop two of these mods, or one of them and a vanilla structure, from overlapping. Each mod's known limits are in the [README](https://github.com/mahghuuuls/structure-abstractions#supported-mods) and in `/structureabstractions adapters`.

Other structure mods are not coordinated, and their structures can overlap library structures, except those named in the setting `avoidStructures` below. When one changes a finished library structure, the server log reports it.

## For pack authors

- **Install:** on the server, and in the client for single player. Players can join a server without it, though a mod that uses it may need its own client install.
- **Settings:** `config/structureabstractions.cfg` turns on or off each supported mod's integration (`adapters` in the file and the commands), and the log report when another mod or the game changes a library structure. Both are on by default. `avoidStructures` lists structures of other mods to keep clear of, by the name of their file in the `data` folder of the dimension, without `.dat`; capital letters count. By default it holds the Aether's silver and gold dungeons. It works only for mods that record structures as the game does. Changes need a restart. Structure types have no entries here; their rules come from the mod or the structure file. `structureCreatures` turns off all creatures that come from structures. Every setting is listed in the [README](https://github.com/mahghuuuls/structure-abstractions#configuration).
- **Your own structures and loot:** see the parts "Add your own building without a mod" and "Change the loot of a structure".
- **Buildings for a mod:** some mods may ask you to provide a structure yourself. Build it and save it with `/structureabstractions capture`; add `contents` to keep what is in chests, and `creatures` to keep the living creatures. Copy the `.nbt` and the `.sa.json` file from `structureabstractions/exports/` in the server folder (the game folder in single player) to `config/structureabstractions/templates/MODID/`, under the name the mod asks for, and restart. `MODID` is the id of that mod. The [README](https://github.com/mahghuuuls/structure-abstractions#pack-templates) has the steps. When a file is missing or wrong, only that structure is off, and the server log gives the reason and the file's path.
- **Commands:** `/structureabstractions`, or `/sa` when no other mod uses that name, for operators. `types` lists every registered structure type and its settings, `files` checks your structure and loot files, `adapters` shows each supported mod's state and known limits, `stats` shows what was placed and why spots were refused, `locate` and `inspect` find and describe placed structures, `requests` lists the requested structures whose build started in your dimension (a refused request is in the server log with its reason), and `suspended` and `resolve` list suspended structures and free or retry them. `creatures stop <id>` ends the creatures of one structure.
- **Runtime:** tested on [Cleanroom](https://github.com/CleanroomMC/Cleanroom), which includes [MixinBooter](https://www.curseforge.com/minecraft/mc-mods/mixin-booter). On standard Forge, the integrations other than Recurrent Complex need MixinBooter; without it they stay off and the rest of the library works. Only a short server start without MixinBooter was tested there.
- **Memory:** with library structures, Ancient Warfare 2: Tweaked can generate much more terrain. In one test, a 2 GB server ran out of memory.
- **Speed with creatures:** many living creatures cost the server time, as everywhere in the game. With 300 of them in three castles, a tick took 3.5 of its 50 milliseconds on average on the test computer, and 0.02 of these came from the library. While 116 creatures arrived in one castle, the longest tick was 42 milliseconds.
- **Speed with large structures:** a very large structure with a high chance makes the server stutter while players explore. The chance comes from the mod or from your structure file, and all structures add up. With a chance of 1 to 2 percent for each chunk, looking for a spot for 128 by 128 blocks stopped the test server for up to 0.45 seconds in the normal overworld, and up to 2.2 seconds with [RTG](https://www.curseforge.com/minecraft/mc-mods/realistic-terrain-generation-plus). `stats` shows the slowest search of each structure. The [README](https://github.com/mahghuuuls/structure-abstractions#large-types) has all numbers.
- **Updating:** worlds from 1.0.0 to 1.4.0 load unchanged. You can go back to 1.4.0, with limits: creatures that already came stay, but in land that 1.4.0 saves, no more creatures come to finished structures, also not after you return to 1.5.0. 1.4.0 does not know structure files, so half built structures from them stop until you use 1.5.0 again and the command `resolve retry`. A mod that needs 1.5.0 does not work with 1.4.0. Older versions have more limits; the [README](https://github.com/mahghuuuls/structure-abstractions#saved-data) has the rules.

## For mod developers

Register a structure type with a template, a chance, biome and dimension rules, spacing and an optional occurrence limit. Templates are vanilla structure files from your jar, or files that the pack author provides. Creature places take their creatures from the sidecar file or from code. A mod can also request a registered type at a chosen spot under its own key, and ask later what became of it, also after a restart. After a crash the answer can be that the library cannot tell whether the build finished. A request builds in one step while the server waits, so it may write at most 600,000 blocks. Cleared space counts too. The API, the template sidecar format and the examples are in the [README](https://github.com/mahghuuuls/structure-abstractions#for-mod-developers).

***

Source and issues: [GitHub](https://github.com/mahghuuuls/structure-abstractions)
