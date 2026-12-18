# Stage 8: Runtime Reliability & Data Safety Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Eliminate silent runtime crashes and data loss in the Android client by hardening debug diagnostics (`StrictMode`), `TokenAuthenticator` concurrency/timeouts, Kotlin null-safe network deserialization (`kotlinx.serialization`), user-visible offline sync failure recovery, and process-death state restoration (`SavedStateHandle`).

**Architecture:** Five independent, vertically testable hardening tasks spanning `:app`, `:core:domain`, `:core:data`, `:core:network`, `:feature:profile`, and `:feature:calendar`. Each task introduces minimal pure helpers or interfaces, preserves existing public behavior where valid, and proves every failure mode with JVM unit tests before committing.

**Tech Stack:** Kotlin 2.5.0, Jetpack Compose, Hilt 2.61, Retrofit 3.0.0 (`converter-kotlinx-serialization`), `kotlinx-serialization-json` 1.13.0, WorkManager 2.12.0, JUnit 4, MockK, Turbine, Coroutines Test.

**Spec:** `docs/superpowers/specs/2026-12-18-stage8-runtime-reliability-design.md`

## Global Constraints

- Kotlin `2.5.0`, AGP `9.5.3`, Retrofit `3.0.0`, `kotlinx-serialization-json` `1.13.0`, Min SDK `26`.
- Zero new Room migrations (`AppDatabase` stays at version 4).
- Zero new reflection dependencies (no `kotlin-reflect`).
- All new user-facing strings must exist in both `app/src/main/res/values/strings.xml` (EN) and `app/src/main/res/values-uk/strings.xml` (UK).
- `StrictMode` must be debug-only (`BuildConfig.DEBUG`) and log-only (`penaltyLog()`, never `penaltyDeath()`).
- Final branch must pass `./gradlew detektMain testDebugUnitTest jacocoRootVerification lint assembleRelease`.

## Review Focus

1. **Corrupted or partial `SavedStateHandle` bundle (e.g., invalid ISO date or unknown enum name):** ViewModels must fall back safely to default values instead of throwing `DateTimeParseException` or `IllegalArgumentException` on restore.
2. **Backend returns `null` or omits a required non-null Kotlin DTO field (e.g., `ChildResponse.name`):** `kotlinx.serialization` must throw `SerializationException` at deserialization time rather than silently creating a DTO with a `null` non-null field.
3. **Hung `/auth/refresh` endpoint during concurrent 401s:** `TokenAuthenticator` must time out after `refreshTimeoutMs`, return `null`, and clear `refreshJob` so a subsequent 401 starts a fresh refresh instead of hanging or reusing a dead job.
4. **Offline sync succeeds after a previous `PermanentFailure`:** `SyncManager.hasPermanentSyncFailure` must transition back to `false` as soon as the latest `SUCCEEDED` `WorkInfo` reports `0` permanent failures (and must not stay stuck showing the error banner).
5. **R8 minification with `kotlinx.serialization`:** Release build (`assembleRelease`) must compile cleanly with `isMinifyEnabled = true` and retain serializer companions without stale Gson ProGuard rules.

---

### Task 1: Debug `StrictMode` Configurator (`:app`)

**Files:**
- Create: `app/src/main/java/com/misterio/curakid/diagnostics/StrictModeConfigurator.kt`
- Modify: `app/src/main/java/com/misterio/curakid/CuraKidApplication.kt:20-35`
- Test: `app/src/test/java/com/misterio/curakid/diagnostics/StrictModeConfiguratorTest.kt`

**Interfaces:**
- Consumes: `BuildConfig.DEBUG` in `CuraKidApplication`.
- Produces: `StrictModeConfigurator.configure(isDebug: Boolean, applyThreadPolicy: () -> Unit, applyVmPolicy: () -> Unit)` (plus default Android `StrictMode` lambdas).

- [ ] **Step 1: Write the failing test**

Create `app/src/test/java/com/misterio/curakid/diagnostics/StrictModeConfiguratorTest.kt` testing:
- `configure invokes thread and vm policy installers when isDebug is true`
- `configure does not invoke policy installers when isDebug is false`

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests "com.misterio.curakid.diagnostics.StrictModeConfiguratorTest"`
Expected: FAIL (unresolved reference `StrictModeConfigurator`).

- [ ] **Step 3: Implement `StrictModeConfigurator` and wire into `CuraKidApplication`**

In `app/src/main/java/com/misterio/curakid/diagnostics/StrictModeConfigurator.kt`:
- Define `object StrictModeConfigurator` with:
  - `fun configure(isDebug: Boolean)` calling `configure(isDebug, ::installDefaultThreadPolicy, ::installDefaultVmPolicy)`
  - `internal fun configure(isDebug: Boolean, applyThreadPolicy: () -> Unit, applyVmPolicy: () -> Unit)`
  - `installDefaultThreadPolicy()`: `StrictMode.ThreadPolicy.Builder().detectDiskWrites().detectNetwork().detectCustomSlowCalls().penaltyLog().build()`
  - `installDefaultVmPolicy()`: `StrictMode.VmPolicy.Builder().detectLeakedSqlLiteObjects().detectLeakedClosableObjects().detectLeakedRegistrationObjects().detectActivityLeaks().penaltyLog().build()`
- Call `StrictModeConfigurator.configure(BuildConfig.DEBUG)` inside `CuraKidApplication.onCreate()` right after `super.onCreate()`.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests "com.misterio.curakid.diagnostics.StrictModeConfiguratorTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/misterio/curakid/diagnostics/StrictModeConfigurator.kt \
        app/src/main/java/com/misterio/curakid/CuraKidApplication.kt \
        app/src/test/java/com/misterio/curakid/diagnostics/StrictModeConfiguratorTest.kt
git commit -m "feat(app): enable log-only StrictMode in debug builds"
```

---

### Task 2: `TokenAuthenticator` Timeout & Refresh-Job Race Hardening (`:core:network`)

**Files:**
- Modify: `core/network/src/main/java/com/misterio/core/network/TokenAuthenticator.kt:20-100`
- Test: `core/network/src/test/java/com/misterio/core/network/TokenAuthenticatorTest.kt`

**Interfaces:**
- Consumes: `TokenManager`, `AuthApi`, `CoroutineScope`.
- Produces: `TokenAuthenticator(tokenManager, authApi, scope, refreshTimeoutMs = DEFAULT_REFRESH_TIMEOUT_MS)` with `@Inject constructor(tokenManager, authApi, scope)` delegating to primary/secondary constructor so Hilt DI stays unchanged.

- [ ] **Step 1: Write the failing tests**

In `core/network/src/test/java/com/misterio/core/network/TokenAuthenticatorTest.kt`, add:
- `authenticate returns null on refresh timeout and clears refreshJob for next attempt`:
  - Construct `TokenAuthenticator(tokenManager, authApi, testScope, refreshTimeoutMs = 50L)`.
  - First call to `authApi.refresh` suspends longer than `50L` (e.g. `delay(500L)` on a real/unconfined dispatcher or `CompletableDeferred<RetrofitResponse<AuthResponse>>().await()`). Assert first `authenticate` returns `null`.
  - Second call returns `RetrofitResponse.success(AuthResponse("recovered-token", "recovered-refresh", true))`. Assert second `authenticate` returns a request with `Authorization: Bearer recovered-token` (proving `refreshJob` was cleared and a fresh refresh ran).
- `concurrent 401s coalesce onto a single refresh call`:
  - Use a `CompletableDeferred` inside `authApi.refresh` and invoke `authenticate` from two threads simultaneously; complete the deferred and assert `coVerify(exactly = 1) { authApi.refresh(any()) }` and both callers receive `Bearer new-token`.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :core:network:testDebugUnitTest --tests "com.misterio.core.network.TokenAuthenticatorTest"`
Expected: FAIL (constructor parameter `refreshTimeoutMs` missing / timeout hangs).

- [ ] **Step 3: Harden `TokenAuthenticator`**

In `core/network/src/main/java/com/misterio/core/network/TokenAuthenticator.kt`:
- Add internal secondary constructor (or default param with `@Inject constructor` overload) accepting `refreshTimeoutMs: Long = DEFAULT_REFRESH_TIMEOUT_MS` (`15_000L`).
- Inside `scope.async`, wrap `performRefresh()` in `try { withTimeout(refreshTimeoutMs) { performRefresh() } } finally { synchronized(refreshLock) { if (refreshJob === currentJob) refreshJob = null } }` (using a `lateinit var` or holder ref so the job clears itself deterministically on completion, timeout, or cancellation).
- Catch `TimeoutCancellationException` explicitly (log warning and return `null`), rethrow other `CancellationException`s outside `withTimeout`, and remove the racy post-`await()` `synchronized` cleanup block.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :core:network:testDebugUnitTest --tests "com.misterio.core.network.TokenAuthenticatorTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/network/src/main/java/com/misterio/core/network/TokenAuthenticator.kt \
        core/network/src/test/java/com/misterio/core/network/TokenAuthenticatorTest.kt
git commit -m "fix(network): bound TokenAuthenticator refresh with timeout and deterministic job cleanup"
```

---

### Task 3: Migrate `:core:network` from Gson to `kotlinx.serialization`

**Files:**
- Modify: `gradle/libs.versions.toml` (add `retrofit-kotlinx-serialization`)
- Modify: `core/network/build.gradle.kts` (enable `libs.plugins.kotlin.serialization`, swap `retrofit-gson` for `retrofit-kotlinx-serialization` + `kotlinx-serialization-json`)
- Create: `core/network/src/main/java/com/misterio/core/network/serialization/NetworkJson.kt` (contains `UUIDSerializer` and `networkJson: Json`)
- Modify: all 12 DTO files in `core/network/src/main/java/com/misterio/core/network/dto/` (`@Serializable`, `@SerialName`, `@Contextual` or `@Serializable(with = UUIDSerializer::class)` for `UUID` fields)
- Modify: `core/network/src/main/java/com/misterio/core/network/di/NetworkModule.kt` (replace `GsonConverterFactory.create()` with `networkJson.asConverterFactory("application/json".toMediaType())`)
- Modify: `app/proguard-rules.pro` (remove obsolete Gson keep rules if unused elsewhere)
- Modify: `core/network/src/test/java/com/misterio/core/network/api/BaseApiTest.kt`
- Create: `core/network/src/test/java/com/misterio/core/network/serialization/NetworkJsonContractTest.kt`

**Interfaces:**
- Consumes: `libs.kotlinx.serialization.json`, `libs.retrofit.kotlinx.serialization`.
- Produces: `NetworkJson.json: Json` and `UUIDSerializer : KSerializer<UUID>` used by both `NetworkModule` and `BaseApiTest`.

- [ ] **Step 1: Add `retrofit-kotlinx-serialization` to `gradle/libs.versions.toml` and `core/network/build.gradle.kts`**

- In `gradle/libs.versions.toml` under `[libraries]`:
  `retrofit-kotlinx-serialization = { group = "com.squareup.retrofit2", name = "converter-kotlinx-serialization", version.ref = "retrofit" }`
- In `core/network/build.gradle.kts`:
  - Add `alias(libs.plugins.kotlin.serialization)` to `plugins`.
  - Replace `implementation(libs.retrofit.gson)` with `implementation(libs.retrofit.kotlinx.serialization)` and `implementation(libs.kotlinx.serialization.json)`.

- [ ] **Step 2: Write the failing contract test**

Create `core/network/src/test/java/com/misterio/core/network/serialization/NetworkJsonContractTest.kt` asserting:
- `decoding ChildResponse with missing required non-null name throws SerializationException`
- `decoding ChildResponse with null required non-null name throws SerializationException`
- `decoding ChildResponse ignores unknown extra backend fields`
- `UUIDSerializer round-trips canonical UUID string`

- [ ] **Step 3: Run test to verify it fails**

Run: `./gradlew :core:network:testDebugUnitTest --tests "com.misterio.core.network.serialization.NetworkJsonContractTest"`
Expected: FAIL (unresolved `NetworkJson` / `UUIDSerializer`).

- [ ] **Step 4: Implement `NetworkJson`, `UUIDSerializer`, and annotate DTOs**

- Create `NetworkJson.kt` with:
  - `object UUIDSerializer : KSerializer<UUID>` (serializes `value.toString()`, deserializes `UUID.fromString(decoder.decodeString())`).
  - `object NetworkJson { val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true; serializersModule = SerializersModule { contextual(UUID::class, UUIDSerializer) } } }`.
- Annotate every DTO class/enum in `core/network/src/main/java/com/misterio/core/network/dto/` with `@Serializable`, replace `@SerializedName(...)` with `@SerialName(...)`, and mark `UUID` fields with `@Contextual` (or `@file:UseContextualSerialization(UUID::class)` per file).
- Update `NetworkModule.kt` (`provideAuthApi`, `provideRetrofit`) and `BaseApiTest.kt` to use `NetworkJson.json.asConverterFactory("application/json".toMediaType())`.
- Clean up obsolete Gson lines in `app/proguard-rules.pro`.

- [ ] **Step 5: Run all `:core:network` and `:core:data` tests**

Run: `./gradlew :core:network:testDebugUnitTest :core:data:testDebugUnitTest`
Expected: PASS (all existing `ApiTest` suites + new `NetworkJsonContractTest` pass).

- [ ] **Step 6: Commit**

```bash
git add gradle/libs.versions.toml core/network/ app/proguard-rules.pro
git commit -m "refactor(network): migrate Retrofit serialization from Gson to kotlinx.serialization"
```

---

### Task 4: Surface Permanent Offline Sync Failures to the User (`:core:domain`, `:core:data`, `:app`)

**Files:**
- Modify: `core/domain/src/main/java/com/misterio/core/domain/sync/SyncController.kt`
- Modify: `core/data/src/main/java/com/misterio/core/data/worker/SyncWorker.kt:46-67,83-86`
- Modify: `core/data/src/main/java/com/misterio/core/data/util/SyncManager.kt:23-61`
- Modify: `app/src/main/java/com/misterio/curakid/MainViewModel.kt:33-46`
- Modify: `app/src/main/java/com/misterio/curakid/MainActivity.kt:158-163,375-378`
- Modify: `app/src/main/java/com/misterio/curakid/AppScaffoldBars.kt:56-113`
- Modify: `app/src/main/res/values/strings.xml` and `app/src/main/res/values-uk/strings.xml`
- Test: `core/data/src/test/java/com/misterio/core/data/worker/SyncWorkerTest.kt`
- Test: `app/src/test/java/com/misterio/curakid/MainViewModelNotificationTest.kt` (or new `MainViewModelSyncTest.kt`)

**Interfaces:**
- Produces on `SyncController`:
  - `val isSyncing: Flow<Boolean>`
  - `val hasPermanentSyncFailure: Flow<Boolean>`
  - `fun triggerSync()`
- Produces on `SyncWorker.Companion`:
  - `const val KEY_PERMANENT_FAILURE_COUNT = "permanent_failure_count"`
- Produces on `MainViewModel`:
  - `val hasPermanentSyncFailure: Flow<Boolean>`
  - `fun retrySync()`
- Produces on `OfflineIndicator`:
  - `fun OfflineIndicator(isConnected: Boolean, isSyncing: Boolean = false, hasSyncFailure: Boolean = false, onRetrySync: () -> Unit = {}, modifier: Modifier = Modifier)`

- [ ] **Step 1: Write the failing tests**

- In `core/data/src/test/java/com/misterio/core/data/worker/SyncWorkerTest.kt`:
  - Update/add test `doWork outputs permanent failure count when errors are permanent`: assert `result` is `ListenableWorker.Result.Success` and `(result as ListenableWorker.Result.Success).outputData.getInt(SyncWorker.KEY_PERMANENT_FAILURE_COUNT, -1) == 1`.
  - Add test `doWork outputs zero permanent failures when all sync operations succeed`: assert `outputData.getInt(SyncWorker.KEY_PERMANENT_FAILURE_COUNT, -1) == 0`.
- Create `app/src/test/java/com/misterio/curakid/MainViewModelSyncTest.kt`:
  - `retrySync delegates to syncController triggerSync`
  - `hasPermanentSyncFailure reflects syncController flow and clears when sync recovers` (emits `true` then `false`).

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :core:data:testDebugUnitTest --tests "com.misterio.core.data.worker.SyncWorkerTest" :app:testDebugUnitTest --tests "com.misterio.curakid.MainViewModelSyncTest"`
Expected: FAIL (`KEY_PERMANENT_FAILURE_COUNT` / `hasPermanentSyncFailure` / `retrySync` not defined).

- [ ] **Step 3: Implement end-to-end sync failure propagation and banner UI**

- `SyncController.kt`: add `val hasPermanentSyncFailure: Flow<Boolean>`.
- `SyncWorker.kt`:
  - Count `permanentFailureCount = results.count { it is SyncResult.PermanentFailure }`.
  - Return `Result.success(workDataOf(KEY_PERMANENT_FAILURE_COUNT to permanentFailureCount))` when no transient failure occurred.
  - Expose `const val KEY_PERMANENT_FAILURE_COUNT = "permanent_failure_count"`.
- `SyncManager.kt`:
  - Implement `hasPermanentSyncFailure: Flow<Boolean>` from `getWorkInfosForUniqueWorkFlow(SYNC_WORK_NAME)` using a pure `internal fun hasLatestPermanentFailure(workInfos: List<WorkInfo>): Boolean` helper: find the latest `WorkInfo` in `SUCCEEDED` state (when no work is `RUNNING` or `ENQUEUED`) and check `outputData.getInt(SyncWorker.KEY_PERMANENT_FAILURE_COUNT, 0) > 0`.
- `MainViewModel.kt`: keep `private val syncController: SyncController`, expose `val hasPermanentSyncFailure = syncController.hasPermanentSyncFailure`, and add `fun retrySync() { syncController.triggerSync() }`.
- `strings.xml` (EN) & `values-uk/strings.xml` (UK):
  - EN: `<string name="sync_failed_tap_to_retry">Some changes failed to sync. Tap to retry</string>`
  - UK: `<string name="sync_failed_tap_to_retry">Не вдалося синхронізувати частину змін. Натисніть, щоб повторити</string>`
- `AppScaffoldBars.kt` (`OfflineIndicator`) & `MainActivity.kt`:
  - Priority order: `!isConnected` (Offline) → `isSyncing` (Syncing) → `hasSyncFailure` (Warning/Error container with `Icons.Default.Warning` or `CloudOff`, clickable to invoke `onRetrySync`).
  - Collect `hasPermanentSyncFailure` in `MainNavigation` and pass `hasSyncFailure` + `onRetrySync = viewModel::retrySync` to `OfflineIndicator`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :core:data:testDebugUnitTest --tests "com.misterio.core.data.worker.SyncWorkerTest" :app:testDebugUnitTest --tests "com.misterio.curakid.MainViewModelSyncTest" :app:testDebugUnitTest --tests "com.misterio.curakid.MainViewModelNotificationTest"`
Expected: PASS (update any mock `SyncController` in `MainViewModelNotificationTest` if needed).

- [ ] **Step 5: Commit**

```bash
git add core/domain/src/main/java/com/misterio/core/domain/sync/SyncController.kt \
        core/data/src/main/java/com/misterio/core/data/worker/SyncWorker.kt \
        core/data/src/main/java/com/misterio/core/data/util/SyncManager.kt \
        core/data/src/test/java/com/misterio/core/data/worker/SyncWorkerTest.kt \
        app/src/main/java/com/misterio/curakid/MainViewModel.kt \
        app/src/main/java/com/misterio/curakid/MainActivity.kt \
        app/src/main/java/com/misterio/curakid/AppScaffoldBars.kt \
        app/src/main/res/values/strings.xml \
        app/src/main/res/values-uk/strings.xml \
        app/src/test/java/com/misterio/curakid/
git commit -m "feat(sync,app): surface permanent offline sync failures with tap-to-retry banner"
```

---

### Task 5: Process-Death State Restoration via `SavedStateHandle` (`:feature:profile`, `:feature:calendar`)

**Files:**
- Create: `feature/profile/src/main/java/com/misterio/curakid/feature/profile/AddChildSavedState.kt`
- Modify: `feature/profile/src/main/java/com/misterio/curakid/feature/profile/AddChildViewModel.kt:17-61`
- Test: `feature/profile/src/test/java/com/misterio/curakid/feature/profile/AddChildViewModelTest.kt`
- Create: `feature/calendar/src/main/java/com/misterio/curakid/feature/calendar/CalendarSavedState.kt`
- Modify: `feature/calendar/src/main/java/com/misterio/curakid/feature/calendar/CalendarViewModel.kt:48-70,210-275`
- Test: `feature/calendar/src/test/java/com/misterio/curakid/feature/calendar/CalendarViewModelTest.kt`

**Interfaces:**
- Consumes: `androidx.lifecycle.SavedStateHandle` (provided automatically by Hilt for both `@HiltViewModel` and `@HiltViewModel(assistedFactory = ...)`).
- Produces:
  - `AddChildViewModel(addChildUseCase: AddChildUseCase, savedStateHandle: SavedStateHandle = SavedStateHandle())` (with `@Inject constructor` accepting both params).
  - `CalendarViewModel(..., savedStateHandle: SavedStateHandle)` (injected by Hilt alongside `@Assisted("eventId")`, with default `SavedStateHandle()` only in tests).
  - Pure `restore(handle: SavedStateHandle)` / `save(handle: SavedStateHandle, ...)` helpers in `AddChildSavedState` and `CalendarSavedState`.

- [ ] **Step 1: Write the failing process-death restoration tests**

- In `AddChildViewModelTest.kt`:
  - `restores formState from SavedStateHandle after process death`: populate name, birthDate, gender, premature, gestationalWeeks, and all 4 medical lists on `vm1(addChildUseCase, handle)`, create `vm2(addChildUseCase, handle)`, and assert `vm2.formState.value == vm1.formState.value`.
  - `falls back to defaults when SavedStateHandle contains invalid gender string`: put `"INVALID_GENDER"` under the gender key and assert `AddChildViewModel` restores `Gender.MALE` without throwing.
- In `CalendarViewModelTest.kt`:
  - `restores selectedDate, selectedMonth, open sheet, and eventForm from SavedStateHandle after process death`: mutate date, open creation sheet, fill `EventFormState` fields on `vm1` with `handle`, instantiate `vm2` with the same `handle`, and assert `uiState` restores `selectedDate`, `selectedMonth`, `isEventSheetOpen == true`, and `eventForm`.
  - `falls back safely when SavedStateHandle contains corrupted date or enum values`: put `"not-a-date"` / `"UNKNOWN"` into `handle` and assert `CalendarViewModel` initializes cleanly with defaults.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :feature:profile:testDebugUnitTest --tests "com.misterio.curakid.feature.profile.AddChildViewModelTest" :feature:calendar:testDebugUnitTest --tests "com.misterio.curakid.feature.calendar.CalendarViewModelTest"`
Expected: FAIL (constructor doesn't accept `SavedStateHandle`).

- [ ] **Step 3: Implement `AddChildSavedState` + wire `AddChildViewModel`**

- Create `AddChildSavedState.kt` storing primitive/String/`ArrayList<String>` keys (`add_child_name`, `add_child_birth_date`, `add_child_gender`, `add_child_premature`, `add_child_weeks`, `add_child_allergies`, `add_child_chronic`, `add_child_past`, `add_child_features`), with `runCatching { Gender.valueOf(...) }.getOrDefault(Gender.MALE)` safe fallback.
- Inject `savedStateHandle: SavedStateHandle` into `AddChildViewModel`, initialize `_formState` via `AddChildSavedState.restore(savedStateHandle)`, and persist on every form mutation (via a small `updateForm` helper).

- [ ] **Step 4: Implement `CalendarSavedState` + wire `CalendarViewModel`**

- Create `CalendarSavedState.kt` storing `selectedMonth` (ISO `LocalDate`), `selectedDate` (ISO `LocalDate`), `isEventSheetOpen` (`Boolean`), and `EventFormState` fields (`id` String?, `title`, `type` enum name, `date` ISO `LocalDateTime`, `location`, `description`, `status` enum name), with `runCatching` fallbacks to defaults on any parse failure.
- Inject `savedStateHandle: SavedStateHandle` into `CalendarViewModel`, initialize `_selectedMonth`, `_selectedDate`, `_isEventSheetOpen`, `_eventForm` from `CalendarSavedState.restore(savedStateHandle)`, and persist whenever those flows are updated (including clearing/closing on `onCloseEventSheet()`).

- [ ] **Step 5: Run tests to verify they pass**

Run: `./gradlew :feature:profile:testDebugUnitTest --tests "com.misterio.curakid.feature.profile.AddChildViewModelTest" :feature:calendar:testDebugUnitTest --tests "com.misterio.curakid.feature.calendar.CalendarViewModelTest"`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add feature/profile/src/main/java/com/misterio/curakid/feature/profile/AddChildSavedState.kt \
        feature/profile/src/main/java/com/misterio/curakid/feature/profile/AddChildViewModel.kt \
        feature/profile/src/test/java/com/misterio/curakid/feature/profile/AddChildViewModelTest.kt \
        feature/calendar/src/main/java/com/misterio/curakid/feature/calendar/CalendarSavedState.kt \
        feature/calendar/src/main/java/com/misterio/curakid/feature/calendar/CalendarViewModel.kt \
        feature/calendar/src/test/java/com/misterio/curakid/feature/calendar/CalendarViewModelTest.kt
git commit -m "feat(profile,calendar): persist form and calendar state across process death via SavedStateHandle"
```

---

### Task 6: Full Quality Gate Verification

**Files:**
- None (verification only; fix any Detekt, Lint, or R8 findings surfaced).

- [ ] **Step 1: Run Detekt, full unit tests + JaCoCo verification, Android Lint, and R8 Release APK build**

Run from `front/`:
```bash
./gradlew detektMain jacocoRootVerification lint assembleRelease --no-daemon
```
Expected: BUILD SUCCESSFUL with zero Detekt violations, all unit tests passing, JaCoCo >= 0.19, zero Lint errors, and R8 release APK built cleanly with `kotlinx.serialization`.
