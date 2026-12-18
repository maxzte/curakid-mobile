# Stage 9: Database, Schema & JVM Compose UI Test Coverage — Design Spec

**Date:** 2026-12-18
**Module Scope:** `front/` (`:core:database`, `:app`, `:feature:profile`, `:feature:calendar`)

## Intent & Why

Stages 1–8 hardened sync, localization, CI/Detekt, architecture, and runtime reliability, yet two major blind spots remain in automated CI verification:

1. **Zero real SQLite/Room tests:** `:core:database` has 8 DAOs (including offline-first `@Transaction syncWithServer` conflict protection in `ChildDao` and `EventDao`) and 3 TypeConverters, but its only test (`ChildDaoContractTest`) mocks `ChildDao` with MockK and never executes a single SQL query or validates the exported Room schema (`4.json`).
2. **Zero JVM Compose UI tests in CI:** Across 17 screens, only one instrumentation test (`CoreComponentsUiTest`) exists under `androidTest`, which GitHub Actions CI does not run. Regressions in banner priority (`OfflineIndicator`), error retry UI (`ErrorView`), or critical forms (`AddChildContent`, `EventCreationSheet`) can slip into `main` undetected.

## Goals

- Test all 3 Room TypeConverters (`DateConverters`, `DescriptionConverter`, `ListConverter`) and validate the exported Room schema `4.json` against `AppDatabase` expected tables & version.
- Run real in-memory SQLite Room tests on JVM via Robolectric for offline-sync DAOs (`ChildDao`, `EventDao`, `MeasurementDao`, `AssessmentDao`, `ChatDao`) inside `./gradlew testDebugUnitTest` (automatically executed by CI).
- Run real Compose UI tests on JVM via Robolectric (`createComposeRule()`) for `OfflineIndicator`, `ErrorView`, `AddChildContent`, and `EventCreationSheet` inside `./gradlew testDebugUnitTest`.
- Raise the consolidated JaCoCo instruction coverage floor in `front/build.gradle.kts` to lock in the coverage gains.

## Non-Goals

- Adding an Android emulator job to GitHub Actions (JVM Robolectric runs in seconds on `ubuntu-latest` without KVM/emulator flakiness).
- Modifying production database schema (remains version 4) or UI layout/behavior.
- Fixing pre-existing Compose Lint errors in `:feature:development`.

## Constraints

- Add `robolectric` (`4.14.1`) and `androidx-test-core` (`1.6.1`) to `gradle/libs.versions.toml` as `testImplementation` only (zero production APK impact).
- Annotate Robolectric tests with `@Config(sdk = [34])` for deterministic JDK 17 execution.
- Must pass `./gradlew detektMain jacocoRootVerification --no-daemon`.
