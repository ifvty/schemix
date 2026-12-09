# tools/

Offline verification path (used because Maven Central was unreachable when this project was written).

| File | Purpose |
|---|---|
| `test-core.sh` | compile core + tests with javac, run the JUnit console launcher (104 tests) |
| `build-jars.sh` | build `dist/*.jar` with javac + jar |
| `stubs/` | **compile-time only** Bukkit stubs, never shipped; used so javac can resolve WorldEdit's `BukkitAdapter` overloads |

Inputs (override with env vars): `FAWE_JAR` (e.g. the FAWE-Paper release jar from
https://github.com/IntellectualSites/FastAsyncWorldEdit/releases, tested with 2.16.3), `LIBS` (directory containing
guava.jar, fastutil.jar, gson.jar, log4j-api.jar, commons-lang3.jar; on Debian/Ubuntu: `apt install libguava-java libfastutil-java libgoogle-gson-java liblog4j2-java libcommons-lang3-java`),
`JUNIT_CONSOLE` (junit-platform-console-standalone jar; Debian package `junit5`).
