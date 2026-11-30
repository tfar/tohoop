# ADR-0026: License list from a build task

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** Maintainer (decided in chat on 2026-11-30)

## Context

The app ships many open-source libraries. Their licenses (for example Apache-2.0) ask that
users can see the license notices. An About screen should list every library in the
shipped app with its version and license, and the app version. The list must stay correct
when Dependabot (set up on 2026-11-30) updates dependencies.

## Decision

1. A convention plugin `tohoop.licenses` in `build-logic` adds a task to the app entry
   modules (`androidApp`, `desktopApp`). It reads the runtime classpath that ships
   (Android release, desktop runtime), fetches each library's Maven POM, and reads its
   licenses.
2. The task writes a generated Kotlin source with the list. Each entry module binds it to
   `LicenseCatalog` (Koin). The About screen in `feature/settings` shows it. So each
   platform lists exactly what it ships.
3. A library without license data in its POM gets its license from
   `config/licenses/overrides.properties` (group or group:name → license name and URL). The
   build fails if a library has neither, so a new dependency cannot ship without a known
   license.
4. The task is compatible with the configuration cache: it gets the POM files as task
   inputs from a lazily filled configuration.
5. No new dependency or Gradle plugin.

## Alternatives considered

| Option | Pros | Cons | Why not chosen |
|---|---|---|---|
| AboutLibraries plugin and library | Ready UI, maintained | New plugin and dependency | Maintainer chose an own task |
| Hand-kept list | Simple | Goes stale with every update | Same |

## Consequences

- Each dependency change may need an entry in the overrides file; the build says so.
- Parent POMs are not followed; the overrides file covers libraries that declare their
  license only there.
