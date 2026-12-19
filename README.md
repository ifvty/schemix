# Schemix

**A small, fluent API for manipulating Minecraft schematics with WorldEdit and FastAsyncWorldEdit (FAWE).**

Load, rotate, flip, paste, copy, cut, clone, move, replace, undo and save schematics, with async execution,
progress, cancellation and rollback built in, and without touching NMS.

```java
Schematic schematic = Schematic.load(file);                       // blocking IO: use loadAsync on the main thread

schematic.paste(location)
        .rotate(Rotation.CLOCKWISE_90)
        .ignoreAirBlocks(true)
        .async()
        .execute();

schematic.rotate(Rotation.CLOCKWISE_180);
schematic.flip(Axis.X);
schematic.save(file);
```

> **Read this first: honesty about verification.** The engine (transforms, copy/cut/paste/replace/clone/move, undo,
> scheduling, cancellation, rollback, file IO, library) is covered by **104 passing tests** that run WorldEdit/FAWE's
> *real* clipboard and schematic code headlessly. **It has not been run on a live Minecraft server**, and the Maven
> build, GitHub Actions workflow and the Bukkit module were not executed against real Paper/Maven. See
> [docs/VERIFICATION.md](docs/VERIFICATION.md) for exactly what was and was not tested.

## Contents
- [Features](#features) · [Install](#install) · [Getting started](#getting-started) · [Threading model](#threading-model-important)
- [API tour](#api-tour) · [Undo, cancel, progress](#undo-cancellation-progress) · [Errors](#error-handling)
- [Configuration](#configuration) · [WorldEdit vs FAWE](#worldedit-vs-fawe) · [Limitations](#limitations) · [Building](#building-from-source)

## Features
| Area | What you get |
|---|---|
| Schematics | load / save (Sponge v2 & v3, legacy MCEdit read), atomic saves, size limit, corruption detection, in-memory metadata |
| Transforms | `rotate(Rotation)`, `flip(Axis)`; lazy and cheap, baked only when saving or editing; block-state rotation is done by WorldEdit |
| World edits | `Area.copy / cut / replace / fill / clear / cloneTo / move`, overlap-safe |
| Schematic edits | the same `Area` API works **inside** a schematic (`schematic.area()`), plus `copy(...)` / `cut(...)` |
| Execution | async by default, `sync()` opt-in, stage-based progress, cancellation, volume limits, bounded queue |
| Safety | undo/redo snapshots, automatic rollback of failed undoable edits, input validation, path-traversal-safe library |
| Library | `SchematicLibrary`: named load/unload, LRU bound, concurrent loads coalesced |
| Backends | `WorldEditBackend` (stable API only) and `FaweBackend` (queue-aware, worker-thread safe), auto-detected |

## Install
Schemix is designed to be **bundled (shaded) and relocated** into your plugin. WorldEdit **or** FAWE must be installed on the server
(`depend: [WorldEdit]` in `plugin.yml` works for both because FAWE `provides: [WorldEdit]`). Requires **Java 21**.

Releases are served through [JitPack](https://jitpack.io). Check the JitPack page of the tag you want for the exact dependency line.

**Gradle (Groovy)**
```groovy
repositories {
    maven { url 'https://jitpack.io' }
    maven { url 'https://repo.papermc.io/repository/maven-public/' }
    maven { url 'https://maven.enginehub.org/repo/' }   // FAWE's lin-bus dependency
}
dependencies {
    implementation 'com.github.ifvty.Schemix:schemix-bukkit:v1.0.0'   // brings schemix-core

    // Schemix exposes WorldEdit types, so compile against them. The server provides them at runtime.
    compileOnly 'io.papermc.paper:paper-api:1.21.8-R0.1-SNAPSHOT'
    compileOnly 'com.fastasyncworldedit:FastAsyncWorldEdit-Core:2.16.1'
    compileOnly('com.fastasyncworldedit:FastAsyncWorldEdit-Bukkit:2.16.1') { transitive = false }
}
```
**Maven**
```xml
<repositories>
  <repository><id>jitpack.io</id><url>https://jitpack.io</url></repository>
  <repository><id>enginehub</id><url>https://maven.enginehub.org/repo/</url></repository>
</repositories>
<dependency>
  <groupId>com.github.ifvty.Schemix</groupId>
  <artifactId>schemix-bukkit</artifactId>
  <version>v1.0.0</version>
</dependency>
```
Add the same `provided`/`compileOnly` WorldEdit/FAWE and Paper dependencies as above.

**Always relocate it** so it cannot clash with other plugins that also bundle it. Gradle Shadow:
```groovy
shadowJar { relocate 'dev.schemix', 'your.plugin.libs.schemix' }
```
Maven Shade: `<relocation><pattern>dev.schemix</pattern><shadedPattern>your.plugin.libs.schemix</shadedPattern></relocation>` (see `schemix-example/pom.xml`).

**Building locally instead:** `mvn -B -ntp install -DskipTests -pl schemix-core,schemix-bukkit -am`, then add `mavenLocal()` to your repositories and use `dev.schemix:schemix-bukkit:1.0.0`.

## Getting started
```java
public final class MyPlugin extends JavaPlugin {
    @Override public void onEnable()  { SchemixBukkit.enable(this); }   // detects WorldEdit vs FAWE
    @Override public void onDisable() { SchemixBukkit.disable(); }      // stops the worker pool
}
```
Without Bukkit (tests, other platforms) call `Schemix.init(config, mainThreadScheduler)` yourself.

Load without blocking the server and paste when ready:
```java
Schematic.loadAsync(file).future()
        .thenCompose(s -> s.paste(location).execute().future())
        .thenAccept(result -> System.out.println("Pasted " + result.volume() + " blocks"))
        .exceptionally(t -> { t.printStackTrace(); return null; });
```

## Threading model (important)
| | Plain WorldEdit | FAWE |
|---|---|---|
| File IO (`loadAsync`, `saveAsync`) | worker thread | worker thread |
| World-touching edit with `async()` (default) | **main thread** (scheduled, caller is not blocked) | worker thread (FAWE queues chunk writes) |
| `sync()` | must be called on the main thread, else `ThreadingException` | any thread |
| In-memory edits (schematic -> schematic) | worker thread | worker thread |

Plain WorldEdit's world access is **not thread-safe**, so Schemix never calls it from a worker. That means with plain WorldEdit a very large
paste still occupies the main thread; Schemix cannot slice it. Use FAWE for large edits and set `maxVolume` for safety.
Blocking `Schematic.load/save` on the main thread throws `ThreadingException` unless you opt out via `allowMainThreadIo(true)`.

## API tour
```java
// transforms (lazy; applied on paste/save)
schematic.rotate(Rotation.CLOCKWISE_90).flip(Axis.X);
schematic.paste(location).rotate(Rotation.CLOCKWISE_180).execute();      // paste-only, schematic unchanged

// sub-schematics (coordinates relative to the min corner)
Schematic tower   = schematic.copy(0, 0, 0, 7, 15, 7);
Schematic removed = schematic.cut(0, 0, 0, 3, 3, 3);

// world regions
Area area = Area.of(cornerA, cornerB);                  // Bukkit Locations, or Area.of(world, a, b)
area.copy().execute();            // -> Schematic         area.cut().execute();
area.replace().from("stone", "cobblestone").to("deepslate").execute();
area.fill().with("glass").execute();   area.clear().execute();
area.cloneTo(Target.at(dest)).execute();   area.move(0, 10, 0).execute();

// editing inside a schematic with the very same API
schematic.area().replace().from("oak_planks").to("spruce_planks").execute();
```
Builders validate eagerly: bad block ids, missing targets, oversize volumes and null arguments throw **before** anything is scheduled.

## Undo, cancellation, progress
```java
schematic.paste(location).undoable().execute().future().thenAccept(r -> {
    UndoHandle undo = r.undo().orElseThrow();
    undo.undo();  undo.redo();  undo.close();     // close() frees the snapshot memory
});

OperationHandle<EditResult> op = schematic.paste(location).execute();
op.onProgress(h -> log(h.stage() + " " + (int) (h.progress() * 100) + "%"));
op.cancel();   // true if it was still queued or before the apply stage; false afterwards
```
* Progress is **stage based** (validate, snapshot, apply, flush), not per block. WorldEdit does not expose reliable per-block progress.
* Cancellation is honoured until the **apply stage begins** (the point of no return); a half-applied edit is never abandoned.
* `undoable()` takes block snapshots first, so a failed edit is **rolled back automatically**. Without it, a failure may leave a partial edit and the exception says so.
* Undo restores blocks (and biomes if the edit copied them). **Entities are not restored.** Snapshots cost memory proportional to the edited volume.
* `cut()` is not undoable; paste the returned schematic back to undo it.

## Error handling
All exceptions extend `SchemixException` (unchecked): `SchematicLoadException`, `SchematicSaveException`, `OperationFailedException`,
`UnsupportedFeatureException`, `ThreadingException`. Programmer errors throw `IllegalArgumentException` / `NullPointerException` eagerly.
Async failures complete the future exceptionally; `handle.join()` rethrows the Schemix exception directly.

Loading detects: missing file, empty file, file above `maxFileBytes`, unknown format, **truncated or corrupted files**.
(WorldEdit/FAWE readers can swallow decompression errors and return a partial clipboard; Schemix therefore streams the gzip once to verify integrity before parsing. Disable with `verifyIntegrity(false)` if you trust your files and need the speed.)
Saves are **atomic** (temp file then move), so a crash never leaves a half-written schematic.

## Configuration
```java
SchemixBukkit.enable(this, SchemixConfig.builder()
        .asyncThreads(4)                    // default: max(2, cores/2)
        .queueCapacity(512)                 // bounded; overflow throws instead of growing forever
        .maxVolume(10_000_000)              // refuse bigger edits up front
        .maxFileBytes(32L * 1024 * 1024)
        .defaultFormat(SchematicFormat.SPONGE_V3)   // default SPONGE_V2 for widest compatibility
        .maxLoadedSchematics(64)            // LRU bound for SchematicLibrary
        .verifyIntegrity(true)
        .build());
```

## WorldEdit vs FAWE
Schemix talks to WorldEdit's public API (`ClipboardHolder`, `ForwardExtentCopy`, `EditSession`...), which FAWE implements.
`Backends.detect()` picks `FaweBackend` only if FAWE is **running**, otherwise `WorldEditBackend`. The FAWE backend additionally disables FAWE history
(Schemix keeps its own undo), lifts limits for programmatic edits and enables fast mode (configurable). Custom backend? Implement `EditBackend`.

## Limitations
* Plain WorldEdit edits run on the main thread (see above). This is a WorldEdit constraint, not a Schemix choice.
* Not verified on a live server; see [docs/VERIFICATION.md](docs/VERIFICATION.md).
* Operations are cuboid-based. Arbitrary region shapes are not exposed.
* Entity copying is delegated to WorldEdit and is not covered by the automated tests.
* Block-state rotation (stairs, logs...) is performed by WorldEdit; the test harness has no block properties, so it is not covered either.
* Progress is coarse; cancellation stops at the apply stage.

## Building from source
```bash
mvn -B verify                  # standard (needs Maven Central access)
tools/test-core.sh             # offline verification path used by the author: javac + JUnit console, 104 tests
tools/build-jars.sh            # offline jar build into dist/
```
The `tools/` scripts expect a FAWE jar (`FAWE_JAR`), a few common libraries and the JUnit console launcher; see the script headers.

## Credits and license
API ergonomics were inspired by the fluent style of Mqzen's *Lotus* and MeveraStudios' *Scofi*. No code was copied. MIT licensed, see [LICENSE](LICENSE).
