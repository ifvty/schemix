<h1 align="center">Schemix</h1>
<p align="center">A fluent, async-first schematic API for WorldEdit and FastAsyncWorldEdit (FAWE).</p>
<p align="center">
  <a href="https://jitpack.io/#ifvty/Schemix"><img alt="JitPack" src="https://jitpack.io/v/ifvty/Schemix.svg"></a>
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21-blue">
  <img alt="Status" src="https://img.shields.io/badge/status-beta-orange">
  <img alt="License" src="https://img.shields.io/badge/license-All%20Rights%20Reserved-lightgrey">
</p>

```java
Schematic schematic = Schematic.load(file);

schematic.paste(location)
        .rotate(Rotation.CLOCKWISE_90)
        .ignoreAirBlocks(true)
        .async()
        .execute();

schematic.flip(Axis.X).save(file);
```

Schemix wraps WorldEdit's clipboard and edit APIs in a small, consistent interface: load, save, rotate, flip, paste, copy, cut,
clone, move, replace, fill and clear, with asynchronous execution, progress, cancellation, undo/redo and automatic rollback.
It uses only public WorldEdit/FAWE APIs (no NMS, no server internals).

## Status
**Beta (1.1.0).** What that means in practice:

| Area | State |
|---|---|
| Core engine (transforms, copy/cut/paste/replace/clone/move, undo, scheduling, cancellation, rollback, file IO, library) | **104 automated tests**, run headlessly against WorldEdit/FAWE's real clipboard and schematic code (FAWE 2.16.3 API) |
| Behaviour on a live Paper server with WorldEdit and with FAWE | **Not yet covered by automated tests.** Please report results |
| Entities, block-state rotation (stairs, logs, ...), very large schematics | Delegated to WorldEdit; **not** covered by the tests |

Full details, known gaps and test caveats: [docs/VERIFICATION.md](docs/VERIFICATION.md).

## Contents
[Features](#features) · [Requirements](#requirements) · [Installation](#installation) · [Quick start](#quick-start) · [Threading model](#threading-model) ·
[API guide](#api-guide) · [Undo, cancellation, progress](#undo-cancellation-and-progress) · [Error handling](#error-handling) ·
[Configuration](#configuration) · [WorldEdit vs FAWE](#worldedit-vs-fawe) · [Limitations](#limitations) · [Building](#building-from-source) · [Credits and license](#credits-and-license)

## Features
| Area | What you get |
|---|---|
| Schematics | Load and save Sponge v2 and v3 (`.schem`), read legacy MCEdit (`.schematic`); atomic saves; file-size limit; truncated or corrupted files are rejected |
| Transforms | `rotate(Rotation)` and `flip(Axis)`; lazy and cheap; block states are transformed by WorldEdit |
| World edits | `Area.copy / cut / replace / fill / clear / cloneTo / move`; overlap-safe |
| Schematic edits | The same `Area` API works inside a schematic (`schematic.area()`), plus `copy(...)` and `cut(...)` |
| Execution | Async by default, explicit `sync()`, stage-based progress, cancellation, volume limits, bounded work queue |
| Safety | Undo/redo snapshots, automatic rollback of failed undoable edits, eager input validation, path-traversal-safe library |
| Library | `SchematicLibrary`: named load/unload, LRU bound, concurrent loads share one future |
| Backends | `WorldEditBackend` and `FaweBackend`, detected automatically; pluggable via `EditBackend` |

## Requirements
* Java 21
* Paper (or another Bukkit-compatible server) with **WorldEdit or FastAsyncWorldEdit** installed
* `depend: [WorldEdit]` in your `plugin.yml` (FAWE `provides` WorldEdit, so this works for both)

## Installation
Schemix is distributed through [JitPack](https://jitpack.io/#ifvty/Schemix) and is meant to be **bundled into your plugin and relocated**.
Check the JitPack page of the version you want for the exact dependency line.

**Gradle (Kotlin DSL)**
```kotlin
plugins {
    id("com.gradleup.shadow") version "9.2.0"
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://jitpack.io")
    maven("https://maven.enginehub.org/repo/")      // required by FAWE
}

dependencies {
    implementation("com.github.ifvty.Schemix:schemix-bukkit:v1.1.0")   // includes schemix-core

    // Schemix exposes WorldEdit types, so compile against them. The server provides them at runtime.
    compileOnly("io.papermc.paper:paper-api:1.21.8-R0.1-SNAPSHOT")
    compileOnly("com.fastasyncworldedit:FastAsyncWorldEdit-Core:2.16.1")
    compileOnly("com.fastasyncworldedit:FastAsyncWorldEdit-Bukkit:2.16.1") { isTransitive = false }
}

tasks.shadowJar {
    relocate("net.ifvty.schemix", "your.plugin.libs.schemix")   // always relocate bundled libraries
}
```

**Gradle (Groovy)**
```groovy
repositories {
    maven { url 'https://jitpack.io' }
    maven { url 'https://maven.enginehub.org/repo/' }
}
dependencies {
    implementation 'com.github.ifvty.Schemix:schemix-bukkit:v1.1.0'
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
  <version>v1.1.0</version>
</dependency>
```
Add the same WorldEdit/FAWE and Paper dependencies with `provided` scope, and relocate `net.ifvty.schemix` with the Maven Shade plugin (see `schemix-example/pom.xml`).

**Install locally instead:** `mvn -B -ntp install -DskipTests -pl schemix-core,schemix-bukkit -am`, then add `mavenLocal()` and use `net.ifvty:schemix-bukkit:1.1.0`.

## Quick start
```java
public final class MyPlugin extends JavaPlugin {
    @Override public void onEnable()  { SchemixBukkit.enable(this); }   // detects WorldEdit or FAWE
    @Override public void onDisable() { SchemixBukkit.disable(); }      // stops the worker pool
}
```
Without Bukkit, call `Schemix.init(config, mainThreadScheduler)` yourself.

Load without blocking the server, then paste:
```java
Schematic.loadAsync(file).future()
        .thenCompose(s -> s.paste(location).execute().future())
        .thenAccept(result -> System.out.println("Pasted " + result.volume() + " blocks"))
        .exceptionally(t -> { t.printStackTrace(); return null; });
```
`Schematic.load(file)` and `save(file)` are blocking; they throw `ThreadingException` on the main thread. Use the async variants there.

## Threading model
| | Plain WorldEdit | FAWE |
|---|---|---|
| File IO (`loadAsync`, `saveAsync`) | worker thread | worker thread |
| World edit with `async()` (default) | **main thread**, scheduled so the caller is not blocked | worker thread (FAWE queues chunk writes) |
| `sync()` | must be called from the main thread, otherwise `ThreadingException` | any thread |
| In-memory edits (inside a schematic) | worker thread | worker thread |

Plain WorldEdit's world access is not thread-safe, so Schemix never calls it from a worker thread. With plain WorldEdit a very large paste
still occupies the main thread and cannot be sliced; use FAWE for large edits and set `maxVolume` as a safety net.

## API guide
```java
// Transforms are lazy and applied when pasting or saving
schematic.rotate(Rotation.CLOCKWISE_90).flip(Axis.X);
schematic.paste(location).rotate(Rotation.CLOCKWISE_180).execute();    // paste-only: the schematic is unchanged

// Sub-schematics (coordinates relative to the minimum corner)
Schematic tower   = schematic.copy(0, 0, 0, 7, 15, 7);
Schematic removed = schematic.cut(0, 0, 0, 3, 3, 3);

// World regions
Area area = Area.of(cornerA, cornerB);              // Bukkit Locations, or Area.of(world, a, b)
area.copy().execute();                              // -> Schematic
area.cut().execute();
area.replace().from("stone", "cobblestone").to("deepslate").execute();
area.fill().with("glass").execute();
area.clear().execute();
area.cloneTo(Target.at(destination)).execute();
area.move(0, 10, 0).execute();

// The same API inside a schematic
schematic.area().replace().from("oak_planks").to("spruce_planks").execute();

// Without Bukkit
schematic.paste(Target.of(world, 100, 64, -20)).execute();
```
Builders validate eagerly: unknown block ids, missing arguments, oversize volumes and `null`s throw before anything is scheduled.

### Libraries of schematics
```java
SchematicLibrary library = SchematicLibrary.of(dataFolder.toPath().resolve("schematics"));
library.load("castle").thenAccept(s -> s.paste(location).execute());   // cached; concurrent loads share one future
library.unload("castle");
```
Names are plain file names; path separators and `..` are rejected.

## Undo, cancellation and progress
```java
schematic.paste(location).undoable().execute().future().thenAccept(result -> {
    UndoHandle undo = result.undo().orElseThrow();
    undo.undo();
    undo.redo();
    undo.close();                       // frees the snapshot memory
});

OperationHandle<EditResult> op = schematic.paste(location).execute();
op.onProgress(h -> System.out.println(h.stage() + " " + (int) (h.progress() * 100) + "%"));
boolean cancelled = op.cancel();        // false once the apply stage has started
```
* Progress is **stage based** (validate, snapshot, apply, flush), not per block; WorldEdit exposes no reliable per-block progress.
* Cancellation is honoured until the **apply stage begins**. A half-applied edit is never abandoned.
* `undoable()` takes block snapshots first, so a failed edit is **rolled back automatically**. Without it, a failure can leave a partial edit and the exception says so.
* Undo restores blocks (and biomes when the edit copied them). **Entities are not restored.** Snapshots use memory proportional to the edited volume.
* `cut()` is not undoable; paste the returned schematic back instead.

## Error handling
Every Schemix exception extends the unchecked `SchemixException`:
`SchematicLoadException`, `SchematicSaveException`, `OperationFailedException`, `UnsupportedFeatureException`, `ThreadingException`.
Programmer errors throw `IllegalArgumentException` or `NullPointerException` immediately. Asynchronous failures complete the future exceptionally;
`handle.join()` rethrows the Schemix exception directly.

```java
try {
    Schematic.load(file);
} catch (SchematicLoadException e) {
    // missing, empty, too large, unsupported, truncated or corrupted
} catch (ThreadingException e) {
    // blocking IO attempted on the main thread
}
```
Loading verifies compressed files by streaming them once, because WorldEdit/FAWE readers can swallow decompression errors and return a partial clipboard
(disable with `verifyIntegrity(false)`). Saving is **atomic** (temporary file, then move), so a crash cannot leave a half-written schematic.

## Configuration
```java
SchemixBukkit.enable(this, SchemixConfig.builder()
        .asyncThreads(4)                              // default: max(2, cores / 2)
        .queueCapacity(512)                           // bounded; overflow throws instead of growing forever
        .maxVolume(10_000_000)                        // larger edits are refused up front
        .maxFileBytes(32L * 1024 * 1024)
        .defaultFormat(SchematicFormat.SPONGE_V3)     // default SPONGE_V2 for the widest compatibility
        .maxLoadedSchematics(64)                      // LRU bound for SchematicLibrary
        .verifyIntegrity(true)
        .build());
```

## WorldEdit vs FAWE
Schemix uses WorldEdit's public API (`ClipboardHolder`, `ForwardExtentCopy`, `EditSession`, ...), which FAWE implements.
`Backends.detect()` selects `FaweBackend` only when FAWE is actually **running**, and `WorldEditBackend` otherwise. The FAWE backend also disables FAWE's own history
(Schemix keeps its own undo), lifts limits for programmatic edits and optionally enables fast mode. To support another implementation, implement `EditBackend`.

## Limitations
* With plain WorldEdit, world edits run on the main thread (a WorldEdit constraint).
* Operations are cuboid based.
* Progress is coarse and cancellation stops at the apply stage.
* Undo does not restore entities.
* Not yet verified by automated tests on a live server; see [Status](#status).

## Building from source
```bash
mvn -B -ntp verify                      # standard build and tests (needs access to Maven Central)
tools/test-core.sh                      # offline path: javac + JUnit console launcher (see tools/README.md)
tools/build-jars.sh                     # offline jar build into dist/
```
Layout: `schemix-core` (engine and API), `schemix-bukkit` (one-line bootstrap), `schemix-example` (demo plugin), `docs/`, `tools/`.
Architecture notes: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md). Contributing: [CONTRIBUTING.md](CONTRIBUTING.md). Changes: [CHANGELOG.md](CHANGELOG.md).

## Credits and license
Created and maintained by **ifvty**.

Copyright (c) 2026 ifvty. **All rights reserved.** See [LICENSE](LICENSE). Without written permission from the copyright holder, no right is granted to use, copy,
modify or redistribute this software. WorldEdit, FastAsyncWorldEdit and Paper are third-party projects under their own licenses.
