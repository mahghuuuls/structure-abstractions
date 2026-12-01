# Changelog

## Unreleased

### Added

- Structure types up to 64 by 64 columns. A type wider than 16 columns gets larger default terrain limits: up to 32 columns, ground variation 4 and foundation depth 6; up to 64 columns, ground variation 6 and foundation depth 8.
- An underground placement mode for structure types: `underground(minY, maxY)`, with `undergroundShell` and `undergroundCover`, and the rejection reason `cave`.
- `PlacementView.partsBuilt()` and `PlacementView.partsPending()`.

### Changed

- The ground height now passes over fire, as it passes over air. Where fire burns on the ground, a structure can sit one block lower than in 1.0.0.
- Template capture allows up to 64 by 64 blocks.
- The saved placement records use a new format. Worlds saved by 1.0.0 load unchanged. A world saved by this version cannot be opened again with 1.0.0: 1.0.0 refuses the newer records and places nothing in that dimension.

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
