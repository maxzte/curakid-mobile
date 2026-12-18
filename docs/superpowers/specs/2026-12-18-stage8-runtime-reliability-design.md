# Stage 8: Runtime Reliability & Data Safety — Design Spec

**Date:** 2026-12-18
**Module Scope:** `front/` (`:app`, `:core:domain`, `:core:data`, `:core:network`, `:feature:profile`, `:feature:calendar`)

## Intent & Why

Stages 1–7 established a strong engineering baseline (offline sync foundation, localization, CI/Detekt/JaCoCo, Crashlytics logging, Hilt dispatchers, and screen decomposition). However, a runtime reliability audit of `front/` identified four remaining failure modes that can silently lose user data or crash the app in production:

1. **Silent contract breakage (Gson + Kotlin):** `core:network` uses `GsonConverterFactory`, which relies on unsafe reflection and silently writes `null` into Kotlin non-null DTO properties when backend payloads omit or null required fields, causing delayed `NullPointerException`s deep in mappers or UI.
2. **Token refresh thread starvation & race:** `TokenAuthenticator` blocks OkHttp dispatcher threads via unbounded `runBlocking { job.await() }` and clears `refreshJob` outside the coroutine's lifecycle, risking thread hangs on stalled networks or race conditions on concurrent 401s.
3. **Silent permanent sync failures:** `SyncWorker` logs `SyncResult.PermanentFailure` and returns `Result.success()` without notifying the UI, so offline-created child records, measurements, or events can remain permanently unsynced without the parent knowing.
4. **Process death data loss on long forms & missing debug guards:** Navigation 3 preserves the back stack across process death, but `AddChildViewModel` and `CalendarViewModel` keep form state only in memory (`MutableStateFlow`). Additionally, debug builds do not run `StrictMode` to catch main-thread disk writes or leaked closeables early.

## Goals

- Replace Gson in `core:network` with `kotlinx.serialization` (already in the version catalog) via Retrofit 3's official converter so malformed/missing non-null JSON fields fail fast at the network boundary.
- Bound `TokenAuthenticator` refresh waits with a configurable timeout (`15s` default) and clear `refreshJob` deterministically inside `finally` within the refresh coroutine.
- Surface permanent offline sync failures from `SyncWorker` through `SyncController` to `OfflineIndicator` with a localized tap-to-retry action (EN + UK) that survives process death via WorkManager output data.
- Preserve `AddChildFormState` and `CalendarViewModel` sheet/form/date state across process death using `SavedStateHandle`.
- Enable `StrictMode` (log-only) in debug builds via a testable configurator in `CuraKidApplication`.

## Non-Goals

- Room DAO / Compose UI test expansion (deferred to a separate Stage 9 test-depth effort).
- Certificate pinning or custom TLS trust stores.
- Changing backend API contracts or Room database schema version (remains version 4).
- Adding `SavedStateHandle` to screens that already use `rememberSaveable` (e.g., `ChatInputBar`) or stateless read-only screens.

## Anti-Goals

- No `fallbackToDestructiveMigration` in release builds or new Room migrations.
- No `penaltyDeath()` in `StrictMode` (would crash debug builds on third-party SDK startup reads).
- No new heavy reflection dependencies (e.g., `kotlin-reflect`).

## Constraints

- Kotlin `2.5.0`, AGP `9.5.3`, Retrofit `3.0.0`, `kotlinx-serialization-json` `1.13.0`, Hilt `2.61`, Min SDK `26`.
- All new user-facing strings must be localized in both `values/strings.xml` (EN) and `values-uk/strings.xml` (UK).
- Must pass `./gradlew detektMain testDebugUnitTest jacocoRootVerification lint assembleRelease`.
- Do not break existing DTO JSON field names or `UUID` serialization format (canonical string representation).

## Approaches Considered

1. **Full Runtime Hardening with `kotlinx.serialization` (Selected):**
   - Migrate `core:network` (12 DTO files, zero Gson usage outside `core:network`) to `kotlinx.serialization` + `UUIDSerializer`; harden `TokenAuthenticator`; propagate `SyncWorker` permanent failure count via `WorkInfo.outputData`; persist `AddChildViewModel` & `CalendarViewModel` via `SavedStateHandle`; enable debug `StrictMode`.
   - *Trade-off:* Touches 12 DTO files and `BaseApiTest`, but eliminates Gson completely (smaller R8 surface, compile-time Kotlin null-safety, no reflection).
2. **Keep Gson + Custom Validator Wrapper:**
   - Avoids touching DTOs, but Java reflection cannot inspect Kotlin `@NotNull` (`RetentionPolicy.CLASS`) without adding `kotlin-reflect` (~2.5 MB APK overhead). Rejected.
3. **Sync Failure Persistence in Room Table:**
   - Adds a new Room entity + migration (v4 → v5) just to store a failure flag. Rejected because WorkManager `WorkInfo.outputData` already persists across process death with zero schema changes.

## Key Design Decisions

- **Network JSON config:** `Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }` with a `Contextual` / explicit `UUIDSerializer` so extra backend fields remain forward-compatible while missing/null required fields throw `SerializationException` (mapped to `DomainError.UnknownError` by `safeApiCall`).
- **Sync failure UX:** `SyncWorker` outputs `KEY_PERMANENT_FAILURE_COUNT` in `Result.success(workDataOf(...))`. `SyncManager` exposes `hasPermanentSyncFailure: Flow<Boolean>` on `SyncController`. `OfflineIndicator` renders three mutually exclusive priority states: Offline → Syncing → Sync Failed (clickable to call `triggerSync()`).
- **Process death persistence:** Pure `SavedStateHandle` key-value mapping helpers (primitives, `String`, `ArrayList<String>`) for `AddChildFormState` and `CalendarViewModel` (`selectedDate`, `selectedMonth`, `isEventSheetOpen`, `eventForm`) — no `Parcelable` boilerplate and 100% JVM unit-testable.
