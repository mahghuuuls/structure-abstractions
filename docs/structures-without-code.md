# Structures without code

This guide shows how to add your own building to new land. You build it in a world, save it with commands, and write some small text files. You do not need a mod and you do not need to write code.

The guide has one example from start to end: a small tower with skeletons, one boss and a chest with your own loot. Do it once exactly as written. Then change it.

You need Structure Abstractions 1.5.0 or newer, and a world in which you can use commands.

- [Words](#words)
- [The example, step by step](#the-example-step-by-step)
- [Change the example](#change-the-example)
- [Change the building later](#change-the-building-later)
- [The settings file](#the-settings-file)
- [Creatures](#creatures)
- [Chest loot](#chest-loot)
- [Change the loot of other structures](#change-the-loot-of-other-structures)
- [All settings of a structure file](#all-settings-of-a-structure-file)
- [When something does not work](#when-something-does-not-work)

## Words

| Word | Meaning |
| --- | --- |
| game folder | The folder that has `config` and `mods` in it. In a launcher, open the folder of your profile or instance. On a server, it is the folder of the server. |
| template | Your saved building, a file that ends in `.nbt`. |
| settings file | Says where the floor, the free space and the creatures of a template are. It ends in `.sa.json`. |
| structure file | Says where the building appears and how often. It ends in `.structure.json`. |
| loot file | Says what can be in a chest. It ends in `.loot.json`. |
| loot change | Gives other loot to the chests of a structure that exists already. It ends in `.loot_change.json`. |
| namespace | The first half of a name, before the colon. It is the name of your folder. In `mypack:tower` it is `mypack`. |

All of your files go into this folder of the game folder:

```text
config/structureabstractions/templates/mypack/
```

Use only small letters, digits, `_`, `-` and `.` in the names of folders and files. The name of your folder has at least two letters. The name of a loot file has no `.` before its ending. You can use another word than `mypack`. Then use your word everywhere.

The game reads the files when it starts. After each change of a file, close the game or the server and start it again.

On a server, only the files of the server count. The players do not need them.

## The example, step by step

### 1. Make a world for building

Make a new world with the world type **Superflat**, the game mode **Creative** and **cheats on**. The numbers of this example fit to such a world. Its grass is at height 3.

Type these commands into the chat, one after the other. You can copy them.

```text
/tp 103 4 94
/gamerule doMobSpawning false
```

### 2. Build

These commands build a small tower. It is 7 blocks wide and deep. Its floor is at the height of the grass.

```text
/fill 100 3 100 106 9 106 minecraft:stonebrick 0 hollow
/fill 103 4 100 103 5 100 minecraft:air
/setblock 103 8 103 minecraft:glowstone
/setblock 105 4 105 minecraft:chest 2
```

### 3. Save the building

```text
/structureabstractions capture tower 100 3 100 106 9 106
```

`tower` is the name. The numbers are two opposite corners of the building, the floor and the roof included. The building can be up to 128 blocks wide and deep.

### 4. Say what is what

```text
/structureabstractions declare tower ground_level 3
/structureabstractions declare tower clear 101 4 101 105 8 105
/structureabstractions declare tower clear 103 4 100 103 5 100
/structureabstractions declare tower marker boss 105 4 105
```

- `ground_level` is the height of the layer that takes the place of the grass.
- `clear` is a space that must be free. The game removes hills and trees there. Without it, a room can be full of earth. The first box is the room, the second is the doorway.
- `marker` gives a name to one block. Here it is the chest. The loot uses this name later. For loot, a chest or another block that holds things must stand there.

The last line of each answer must say `No problems`. The answers count from the lowest corner of the building. So the answer to the first command says `ground level 0`, not 3.

### 5. Put the files into your folder

The commands wrote these files into the game folder:

```text
structureabstractions/exports/tower.nbt
structureabstractions/exports/tower.sa.json
structureabstractions/exports/tower.capture.json
```

Close the game. Make the folder `config/structureabstractions/templates/mypack`. Copy `tower.nbt` and `tower.sa.json` into it. The third file stays where it is.

### 6. Write the text files

Use a simple text editor, such as Notepad. Take care that the names do not end in `.txt`.

Open the file `config/structureabstractions/templates/mypack/tower.sa.json` and replace all of its text with this. It says the same as the commands before, and it has the creatures too. A file with creatures needs `"format": 3`.

```json
{
  "format": 3,
  "ground_level": 0,
  "markers": [{"name": "boss", "pos": [5, 1, 5], "facing": "north"}],
  "clear": [[[1, 1, 1], [5, 5, 5]], [[3, 1, 0], [3, 2, 0]]],
  "creatures": [
    {
      "name": "guards", "pos": [3, 1, 3], "facing": "north",
      "returns": {"total": 20, "most_alive": 4, "wait": [10, 40]},
      "groups": [{"creatures": [{"id": "minecraft:skeleton", "count": 2}]}]
    },
    {
      "name": "chief", "pos": [2, 1, 4], "facing": "north",
      "groups": [{"creatures": [{"id": "minecraft:zombie", "data": "{CustomName:\"Chief\",Attributes:[{Name:\"generic.maxHealth\",Base:60.0}],ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\",Count:1b,tag:{Unbreakable:1b}}],HandItems:[{id:\"minecraft:iron_axe\",Count:1b},{}]}"}]}]
    }
  ]
}
```

The chief has a helmet that cannot break. Zombies and skeletons burn in daylight, and the tower has an open doorway. Without the helmet, the chief can walk out and burn to death.

Make the new file `config/structureabstractions/templates/mypack/hoard.loot.json` with this text:

```json
{
  "pools": [
    {"rolls": 1, "entries": [{"type": "item", "name": "minecraft:diamond", "weight": 1}]},
    {
      "rolls": 3,
      "entries": [
        {"type": "item", "name": "minecraft:gold_ingot", "weight": 3, "functions": [{"function": "set_count", "count": {"min": 2, "max": 6}}]},
        {"type": "item", "name": "minecraft:golden_apple", "weight": 1}
      ]
    }
  ]
}
```

Make the new file `config/structureabstractions/templates/mypack/tower.structure.json` with this text:

```json
{
  "format": 1,
  "packTemplate": "mypack:tower",
  "allowDimensions": [0],
  "chance": 0.05,
  "spacing": 32,
  "loot": {"markers": {"boss": "mypack:hoard"}}
}
```

### 7. Look at your files

Start the game and open the world. Type:

```text
/structureabstractions files
/structureabstractions types
```

The first answer shows two of your files, `tower.structure.json` and `hoard.loot.json`. Both must say `on`. The settings file has no line of its own: its mistakes stand under the structure file. The second answer must have a line that begins with `mypack:tower: enabled`.

### 8. Try it

This command puts one tower at the place 140, 140. That is about 50 blocks from your first tower. Go near it first, or the game refuses, because the land there is not loaded:

```text
/structureabstractions testplace mypack:tower 140 140
```

The game turns the tower by chance, so the doorway can be on another side. Go to the tower. The skeletons and the chief appear when you are nearer than 32 blocks. The chest gets its loot when you open it.

### 9. Find it in new land

Make a new world of the world type **Default**, with cheats on. Fly around for some minutes. Then type:

```text
/structureabstractions locate mypack:tower
```

The answer names the nearest tower first. The three numbers after `anchor` are the place where you go. Your building is part of the world now. In land that you visited before, no new building appears.

## Change the example

- **More or fewer:** `chance` is a number from 0 to 1. With 0.05, five of 100 chunks try to place the building. A chunk is 16 by 16 blocks of land. Many tries find no good place, so fewer buildings stand. For a large building, use a small number, such as 0.02: each try takes time.
- **Farther apart:** `spacing` is the number of free blocks to the next structure.
- **Other land:** add `"allowBiomeTypes": ["FOREST"]` or `"allowBiomes": ["minecraft:desert"]`.
- **Another place:** without more settings, the building stands on the ground. One of these settings puts it elsewhere: `underground`, `caveFloor`, `ceiling`, `sky`, `island`, `ship`, `coast`, `mountainSide`, `bridge`, `randomRooms`. Example: `"underground": [10, 40]`.
- **The Nether and the End:** a structure appears there only when `allowDimensions` names them: -1 is the Nether, 1 is the End. `allowDimensionTypes` with the names `the_nether` and `the_end` does the same.
- **Variants:** `"packTemplate": ["mypack:tower", "mypack:tower_old"]` chooses one of the templates each time.

The [README](../README.md) explains each kind of place, tunnels, doors and the largest sizes. It is written for people who write mods, but the names of the settings are the same.

## Change the building later

1. Change the building in the world where you made it.
2. Save it again, with the word `replace` at the end. When the building is larger now, use its new corners: `/structureabstractions capture tower 100 3 100 106 9 106 replace`.
3. Copy only `tower.nbt` into your folder. Do not copy `tower.sa.json` again: the file in your folder has the creatures that you wrote, and the new one does not have them.
4. When you need a new marker or a new free space, write it into the settings file in your folder yourself.
5. Start the game again. The blocks and chests of buildings that stand already do not change. Creatures that still come there are those of the new file.

All positions in the settings file count from the lowest corner of the building. When you make the building larger to the west, to the north or down, that corner moves, and all positions in your settings file are wrong. Then write them again. When you make it larger down, write a new `ground_level` too.

## The settings file

| Name | Meaning |
| --- | --- |
| `format` | `3`. |
| `ground_level` | The layer that takes the place of the grass, counted from the lowest layer, which is 0. |
| `clear` | A list of boxes that must be free. Each box is two opposite corners. |
| `markers` | A list of blocks with a name. `pos` is the position. `facing` is for mods that read the marker; for loot it does nothing. |
| `creatures` | A list of places where creatures appear, see [Creatures](#creatures). |

All positions count from the lowest corner of the building: blocks to the east, up and to the south. The corner itself is `[0, 0, 0]`.

## Creatures

Each part of the list `creatures` in the settings file is one place where creatures appear.

| Name | Meaning | When you leave it out |
| --- | --- | --- |
| `name` | A name for the place. Each place needs another one. | needed |
| `pos` | The position in the template: blocks to the east, up and to the south from the lowest corner. The corner itself is `[0, 0, 0]`. | needed |
| `facing` | Where the creature looks: `north`, `south`, `east` or `west`. | `north` |
| `returns` | Lets creatures come again and again, see below. | they come once |
| `distance` | How near a player must be, 1 to 128 blocks. | 32 |
| `spread` | How far from the place a creature may appear, 0 to 16 blocks. | 2 |
| `groups` | One or more groups. Each time, one group is chosen by chance. | needed |

A group has `creatures`, a list, and `weight`, a number. The weight is 1 to 1000000. A group with the weight 3 is chosen three times as often as one with the weight 1. Without the word, the weight is 1.

Each creature has:

| Name | Meaning | When you leave it out |
| --- | --- | --- |
| `id` | The name of the creature, such as `minecraft:zombie` or the name that a mod gives it. | needed |
| `count` | How many, such as `2`, or the fewest and the most, such as `[2, 4]`. | 1 |
| `data` | More about it, in the same form as in the command `/summon`: a name, armor, a weapon, health. Put a `\` before each quotation mark inside. | nothing |
| `optional` | `true`: when the mod of the creature is not there, only this creature is left out. | the structure is off |
| `extras` | `false`: the creature gets no random things from the game. | `true` |

`returns` has:

| Name | Meaning | When you leave it out |
| --- | --- | --- |
| `total` | How many creatures the place makes in all, or `"no_end"`. | needed |
| `most_alive` | How many can live at the same time. | 4 |
| `wait` | The seconds before new ones come: one number, or the fewest and the most, from 1 to 1000000. The first ones come at once, until `most_alive` are there. | `[10, 40]` |

`most_alive` and `wait` are only for creatures that come again. A place that makes creatures once refuses them.

Good to know:

- Zombies and skeletons burn in daylight. One that comes once is then gone for good. Give it a helmet, or build no way out.
- You can put a place into the file with a command after a capture: `/structureabstractions declare tower creature guards 103 4 103 north minecraft:skeleton`. To save creatures that already stand in your building, add the word `creatures` to the capture: `/structureabstractions capture tower 100 3 100 106 9 106 creatures`. Without the word they are left out and only counted. When the building was saved before, add `replace` too. `replace` alone keeps the places of the earlier capture, and `replace creatures` makes them new.
- A saved creature belongs to nobody. A tame wolf arrives wild. A tame dragon arrives wild and can attack. Speed, jump and other random numbers are made new. A creature forgets its old home, but a home that another mod saves under a name of its own can stay. An ocelot brings two kittens in one of seven times, and when they stand in your building, the capture saves them too.
- Data that names another creature or a player by its number is left out of a capture, such as every name that ends in `UUID`. When you need it, write it into `data` yourself.
- Players see nothing at a place, and they cannot break it. Creatures with `"no_end"` never stop, and a player cannot turn them off. An operator can, with `/structureabstractions creatures stop <id>`; `/structureabstractions inspect` shows the id of the structure you stand in.
- `B:structureCreatures=false` in `config/structureabstractions.cfg` turns the creatures of all structures off.
- With `"extras": false` a skeleton has no bow, because the bow is one of the random things. Write it into `data`. A sea serpent or a death worm of Ice and Fire then needs `Scale` in its `data`; a sea serpent without it has no size and cannot be seen.
- Creatures get the health of your pack, also from Balance Kit or from the config of Ice and Fire. A mod that multiplies health multiplies a health that you wrote too: with Champions, 50 can become 137.5, and with Balance Kit 7 of 20 can become 14 of 40. The game itself stops at a health of 1024.
- Scaling Health fills the health in the first moment. A creature that you wrote as hurt arrives healthy there.
- A slime and a magma cube lose a health or speed that you wrote when their land loads again. The game counts both from the size. Change `Size` in `data` instead.
- Tested one by one: every creature of the game and of Ice and Fire 2.1.0 that has a spawn egg, and also the wither, the iron golem, the snow golem, the giant and the illusioner. The ender dragon was not tested. Creatures of other mods work by their name, but nobody tested them. Some mods choose the stats of a creature by chance in the moment when the game makes it. Such a creature can have the stats of that choice, and not those that you wrote.
- Creatures do not disappear when players go away, and they can leave the building.
- Creatures appear only where they have room, never in a wall, and never where somebody stands. When there is no room, they wait, and the game looks for room again and again. Many places without room cost a server the most. So keep `spread` small and give creatures space. A grown dragon is 5.5 blocks wide and 8.4 blocks high, so it needs a large room. Put a wide creature some blocks away from an open edge, because half of it can stand outside.
- A creature that stands at a wall can slip into it when its land loads again, and then it dies. The game does this to every creature, but not often. For a boss, use a large room.
- Several Black Frost Dragons of Ice and Fire in open land can make a server close itself. The game looks for a way for them for more than a minute, and a server that does not answer for a minute stops. This happens without this mod too. Use one, in a closed room.
- An ancient sea serpent of Ice and Fire has a third less health and damage after its land loads again. Serpents that appear without this mod lose it too.
- After a crash of the game, a creature that just walked into the next chunk can be there twice, or be gone.

What creatures cost, measured on one fast computer. The game has 50 milliseconds for each step.

| Living creatures | One step takes | Part of this mod |
| --- | --- | --- |
| 116 | 1.8 ms | 0.02 ms |
| 216 | 2.5 ms | 0.02 ms |
| 300 | 3.5 ms | 0.02 ms |

A fight costs more than creatures that stand still, and a weak server needs more time. So use 100 living creatures near each other only when you need them.

## Chest loot

`loot` in the structure file says which loot table the chests get:

```text
"loot": {"all": "minecraft:chests/simple_dungeon", "markers": {"boss": "mypack:hoard"}}
```

- `all` is for every chest of the building. `markers` is for the chest at a marker. You can use one of the two or both. A marker wins over `all`.
- It works for chests, trapped chests, hoppers, droppers, dispensers and shulker boxes, and for blocks of mods that work like them.
- A loot table is one of the game, such as `minecraft:chests/simple_dungeon`, one of a mod, or your own loot file. `mypack:hoard` is the file `mypack/hoard.loot.json`. The form is the same as in the game's own loot tables.
- For a marker, a chest or another block that holds things must stand at that place in the saved building. Otherwise the whole structure is off.
- The new loot takes the place of what you left in the chest. A chest at a marker must be empty in the template. The capture empties chests for you, unless you ask it not to.
- When a world or a mod has a loot table of the same name, that one is used, and the log says so.
- When the loot table does not exist, no new building of this file appears in that world, and the log says why. The world is looked at again when it is loaded the next time.
- When a loot table of the game's form in a world or a mod has a mistake in it, the chest is empty. Your own loot files are checked at the start, and a file with a mistake is off.
- A double chest is two chests. A marker names only the half that it stands at. The other half gets `all`.
- A hopper has 5 slots, and a dropper or dispenser has 9. When a loot table gives more, the rest is lost, and the log says "Tried to over-fill a container". Use a small table for these blocks.
- When a player puts something into a chest before the whole building stands, that chest keeps it and gets no loot. A chest that a player only emptied before then is filled again.
- When a chest of your template has its own loot table, and redstone or a hopper of the building opens it before the whole building stands, that loot stays. To avoid this, leave the chest empty and use `loot`.
- When you save a building again while some of its chests still wait for their land, those chests keep what the first template put into them.
- When you take a loot file away, chests that nobody opened yet are empty.

## Change the loot of other structures

A loot change works for every structure that this library places, also for those of a mod. It does not work for structures that another mod places itself. The command `types` shows the names.

Example: the file `config/structureabstractions/templates/mypack/richer.loot_change.json`:

```json
{
  "format": 1,
  "type": "mypack:tower",
  "loot": {"all": "minecraft:chests/end_city_treasure"}
}
```

- `type` is the name of the structure. `loot` has the same form as above.
- `all` in a loot change is for every chest, also for one that has a marker with loot of its own in the structure file. To keep that one, name its marker in the change too.
- The new loot takes the place of all old loot in these chests. When a mod puts a key into its chest, the key is gone. When the way on needs the key, players cannot go on. So look into the chests of the mod first.
- A mod that puts something into a chest later, after the building stands, wins over the change.
- Buildings that stand already keep their loot.
- When two files change the same chests, only the first name in the alphabet can count, also in a world that does not have its loot table. The other file is off, and the log names both.
- When a chest has two markers, a marker that a loot change names wins over one that only the structure file names.
- When the loot table does not exist in a world, the old loot stays.

## All settings of a structure file

Every setting is optional, but the file needs `format`, and one of `template`, `packTemplate`, `bridge` or `randomRooms`. Only one setting that puts the building into another place is possible. A setting that you leave out has the value that the [README](../README.md) names.

| Setting | Value | What it does |
| --- | --- | --- |
| `template` | the name of a template in a mod, such as "mymod:tower", or a list of them | The building, when it lies in a mod. More than one: the game chooses one by chance. |
| `packTemplate` | the name of a template in this folder, such as "mypack:tower", or a list of them | The building, when it lies in this folder. More than one: the game chooses one by chance. |
| `allowDimensions` | a list of whole numbers, such as [0, -1] | Only these dimensions: 0 is the overworld, -1 the Nether, 1 the End. The Nether and the End must be named here or in `allowDimensionTypes`. |
| `denyDimensions` | a list of whole numbers, such as [0, -1] | Never in these dimensions. |
| `allowDimensionTypes` | a list of names of dimension types, such as ["overworld"] | The same by the name of the dimension, such as `the_nether`. Use it for dimensions of mods, because their number can change. Capital letters count. |
| `denyDimensionTypes` | a list of names of dimension types, such as ["overworld"] | Never in dimensions with these names. |
| `allowBiomes` | a list of biome names, such as ["minecraft:plains"], in small letters | Only in these biomes. |
| `denyBiomes` | a list of biome names, such as ["minecraft:plains"], in small letters | Never in these biomes. |
| `allowBiomeTypes` | a list of names of biome types, such as ["FOREST"] | Only in biomes of these kinds. With `allowBiomes` too, a biome must fit both. |
| `denyBiomeTypes` | a list of names of biome types, such as ["FOREST"] | Never in biomes of these kinds. |
| `biomeCheck` | "footprint" or "anchor" | `footprint`: the whole building must be in the right biome. `anchor`: only its corner in the north and west. Without this setting, `footprint`. |
| `chance` | a number | How often the game tries, from 0 to 1. `0.02` is one try in 50 chunks. Without it the building never appears by itself. Use a low number for large buildings. |
| `onlyOnRequest` | true, or left out | The building appears only when a command or a mod asks for it. |
| `spacing` | a whole number | Free blocks to every other structure of this library. 0 or more; without it 32. |
| `spacingGroup` | a text in quotation marks | A name for a group of structures, for `shareColumnsWith`. |
| `shareColumnsWith` | a list of names of spacing groups, such as ["mymod:castles"] | Groups that may stand above or below this building. The other structure must name this group too. |
| `rotations` | a list of turns in degrees, from [0, 90, 180, 270] | The ways the building may be turned: 0 north, 90 east, 180 south, 270 west. Without this setting, all four. |
| `occurrenceLimit` | an object such as {"limit": 1, "scope": "save"}, with the scope "save" or "dimension" | The most buildings in the whole save or in each dimension. A looted building still counts. 0 means no limit. |
| `maxGroundVariation` | a whole number | How uneven the ground below the building may be, in blocks. 0 or more; without it 2, and up to 8 for a very wide building. |
| `foundationDepth` | a whole number | How many blocks the game may fill below the floor. 0 or more; without it 4, and up to 10 for a very wide building. Without it a coast has 20 and a mountain side 6. |
| `groundHeights` | a list of two whole numbers, the lowest and the highest y, such as [20, 60] | How high the ground must lie, only in a dimension with a roof, such as the Nether. From 0 to 255. |
| `softSlope` | true, or left out | The land beside the building goes down in small steps. It is as wide as `maxGroundVariation` less 1, at most 7 blocks. This land counts for the largest width of 128. |
| `hillsideExcavation` | true or false | `true`: the building stands on the lowest ground, and its free spaces cut into the hill. Without this setting, `false`. |
| `allowWater` | true or false | `true`: the ground may have water on it. Without this setting, `false`. |
| `underground` | a list of two whole numbers, the lowest and the highest y, such as [20, 60] | The building lies in solid rock between these heights. Its rooms need `clear` boxes, or they stay full of rock. From 5 to 251. With another `undergroundCover`, the highest number is 255 less that cover. |
| `undergroundShell` | a whole number | How many solid blocks must be around an underground building. 0 or more; without it 1. |
| `undergroundCover` | a whole number | How many solid blocks must be above an underground building. 0 or more; without it 4. |
| `cavePath` | true, or the longest way in blocks as a whole number; true is 32 | A tunnel from the door to a cave. The settings file must name the door, see `way_in` in the [README](../README.md). 4 to 64. |
| `surfacePath` | true, or the longest way in blocks as a whole number; true is 64 | A tunnel from the door up to the surface. With `cavePath` too, the shortest one is made. 4 to 64. |
| `waySize` | a list of two whole numbers, the width and the height, such as [3, 3] | The free space in the tunnel, 1 to 5 wide and 2 to 5 high. Without it 3 and 3. |
| `wayLining` | a block such as {"name": "minecraft:stone", "properties": {"variant": "granite"}} | The block for the floor, the walls and the roof of the tunnel. A full solid block that does not fall and holds nothing. Without this setting, the natural rock stays. |
| `caveFloor` | a list of two whole numbers, the lowest and the highest y, such as [20, 60] | The building stands on the floor of a cave, between these heights. From 0 to 255. |
| `ceiling` | a list of two whole numbers, the lowest and the highest y, such as [20, 60] | The building hangs from the roof of a cave, between these heights. From 0 to 254. |
| `ceilingFreeDistance` | a whole number | Free blocks below a building that hangs. 1 or more; without it 4. |
| `sky` | a list of two whole numbers, the lowest and the highest y, such as [20, 60] | The building floats in the air, its lowest layer between these heights. From 0 to 255, and the whole building must end at 255 or below. |
| `skyFreeDistance` | a whole number | Free blocks between a building in the sky and the ground. 1 or more; without it 32. |
| `island` | true, or left out | The building stands in the sea. The ground level of the template is level with the water. |
| `islandFill` | a block such as {"name": "minecraft:stone", "properties": {"variant": "granite"}} | The block between an island and the floor of the sea. A full solid block that holds nothing; without it stone. |
| `ship` | true, or left out | The building floats in the sea. The ground level of the template is the water line. |
| `coast` | true, or left out | The building stands half in the sea and half on land. The settings file must name its `front`. |
| `waterDepth` | a list of two whole numbers, the least and the most blocks of water, such as [3, 40] | How deep the water must be for an island, a ship or a coast. For a ship and a coast only the first number counts. The first number is 1 or more. Without this setting: for an island the layers below `ground_level`, for a ship 2 more than those, also when you write less; for a coast 2. |
| `mountainSide` | true, or left out | The building stands in the side of a mountain. The settings file must name its `front`. |
| `bridge` | an object such as {"first": {"packTemplate": "mypack:start"}, "middle": {"packTemplate": "mypack:middle"}, "second": {"packTemplate": "mypack:end"}, "most": 6} | A bridge from three templates. `middle` is repeated until the bridge is long enough, at most `most` times. `most` is 1 or more. |
| `bridgeLength` | a whole number | The longest bridge in blocks, up to 128. 1 to 128; without it 64. |
| `randomRooms` | an object such as {"start": {"packTemplate": "mypack:start"}, "room": [{"packTemplate": "mypack:hall", "weight": 1, "least": 0, "most": 4}], "rooms": [5, 12], "size": [64, 24]} | A dungeon that is put together from many templates, each time in another way. It needs `underground` too. `weight` says how often a room is chosen, `least` and `most` how many times it can be there. `rooms` is the fewest and the most rooms. `size` is the width and the height of the whole dungeon. A weight is 1 to 1000000, `least` 0 or more, `most` 1 or more, the number of rooms 1 to 60, the width 1 to 128. A height of 0 means no limit of its own. Without `rooms` 1 to 60, without `size` a width of 64 and no limit for the height. |
| `loot` | an object such as {"all": "minecraft:chests/simple_dungeon", "markers": {"boss": "mypack:boss"}}, with one of the two or both | The loot of the chests, see [Chest loot](#chest-loot). |

The settings file, with the floor, the free spaces, doors and pieces that fit together, is described in the [README](../README.md#templates-and-sidecar-files).

A building can be up to 128 by 128 blocks. A large one makes the game stop for a moment when it looks for a place, so give it a low `chance`. A soft slope and a tunnel count for the 128 blocks too.

When two structures want the same place, only one gets it. Small buildings on the ground, up to 16 blocks wide and without `softSlope`, are asked one after the other: those of mods first, then those of files in the order of their file names. For all others the game draws a number, and usually the lowest number wins. So the structure with the lower `chance` usually wins. A higher `chance` only gives more tries. A file name does not help. Between a small building and one of the others, the one that comes first keeps the place.

## When something does not work

1. Use the command `/structureabstractions files`. It shows your structure files, loot files and loot changes, and what is wrong with them. A mistake in a settings file stands under its structure file, with the name of the `.sa.json` file.
2. Correct the file. Use `/structureabstractions files check` to test it again without a new start of the game.
3. When all files are right, start the game again. Only then the change works.

| What you see | What to do |
| --- | --- |
| My file is not in the list, or the list says that its name is wrong | Look at the folder and at the end of the name. Windows can hide a second ending, such as `tower.structure.json.txt`. A file must lie in a folder with a name of two letters or more. A settings file with a wrong ending is never in the list: then the floor, the free spaces and the creatures are missing. |
| "did you mean ..." | A name is written wrong. The line shows the right one. |
| A line and a column | The text is not right JSON there. Often a comma or a quotation mark is missing just before that place. |
| "which is disabled itself" | Correct the structure file first. Then the loot change works too. |
| "no handler for it; the marker does nothing" | A marker that nothing uses. This is no problem. |
| "was written for a newer version" | Install a newer version of the library. |
| `types` says that the structure is disabled | The reason stands in the same line. |
| "no loot table of this name" | The name of a loot table is written wrong, or its file has a mistake. Look for that file in the list too. |
| "off in this world" | The file is right, but this world does not have a loot table that it names. The line below says which one. |
| `types` says enabled, but I find no building | Go to land where nobody was before. Old land gets no new buildings. Then use `/structureabstractions locate mypack:tower`. |
| `testplace` refuses the spot | The answer says why, such as uneven ground. Try another spot. When it says that a chunk is not loaded, go near the spot first. |
| No creatures come | The world must not be on peaceful. Go near the place, and leave it free. Look at `/structureabstractions inspect` in the building. |
| A chest is empty | A world makes loot only for a chest that nobody opened. Look at the log for the name of the loot table. |

The log is the file `logs/latest.log` in the game folder. Look for lines with `Structure Abstractions`.

When you take a structure file away, no new building appears. The buildings that stand already stay.
