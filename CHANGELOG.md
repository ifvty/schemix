# Changelog
All notable changes are documented here. The format follows [Keep a Changelog](https://keepachangelog.com/) and the project uses [SemVer](https://semver.org/).

## [1.1.0] - Unreleased
### Changed
- **BREAKING:** the Java package is now `net.ifvty.schemix` (was `dev.schemix`) and the Maven groupId is `net.ifvty`. Update imports and relocation patterns.
- License changed to "All Rights Reserved" (see LICENSE). Project metadata now lists ifvty as author.

## [1.0.0] - Superseded (never publish or reuse a published tag; use 1.1.0)
### Added
- `Schematic`: load/save (Sponge v2/v3), async variants, atomic saves, integrity verification, lazy `rotate`/`flip`, sub-area `copy`/`cut`, metadata.
- `Area`: `copy`, `cut`, `replace`, `fill`, `clear`, `cloneTo`, `move` for worlds, extents and schematics.
- `Target`, `Space`, `PasteBuilder` (rotate, flip, ignore air, entities, biomes, undoable).
- Execution model: async by default, `sync()`, `OperationHandle` (state, stage-based progress, cancellation), bounded queue, volume limits.
- `UndoHandle` snapshots with undo/redo and automatic rollback of failed undoable edits.
- `SchematicLibrary` with LRU bound and coalesced loads.
- `WorldEditBackend` / `FaweBackend` with runtime detection; `schemix-bukkit` bootstrap; example plugin.
- 104 headless tests.
### Fixed
- Maven build: pin FAWE directly instead of the lagging BOM, and add the EngineHub repository required by FAWE's `lin-bus` dependency.
- Maven test classpath: declare FAWE's runtime libraries (parallelgzip, lz4-java, zstd-jni, Guava, fastutil, Gson, log4j-api, commons-lang3) explicitly; silence the annotation-processing notice.
### Known gaps
- Not yet verified on a live Paper server; Maven build and CI workflow not yet executed.
