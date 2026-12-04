# 0022. Make the engine a Gradle module of its own

- Status: Accepted
- Date: 2026-12-04

## Context
ADR 0009 kept the engine as the package `org.srt.chess.engine` in the single Gradle module, and an ArchUnit test
failed the build when engine code depended on Spring, JPA, Hibernate or servlet classes. That kept the build simple
while we learned, but the rule was checked only after compiling, and only for the packages the test listed. The
engine has grown (move generation, FEN, SAN, perft), and the bot (#68) will reuse it. In v5 · M1 we want a structure
whose boundaries are clear from the build itself.

## Options
1. **Keep one module with the ArchUnit test** (ADR 0009): nothing to change, but the boundary stays a test.
2. **Root project stays the app, plus an `engine` subproject**: the compiler enforces the boundary, because Spring
   isn't on the engine's classpath. `src/`, `bootRun` and the `.env` in the repo root stay where they are.
3. **Two subprojects, `app/` and `engine/`**: the most symmetric layout, but it moves all of `src/`, and `bootRun`
   would run in `app/` and no longer find `.env` in the repo root.

## Decision
Option 2. `settings.gradle` includes `engine`, a plain `java-library` without the Spring Boot plugin, and the app
depends on it with `implementation project(':engine')`. What both projects share (Java 25 toolchain, Maven Central,
group and version, leaving `@Tag("slow")` tests out of `test`) is the convention plugin `chess.java-conventions` in
`buildSrc`.

## Consequences
- A Spring, JPA or web import in the engine doesn't compile. The ArchUnit test and its dependency are removed.
- The engine sets its own test dependency versions (JUnit BOM, AssertJ), since Spring Boot's dependency management
  doesn't apply there. Dependabot updates them like the others; keep them in step with the versions Boot brings.
- `./gradlew build`, `test` and `slowTest` run in both projects; `slowTest` exists only in the engine, which holds
  the perft tests, the only slow ones.
- The Dockerfile's build stage also copies `buildSrc` and the engine module, and CI collects the engine's test
  reports.
- `implementation`, not `api`: the app uses the engine, but doesn't pass its types on to modules of its own.
- `buildSrc` adds a little to the first build, and a change in it rebuilds everything.
