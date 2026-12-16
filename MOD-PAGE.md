A library that places structures for mods built on it, on new terrain only, so they do not overlap each other, vanilla structures, or structures from the supported mods below. It adds no structures of its own and changes nothing on its own. Install it when a mod you use requires it.
<br>

<span style="color:#d6a100">**AI usage disclaimer:** This mod was developed with AI-agent assistance using [this agent workflow](https://github.com/mahghuuuls/minecraft-1.12.2-mod-agent-workflow). The project owner reviewed the work during development.</span>

## What it does

- **No overlaps between library structures.** Every structure placed through the library keeps its space and a gap of empty columns from the others, 32 by default and set by each mod.
- **Keeps clear of vanilla structures.** Library structures stay away from villages, desert and jungle temples, igloos, witch huts, mineshafts, strongholds, ocean monuments and woodland mansions. Surface structures do not avoid small features such as dungeons and fossils.
- **Only new terrain.** Structures appear only in chunks generated while the library is installed. Older chunks are never changed, so in an existing world they appear in areas not generated yet.
- **Entrances stay open.** Other library structures never build into a structure's entrance path. The path is checked again when the structure is finished; if something blocks it, the structure is suspended: it stays, its mod does not add loot or other contents, and an operator can retry or release it.
- **Ground fit.** Structures sit on the ground with foundations filled in under them. Spots that are too uneven, or covered by water when the structure does not allow it, are skipped.
- **Large structures.** Structures can be up to 64 by 64 columns. A structure wider than 16 columns is planned once, its whole space is reserved, and it is built part by part as the terrain around it generates; until then it can look unfinished, and its mod adds no loot. When building a part cuts through trees, their loose leaves can hang over it for a few minutes, until the game's leaf decay removes them. The game's lakes and springs are not generated where they would reach it. If the land where a part is still to be built differs from the plan, for example after a player, an explosion or the game's forest rocks in mega taiga biomes changed it, the structure is suspended unfinished, and an operator can release it.
- **Underground structures.** A structure can be placed fully inside solid ground, between two heights its mod sets, with solid blocks kept around and above it, and is built part by part in the same way. Spots with caves, water or lava in the way are skipped, so mods that add many more caves make underground spots much rarer, most of all for larger structures. The game does not generate lakes, springs, dungeons or fossils where they would reach it.
- **Structures on request.** A mod can ask for one structure at a spot it chooses, for example a starter house. The same checks apply. A request is also refused where the land was ever in a player's view distance, and where a block that stores data, such as a chest or a furnace, stands in the structure's space. After a refusal nothing is built, and the mod decides what to do next. The whole structure is built at once, whatever its size, and the game waits for it: less than a second for a house of 32 by 24 by 12 blocks on the test computer. Making new land for it takes more time. The library never builds the same request twice, not even after a crash, and after a crash it does not finish or repair the build.

The structures in these pictures come from the library's test mod, which is not released.

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/large-structure.png" alt="A 48 by 48 stone hall on a forested hill, with stone foundation under its lower side" width="640"></p>

**Large structures:** a 48 by 48 test structure on a hill, built in parts as the terrain around it generated. The grey wall on the near side is foundation filling the slope under its floor.

<p align="center"><img src="https://raw.githubusercontent.com/mahghuuuls/structure-abstractions/main/docs/images/underground-structure.png" alt="A rectangular underground room seen through the ground, with caves far away from it" width="640"></p>

**Underground structures:** a 32 by 32 test structure, seen through the ground in spectator mode. It sits in solid ground, away from the caves around it.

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
- **Settings:** `config/structureabstractions.cfg` turns on or off each supported mod's integration (`adapters` in the file and the commands), and the log report when another mod changes a library structure. Both are on by default. Changes need a restart. Structure types have no entries here; their rules come from the mod that registers them. Every setting is listed in the [README](https://github.com/mahghuuuls/structure-abstractions#configuration).
- **Structure files:** some mods may ask you to provide a structure yourself. Build it and save it with `/structureabstractions capture`; add `contents` to keep what is in chests. Copy the `.nbt` and the `.sa.json` file from `structureabstractions/exports/` in the server folder (the game folder in single player) to `config/structureabstractions/templates/MODID/`, under the name the mod asks for, and restart. `MODID` is the id of that mod. The [README](https://github.com/mahghuuuls/structure-abstractions#pack-templates) has the steps. When a file is missing or wrong, only that structure is off, and the server log gives the reason and the file's path.
- **Commands:** `/structureabstractions`, or `/sa` when no other mod uses that name, for operators. `types` lists every registered structure type and its settings, `adapters` shows each supported mod's state and known limits, `stats` shows what was placed and why spots were refused, `locate` and `inspect` find and describe placed structures, `requests` lists the requested structures whose build started in your dimension (a refused request is in the server log with its reason), and `suspended` and `resolve` list suspended structures and free or retry them.
- **Runtime:** tested on [Cleanroom](https://github.com/CleanroomMC/Cleanroom), which includes [MixinBooter](https://www.curseforge.com/minecraft/mc-mods/mixin-booter). On standard Forge, the integrations other than Recurrent Complex need MixinBooter; without it they stay off and the rest of the library works. Only a short server start without MixinBooter was tested there.
- **Memory:** with library structures, Ancient Warfare 2: Tweaked can generate much more terrain. In one test, a 2 GB server ran out of memory.
- **Updating:** worlds from 1.0.0 and 1.1.0 load unchanged. Do not go back: 1.0.0 places no structures in a world saved by a later version, and 1.1.0 does not know structures that mods requested, so it does not keep other structures away from them.

## For mod developers

Register a structure type with a template, a chance, biome and dimension rules, spacing and an optional occurrence limit. Structures can be up to 64 by 64 columns, on the ground surface or underground, in dimensions with sky light. The library finds a spot, checks it, builds the structure and calls your mod once for each marker, a named position such as a loot chest spot, when the structure is complete. A mod can also request a registered type at a chosen spot under its own key, and ask later what became of it, also after a restart. After a crash the answer can be that the library cannot tell whether the build finished. A requested structure of any size is built whole before the call returns, and a type can be set to be placed only on request. Templates are vanilla structure files from your jar, or files that the pack author provides. Requests and files from the pack author need 1.2.0. `capture`, `declare` and `validate` make and check templates; `testplace` places a registered type at a chosen spot. The API, the template sidecar format and an example are in the [README](https://github.com/mahghuuuls/structure-abstractions#readme).

***

Source and issues: [GitHub](https://github.com/mahghuuuls/structure-abstractions)
