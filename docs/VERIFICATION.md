# What was verified, and what was not

Be skeptical of any library that does not tell you this.

## Verified (executed, passing)
* `tools/test-core.sh`: **104 JUnit tests, 0 failures**, repeated 5 times with no flakiness.
* They exercise WorldEdit/FAWE's **real** classes (clipboards, `ForwardExtentCopy`, `ClipboardHolder` paste, Sponge v2/v3 readers and writers), headlessly,
  using FAWE 2.16.3 as the API. Only the platform's block registry is faked (see below).
* Covered: round-trip IO, atomic save, missing/empty/garbage/truncated/oversize files, main-thread IO guard, rotation direction and order,
  flips, footprint prediction for all 8 orientations, paste/ignore-air/origin, copy/cut/replace/fill/clear/clone (overlapping)/move,
  edits inside schematics, undo/redo, rollback, rollback failure reporting, thread routing for a "FAWE-like" and a "WorldEdit-like" backend,
  bounded queue, shutdown, queued/running/post-point-of-no-return cancellation, progress, listener isolation, 200 concurrent pastes, library caching/LRU/traversal.
* The core compiles with `-Xlint:all -Werror` (excluding deprecation notes below) and runs with **no Bukkit classes on the runtime classpath**.
* Every snippet in the README compiles (`docs/snippets/ReadmeSnippets.java`).

## Bugs the tests found (and which are fixed)
* FAWE's schematic reader prints and **swallows** decompression errors on truncated files and returns a partial clipboard. Fixed with a gzip integrity pass.
* Taking undo snapshots from clipboards without biomes threw an NPE. Fixed.
* A failure while taking a snapshot was reported without saying the world was untouched. Fixed.

## NOT verified
* **Any automated test on a live server** (Paper + WorldEdit, Paper + FAWE). `WorldEditBackend.open` and `FaweBackend.open` (real `EditSession` creation),
  `BukkitAdapter` conversions, the Bukkit scheduler bridge and the example plugin were never executed.
* **`schemix-bukkit` and `schemix-example` were compiled against minimal hand-written Bukkit stubs** (`tools/stubs`), not the real Paper API.
  Signatures used are basic and long-stable, but this is not a substitute for compiling against Paper.
* **The Maven build had not been run by the author.** The first real `mvn verify` (run by a user) failed: the BOM resolved an old FAWE (2.12.3, not the 2.16.x the code was tested against) and the EngineHub repository (needed for `lin-bus`) was missing. Both were fixed in `pom.xml`. The second Maven run then compiled the core successfully but its tests failed with `NoClassDefFoundError: org/anarres/parallelgzip/ParallelGZIPOutputStream`: FAWE's runtime-scope libraries (parallelgzip, lz4, zstd, Guava...) are not transitive for a `provided` dependency, so they are now declared explicitly. The fixed build has still not been confirmed to pass; further dependency problems are possible. The GitHub Actions workflow was also never run.
* **Upstream WorldEdit (non-FAWE) API parity.** Code was compiled against FAWE's copy of the WorldEdit API. In upstream WorldEdit `WorldEditException` is checked while in FAWE it is unchecked;
  the code is written to compile either way, but this was not compiled against upstream. `SPONGE_V3` is resolved lazily so older builds report `UnsupportedFeatureException`.
* Entity copying and block-state property rotation (stairs/logs): the test registry has no properties or entity types.
* Performance under load / very large schematics (no benchmarks were run), and per-block memory behaviour of huge snapshots.
* Name availability: "Schemix" was not checked against existing GitHub/Maven projects.

## Test harness caveats
The fake platform (`TestBootstrap`) registers simple block ids so WorldEdit's registries initialise. Unset clipboard cells read as FAWE's internal `__reserved__` id,
which the harness treats as air. The "world" in tests is an in-memory clipboard behind a fake `EditBackend`, so it proves Schemix's logic and thread routing, not Minecraft behaviour.

## Known deprecation notes
Compiling against FAWE reports one deprecation (`Extent#setBlock(BlockVector3, T)`) in the fallback loop used only for non-`EditSession` extents. It is the portable form across WorldEdit and FAWE.
