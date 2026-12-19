# Contributing to Schemix

Thanks for helping! Schemix is created and maintained by **ifvty** and all rights are reserved (see [LICENSE](LICENSE)).
By opening a pull request you confirm that you wrote the contribution (or may submit it) and that it may be used and distributed as part of Schemix under its license.

Quick rules:

1. **Open an issue first** for anything bigger than a bug fix, so the API stays small and consistent.
2. **Java 21**, no new runtime dependencies in `schemix-core` (WorldEdit/FAWE API only). Never use NMS.
3. **Thread-safety is a feature.** World access with plain WorldEdit must stay on the main thread; do not add shortcuts.
4. **Every behaviour change needs a test.** Run `mvn -B verify` (or `tools/test-core.sh`). Do not claim something is tested if it is not.
5. Keep the public API fluent and boring: eager validation, unchecked `SchemixException`s with actionable messages.
6. Use the `docs/snippets/ReadmeSnippets.java` file for any code you add to the README so it is compile-checked.

## Layout
`schemix-core` engine and API (platform neutral), `schemix-bukkit` bootstrap, `schemix-example` demo plugin,
`tools/` offline scripts, `docs/` extra documentation. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Testing on a real server
Live-server testing is the biggest gap today. If you can, test `schemix-example` on Paper + WorldEdit and on Paper + FAWE and
report results in an issue (version numbers please).
