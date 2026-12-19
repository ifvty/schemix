# Architecture

```
schemix-core        (compile: WorldEdit/FAWE API only; Bukkit referenced from one class, loaded lazily)
 |- net.ifvty.schemix            public API: Schematic, Area, Target, Space, Rotation, Axis, EditResult, UndoHandle, SchematicLibrary, Schemix, config, exceptions
 |- net.ifvty.schemix.op         builders (Paste/Copy/Replace/Fill/Clone), OperationHandle, TaskHandle (state, progress, cancel)
 |- net.ifvty.schemix.backend    EditBackend (WorldEdit | FAWE), Edit, MainThreadScheduler, Backends (detection)
 |- net.ifvty.schemix.internal   Engine (all WorldEdit calls, extent based), Applier (snapshot -> apply -> rollback), BukkitBridge
schemix-bukkit      SchemixBukkit.enable(plugin): main-thread scheduler + config
schemix-example     demo plugin
```

## Key decisions
* **Extent-based engine.** All edits operate on a WorldEdit `Extent`. A real world, a clipboard and another schematic are all just a `Space`.
  That makes the engine testable headlessly with WorldEdit's real code, and gives "edit inside a schematic" for free.
* **Copy-on-write schematics.** A `Schematic` holds an immutable `(clipboard, transform)` snapshot in an `AtomicReference`.
  Running operations keep their version; rotate/flip only swap the transform; content edits work on a baked copy and commit by CAS
  (a concurrent modification fails loudly instead of corrupting data).
* **One scheduling point.** `SchemixContext.submit` decides where work runs: worker pool (IO, in-memory, FAWE) or main thread (plain WorldEdit world edits).
* **Lifecycle.** `Applier` runs: validate -> (snapshot) -> point of no return -> apply -> flush -> (rollback on failure). Cancellation is only honoured before the point of no return.
* **Why not a separate module per backend?** FAWE implements the WorldEdit API, so ~all code is shared. Only session creation differs (`EditBackend`).
  FAWE-only builder calls live in `FaweBackend`, which is never loaded unless FAWE is running.
* **Why a Bukkit-typed overload in core?** So `schematic.paste(location)` works. The only Bukkit-referencing class is `BukkitBridge`; the tests run with no Bukkit on the classpath.
