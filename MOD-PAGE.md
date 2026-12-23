A library that places structures for mods built on it: on the ground, underground, in the sky and on islands in the sea. It builds on new terrain only and keeps the structures from overlapping each other, vanilla structures, or structures from the supported mods below. It adds no structures of its own and changes nothing on its own. Install it when a mod you use requires it.
<br>

<span style="color:#d6a100">**AI usage disclaimer:** This mod was developed with AI-agent assistance using [this agent workflow](https://github.com/mahghuuuls/minecraft-1.12.2-mod-agent-workflow). The project owner reviewed the work during development.</span>

## What a mod can place

The buildings in these pictures are examples made for this page. The library placed them, and neither the library nor any download here contains them. Each structure is one saved building, up to 128 by 128 blocks wide. They can appear in the overworld and in dimensions of other mods that have sky light, as the overworld has. The Nether and the End have none, so they get no structures. No dimension of another mod was tested yet.

### In the sky

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/sky-castle.png" alt="A stone castle with green roofs on a floating rock above a forest with a river" width="640"></p>

A structure can float between two heights that its mod sets. At least 32 blocks stay free between it and the ground, or another distance that the mod sets. It never stands above a village, a temple, a mansion, an ocean monument or a structure of a supported mod. When a supported mod wants to build below it later, the library cancels that building where it can. World generation also keeps sky structures 32 blocks away from the world spawn, so that new players do not start on its roof.

### On an island in the sea

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/island.png" alt="A small island with a red and white lighthouse, a house, palm trees and a pier" width="640"></p>

The mod author builds the island: beach, soil, trees and buildings. The library looks for open water and puts the island there, also in a frozen ocean.

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/island-underwater.png" alt="The same island seen under water: the sand ends, and grey stone goes down to the sea floor" width="640"></p>

The same island under water, seen with night vision. Under water, the author built only the sand. The library filled in the grey stone, down to the sea floor. The mod can choose another block for the fill.

### On the ground

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/inn.png" alt="A two-story inn on a meadow with flowers" width="640"></p>

The library removes the trees in the space that the author marked, and keeps clear of the village near this inn. On a slope, it sets the building on the highest ground by default and fills in the ground straight down under its lower side. Spots that are too uneven, or under water when the structure does not allow it, are skipped.

### Underground

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/crypt.png" alt="A torch-lit crypt with stone pillars, a tomb in the middle, barred cells and a chest" width="640"></p>

A structure can lie fully inside solid ground, between two heights that its mod sets, with solid blocks kept around and above it. Spots with caves, water or lava in the way are skipped, so mods that add many more caves make these structures much rarer. The library makes no entrance to it. Players must dig to it, unless its mod adds a way in.

### At a spot the mod chooses

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/cottage.png" alt="A small wooden cottage with a brick roof beside the water" width="640"></p>

A mod asked for this cottage at this spot. A mod can do that for a starter house, for example. The library checks the spot by the rules of world generation and two more: the land was never in a player's view distance, and no chest or other block that stores data stands in the way. Then it builds the whole structure at once, or it refuses, builds nothing and tells the mod why. It never builds the same request twice, not even after a crash. If the game crashes during the build, a part of it can remain, and the library does not finish it.

## What you see in your world

- **No overlaps between library structures.** Every structure placed through the library keeps its space and a gap of empty columns from the others, 32 by default and set by each mod.
- **Keeps clear of vanilla structures.** Library structures stay away from villages, desert and jungle temples, igloos, witch huts, mineshafts, strongholds, ocean monuments and woodland mansions. Sky structures can be above mineshafts and strongholds. Surface structures do not avoid small features such as dungeons and fossils.
- **Only new terrain.** Structures appear only in chunks generated while the library is installed. Older chunks are never changed, so in an existing world they appear in areas not generated yet.
- **Large structures grow in parts.** Until all the terrain around it exists, a large structure can look unfinished, and its mod adds no loot. When building a part cuts through trees, their loose leaves can hang over it for a few minutes, until the game's leaf decay removes them.
- **Very large ones need the sky or the sea.** The tests found no natural spot for a structure of 128 by 128 blocks on land or underground.
- **Changed land stops a build.** If a player, an explosion, another mod or the game's forest rocks in mega taiga change the place of a part that is still to be built, the structure stays unfinished (suspended). An operator can then free its space for other structures.
- **Entrances stay open.** The entrance path is checked again when the structure is finished. If something blocks it, the structure is suspended too: it stays, its mod adds no loot, and an operator can retry it or free its space.
- **Ore can appear in stone.** The game can put ore and dirt into natural stone of a structure, and gravel too when it stands on the ground.

## What a mod author leaves to the library

The author builds the structure in a world and saves it with a command. The author also marks a few things in it: the space to clear, the layer that is level with the ground or the sea, the entrance, and spots for loot. A room underground needs its space marked, or it stays full of stone. A few lines of code then say where the structure may appear. The library does the rest:

- **Finding a spot.** Chance, dimension, biome, height, ground and water are checked for the whole area of the structure, not only for one block.
- **Fitting it in.** Foundations on slopes, the fill below an island, trees in the way, and up to four rotations.
- **Keeping it apart** from other library structures, vanilla structures and the supported mods below.
- **Building it.** In world generation, structures underground, in the sky and on islands, and ground structures wider than 16 blocks, are built part by part as the terrain around them generates. No extra terrain is loaded for it.
- **Protecting it.** The game's lakes and springs are kept out of structures built in parts, and dungeons out of those underground, in the sky and on islands. A marked entrance path stays free of other library structures.
- **Loot and other contents.** The author names a position in the structure, a marker. When the structure is complete, the library calls the mod for each marker, and the mod fills the chest or adds the monster.
- **Remembering it.** Each structure is saved with the world. After a restart, world generation goes on with an unfinished one.
- **Explaining it.** Commands list the structures, find them, and count why spots were refused.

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

With `.island()` instead of `.sky(84, 110)` it goes into the sea, with `.underground(10, 50)` into solid ground, and without that line on the ground. The [README](https://github.com/mahghuuuls/structure-abstractions#for-mod-developers) has the full example, every option, and the steps to save a structure from a world and to test it.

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

Other versions of these mods, and other files of the listed versions, are not tested. At startup, each integration checks that it still fits the installed version's code. If it fits, it is used, and the server log warns that this version was not tested; it can then act differently than with the tested version. If it does not fit, that integration turns off with a warning in the log, and that mod runs as usual but is not coordinated, so its structures can overlap library structures.

Structures these mods built before the library was installed, or while its integration was off, are not known to it. The library keeps only its own structures apart; it does not stop two of these mods, or one of them and a vanilla structure, from overlapping. Each mod's known limits are in the [README](https://github.com/mahghuuuls/structure-abstractions#supported-mods) and in `/structureabstractions adapters`.

Other structure mods are not coordinated, and their structures can overlap library structures. When one changes a finished library structure, the server log reports it.

## For pack authors

- **Install:** on the server, and in the client for single player. Players can join a server without it, though a mod that uses it may need its own client install.
- **Settings:** `config/structureabstractions.cfg` turns on or off each supported mod's integration (`adapters` in the file and the commands), and the log report when another mod or the game changes a library structure. Both are on by default. Changes need a restart. Structure types have no entries here; their rules come from the mod that registers them. You cannot add a structure with the library alone. Every setting is listed in the [README](https://github.com/mahghuuuls/structure-abstractions#configuration).
- **Structure files:** some mods may ask you to provide a structure yourself. Build it and save it with `/structureabstractions capture`; add `contents` to keep what is in chests. Copy the `.nbt` and the `.sa.json` file from `structureabstractions/exports/` in the server folder (the game folder in single player) to `config/structureabstractions/templates/MODID/`, under the name the mod asks for, and restart. `MODID` is the id of that mod. The [README](https://github.com/mahghuuuls/structure-abstractions#pack-templates) has the steps. When a file is missing or wrong, only that structure is off, and the server log gives the reason and the file's path.
- **Commands:** `/structureabstractions`, or `/sa` when no other mod uses that name, for operators. `types` lists every registered structure type and its settings, `adapters` shows each supported mod's state and known limits, `stats` shows what was placed and why spots were refused, `locate` and `inspect` find and describe placed structures, `requests` lists the requested structures whose build started in your dimension (a refused request is in the server log with its reason), and `suspended` and `resolve` list suspended structures and free or retry them.
- **Runtime:** tested on [Cleanroom](https://github.com/CleanroomMC/Cleanroom), which includes [MixinBooter](https://www.curseforge.com/minecraft/mc-mods/mixin-booter). On standard Forge, the integrations other than Recurrent Complex need MixinBooter; without it they stay off and the rest of the library works. Only a short server start without MixinBooter was tested there.
- **Memory:** with library structures, Ancient Warfare 2: Tweaked can generate much more terrain. In one test, a 2 GB server ran out of memory.
- **Speed:** a very large structure with a high chance makes the server stutter while players explore. The chance comes from the mod. On the test computer, a structure of 128 by 128 blocks with a chance of 1 to 2 percent for each chunk stopped the server for 0.35 seconds at most while a player explored. With a mod that replaces the world generator, expect longer stops, about half a second for one large sky structure or island.
- **Updating:** worlds from 1.0.0, 1.1.0 and 1.2.0 load unchanged. Do not go back to 1.2.0 after a world got a sky structure or an island: older versions then place no structures in it. 1.0.0 places none in a world saved by any later version, and 1.1.0 does not know structures that mods requested, so it does not keep other structures away from them.

## For mod developers

Register a structure type with a template, a chance, biome and dimension rules, spacing and an optional occurrence limit. Templates are vanilla structure files from your jar, or files that the pack author provides. A mod can also request a registered type at a chosen spot under its own key, and ask later what became of it, also after a restart. After a crash the answer can be that the library cannot tell whether the build finished. A request builds in one step while the server waits, so it may write at most 600,000 blocks. Cleared space counts too. `capture`, `declare` and `validate` make and check templates; `testplace` places a registered type at a chosen spot. Requests and files from the pack author need 1.2.0; sky structures, islands and structures wider than 64 blocks need 1.3.0. The API, the template sidecar format and the examples are in the [README](https://github.com/mahghuuuls/structure-abstractions#for-mod-developers).

***

Source and issues: [GitHub](https://github.com/mahghuuuls/structure-abstractions)
