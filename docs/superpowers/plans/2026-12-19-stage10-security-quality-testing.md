# Stage 10: Security Hardening, Static Analysis & Test Depth Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Harden medical PII security and release configuration (`allowBackup`, `FLAG_SECURE`, optional TLS pinning, KeyStore recovery, narrower R8 rules), tighten Detekt static analysis, and expand critical-path test coverage across `:core:domain`, `:core:database`, `:core:data`, `:feature:profile`, and `:feature:sign-up`.

**Architecture:** Security hardening stays minimal and zero-bloat (no SQLCipher or new production dependencies) by wiring existing Android/OkHttp/KeyStore primitives cleanly behind testable seams. All new database, integration, and Compose UI tests run on JVM via Robolectric 4.14.1 (`@Config(sdk = [34])`) + `MockWebServer` so every test executes in GitHub Actions CI under `./gradlew jacocoRootVerification`.

**Tech Stack:** Kotlin 2.5.0, AGP 9.5.3, Retrofit 3.0.0, OkHttp, Room 2.8.5, Detekt 2.0, Robolectric 4.14.1, Jetpack Compose UI Test, MockWebServer, MockK, JUnit 4, Coroutines Test, JaCoCo 0.8.14.

**Spec:** `docs/superpowers/specs/2026-12-19-stage10-security-quality-testing-design.md`

## Global Constraints

- Kotlin `2.5.0`, AGP `9.5.3`, Retrofit `3.0.0`, `kotlinx-serialization-json` `1.13.0`, Hilt `2.61`, Robolectric `4.14.1`, Min SDK `26`.
- No new production dependencies; test libraries (`robolectric`, `androidx-test-core`, `ui-test-junit4`, `ui-test-manifest`, `okhttp-mockwebserver`) are already in `gradle/libs.versions.toml`.
- Annotate all Robolectric test classes with `@Config(sdk = [34])` for deterministic JDK 17 execution.
- Keep `AppDatabase` at version 4 (zero schema migrations) and keep `API_CERT_PINS` defaulting to `""` so local/ngrok debug builds are unaffected.
- Must pass full CI gate locally: `./gradlew detektMain jacocoRootVerification lint assembleRelease --no-daemon`.

## Review Focus

1. **Fail-closed `FLAG_SECURE` when passcode is enabled:** Even on non-chat/report authenticated routes (`HomeRoot`, `CalendarRoot`, `ProfileRoot`, `Settings`, `RegisterChild`), `isSensitiveDestination` must return `true` when `isPasscodeEnabled == true`, while still returning `false` on `Route.Login`. (Pinned in Task 1.)
2. **Malformed or whitespace-padded `API_CERT_PINS` / invalid `BASE_URL`:** Blank pins, trailing commas, or invalid URLs must safely produce `null` (no crash on startup), while valid comma-separated `sha256/...` pins must all attach to the exact host of `BASE_URL`. (Pinned in Task 2.)
3. **KeyStore key invalidation loop guard in `SecurityManager.encrypt()`:** If the recreated key ALSO throws `UnrecoverableKeyException` / `KeyPermanentlyInvalidatedException`, `encrypt()` must fail fast after exactly one retry rather than recursing infinitely. (Pinned in Task 3.)
4. **R8 shrinking after removing broad `domain.model` / `database.entity` keep rules:** `assembleRelease` must succeed with zero missing-class or serialization warnings and intact Room/Retrofit/kotlinx.serialization runtime contracts. (Pinned in Task 1 & verified in Task 8.)
5. **Real SQLite + `MockWebServer` offline-sync conflict protection:** An unsynced local record created offline must survive a server sync pull from `MockWebServer` without being overwritten or deleted, and must transition to `isSynced = true` after push succeeds. (Pinned in Task 7.)

---

### Task 1: Manifest, R8/ProGuard & `FLAG_SECURE` Hardening (`:app`)

**Files:**
- Modify: `app/src/main/AndroidManifest.xml:8-18`
- Modify: `app/proguard-rules.pro:40-46`
- Modify: `app/src/main/java/com/misterio/curakid/MainViewModel.kt:80-103`
- Modify: `app/src/main/java/com/misterio/curakid/MainActivity.kt:140-221`
- Test: `app/src/test/java/com/misterio/curakid/MainNavigationSecurityAndTabsTest.kt`

**Interfaces:**
- Produces: `MainViewModel.isPasscodeEnabled: StateFlow<Boolean>`
- Produces: `internal fun isSensitiveDestination(startDestination: Route?, currentEntry: NavKey?, isPasscodeEnabled: Boolean = false): Boolean`

- [ ] **Step 1: Add failing unit tests for `isPasscodeEnabled` in `MainNavigationSecurityAndTabsTest.kt`**

Add tests asserting:
- `isSensitiveDestination(Route.HomeRoot, Route.HomeRoot, isPasscodeEnabled = true)` returns `true`
- `isSensitiveDestination(Route.HomeRoot, Route.Settings, isPasscodeEnabled = true)` returns `true`
- `isSensitiveDestination(Route.RegisterChild, Route.HomeRoot, isPasscodeEnabled = true)` returns `true`
- `isSensitiveDestination(Route.Login, Route.HomeRoot, isPasscodeEnabled = true)` returns `false`
- Existing tests with default `isPasscodeEnabled = false` remain unchanged.

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests "com.misterio.curakid.MainNavigationSecurityAndTabsTest" --no-daemon`
Expected: FAIL (compilation error: too many arguments for `isSensitiveDestination`).

- [ ] **Step 3: Implement `FLAG_SECURE` update, manifest hardening, and ProGuard narrowing**
  - In `MainViewModel.kt`: expose `val isPasscodeEnabled: StateFlow<Boolean> = getIsPasscodeEnabledUseCase().stateIn(scope = viewModelScope, started = SharingStarted.Eagerly, initialValue = true)` and reuse it in `startDestination` combine.
  - In `MainActivity.kt`: update `isSensitiveDestination(startDestination: Route?, currentEntry: NavKey?, isPasscodeEnabled: Boolean = false): Boolean` so `isPasscodeEnabled && (startDestination == Route.HomeRoot || startDestination == Route.RegisterChild)` returns `true`; collect `isPasscodeEnabled` in `MainNavigation` and include it in `LaunchedEffect(startDestination, currentEntry, isPasscodeEnabled)`.
  - In `app/src/main/AndroidManifest.xml`: remove `<uses-permission android:name="android.permission.USE_EXACT_ALARM" />` and set `android:allowBackup="false"`.
  - In `app/proguard-rules.pro`: remove `-keep class com.misterio.core.database.entity.** { *; }` and `-keep class com.misterio.core.domain.model.** { *; }`.

- [ ] **Step 4: Run tests and release build verification**

Run: `./gradlew :app:testDebugUnitTest --tests "com.misterio.curakid.MainNavigationSecurityAndTabsTest" :app:assembleRelease --no-daemon`
Expected: PASS and `assembleRelease` succeeds.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/AndroidManifest.xml app/proguard-rules.pro app/src/main/java/com/misterio/curakid/MainViewModel.kt app/src/main/java/com/misterio/curakid/MainActivity.kt app/src/test/java/com/misterio/curakid/MainNavigationSecurityAndTabsTest.kt
git commit -m "security(app): harden FLAG_SECURE, manifest backup/alarm permissions, and R8 rules"
```

---

### Task 2: Optional TLS Certificate Pinning via `BuildConfig.API_CERT_PINS` (`:core:network`)

**Files:**
- Modify: `core/network/build.gradle.kts:21-33`
- Create: `core/network/src/main/java/com/misterio/core/network/CertificatePinnerFactory.kt`
- Modify: `core/network/src/main/java/com/misterio/core/network/di/NetworkModule.kt:57-96`
- Test: `core/network/src/test/java/com/misterio/core/network/CertificatePinnerFactoryTest.kt`

**Interfaces:**
- Produces: `object CertificatePinnerFactory { fun create(baseUrl: String, pinsCsv: String): CertificatePinner? }`
- Produces: `BuildConfig.API_CERT_PINS: String`

- [ ] **Step 1: Write failing unit tests in `CertificatePinnerFactoryTest.kt`**

Cover:
- Blank/whitespace `pinsCsv` → returns `null`.
- Invalid `baseUrl` (e.g., `"not-a-url"`) → returns `null`.
- Single valid pin (`"sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="`) with `"https://api.curakid.com/"` → returns non-null `CertificatePinner` whose `findMatchingPins("api.curakid.com")` has size `1`.
- Multiple comma-separated pins with whitespace and trailing comma (`" sha256/AAA... , , sha256/BBB... , "`) → returns non-null `CertificatePinner` with `2` pins for `"api.curakid.com"` and `0` pins for `"other.example.com"`.
- Malformed pin lacking `sha256/` or `sha1/` prefix is ignored (returns `null` if no valid pins remain).

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :core:network:testDebugUnitTest --tests "com.misterio.core.network.CertificatePinnerFactoryTest" --no-daemon`
Expected: FAIL (`Unresolved reference: CertificatePinnerFactory`).

- [ ] **Step 3: Implement `BuildConfig.API_CERT_PINS`, `CertificatePinnerFactory`, and wire into `NetworkModule`**
  - In `core/network/build.gradle.kts`: in both `debug` and `release` buildTypes, read `val certPins = providers.gradleProperty("API_CERT_PINS").getOrElse("")` and add `buildConfigField("String", "API_CERT_PINS", "\"$certPins\"")`.
  - In `CertificatePinnerFactory.kt`: parse host via `baseUrl.toHttpUrlOrNull()?.host ?: return null`; split `pinsCsv` by `,`, trim, keep entries starting with `sha256/` or `sha1/` with non-empty hash after `/`; return `null` if empty, otherwise build `CertificatePinner.Builder().add(host, *pins.toTypedArray()).build()`.
  - In `NetworkModule.kt`: provide `@Provides @Singleton fun provideCertificatePinner(): CertificatePinner? = CertificatePinnerFactory.create(BASE_URL, BuildConfig.API_CERT_PINS)` and apply `.apply { certificatePinner?.let(::certificatePinner) }` in both `provideAuthOkHttpClient` and `provideOkHttpClient` (`@SseClient` inherits from `baseClient.newBuilder()`).

- [ ] **Step 4: Run network unit tests**

Run: `./gradlew :core:network:testDebugUnitTest --no-daemon`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/network/build.gradle.kts core/network/src/main/java/com/misterio/core/network/CertificatePinnerFactory.kt core/network/src/main/java/com/misterio/core/network/di/NetworkModule.kt core/network/src/test/java/com/misterio/core/network/CertificatePinnerFactoryTest.kt
git commit -m "security(network): add optional BuildConfig-driven TLS CertificatePinner"
```

---

### Task 3: `SecurityManager` KeyStore Invalidation Recovery (`:core:common`)

**Files:**
- Modify: `core/common/src/main/java/com/misterio/curakid/core/common/SecurityManager.kt:104-154`
- Test: `core/common/src/test/java/com/misterio/curakid/core/common/SecurityManagerTest.kt`

**Interfaces:**
- Produces: `protected open fun getOrCreateKey(): SecretKey` and `protected open fun deleteKey()` on `SecurityManager` (testable seams for JVM unit tests without hardware KeyStore).

- [ ] **Step 1: Add failing unit tests in `SecurityManagerTest.kt`**

Add tests using a `SecurityManager` test subclass overriding `getOrCreateKey()` and `deleteKey()` with a real JVM `KeyGenerator.getInstance("AES")` key:
- `encrypt recovers once when getOrCreateKey throws UnrecoverableKeyException`: first `getOrCreateKey()` throws `UnrecoverableKeyException`, `deleteKey()` is called once, second `getOrCreateKey()` returns a valid AES-256 key, and `encrypt()` + `decrypt()` round-trips the plaintext.
- `encrypt recovers once when cipher init throws InvalidKeyException`: first key triggers `InvalidKeyException`, `deleteKey()` is called once, retry succeeds.
- `encrypt does not loop infinitely when retry also fails`: both attempts throw `UnrecoverableKeyException`; `deleteKey()` is called once and exception propagates.

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :core:common:testDebugUnitTest --tests "com.misterio.curakid.core.common.SecurityManagerTest" --no-daemon`
Expected: FAIL (`getOrCreateKey` is private / `deleteKey` does not exist).

- [ ] **Step 3: Implement single-retry key recovery in `SecurityManager.kt`**
  - Change `getOrCreateKey()` to `protected open fun getOrCreateKey(): SecretKey`.
  - Add `protected open fun deleteKey()` that loads AndroidKeyStore and calls `keyStore.deleteEntry(alias)` if `keyStore.containsAlias(alias)`.
  - Update `encrypt(data: String)` to call `encryptOnce(data)` and, on `UnrecoverableKeyException` / `KeyPermanentlyInvalidatedException` / `InvalidKeyException`, log warning via `AppLogger.w`, call `deleteKey()`, and retry `encryptOnce(data)` exactly once.

- [ ] **Step 4: Run `:core:common` tests**

Run: `./gradlew :core:common:testDebugUnitTest --no-daemon`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/common/src/main/java/com/misterio/curakid/core/common/SecurityManager.kt core/common/src/test/java/com/misterio/curakid/core/common/SecurityManagerTest.kt
git commit -m "security(common): recover corrupted AndroidKeyStore key once during encryption"
```

---

### Task 4: Enable Stricter Detekt Rules & Fix Violations Across `front/`

**Files:**
- Modify: `config/detekt/detekt.yml:36-79`
- Modify: affected `src/main/**/*.kt` files reported by `./gradlew detektMain --no-daemon`

- [ ] **Step 1: Enable the 4 rules in `config/detekt/detekt.yml`**

Set `active: true` for:
- `standard-library.UseOrEmpty`
- `naming.NoNameShadowing`
- `exceptions.TooGenericExceptionCaught`
- `coroutines.InjectDispatcher`

- [ ] **Step 2: Run Detekt to capture exact baseline findings**

Run: `./gradlew detektMain --no-daemon`
Expected: Reports all current violations across `front/` modules.

- [ ] **Step 3: Fix every reported violation cleanly**
  - `UseOrEmpty`: replace `?: ""` / `?: emptyList()` / `?: emptySet()` with `.orEmpty()`.
  - `NoNameShadowing`: rename shadowed lambda/local variables descriptively.
  - `InjectDispatcher`: inject `@IoDispatcher` / `@DefaultDispatcher` / `@MainDispatcher` (already provided by `DispatchersModule`) instead of hardcoded `Dispatchers.IO` / `Dispatchers.Default` / `Dispatchers.Main`.
  - `TooGenericExceptionCaught`: narrow catches to specific exception types (`IOException`, `SerializationException`, `GeneralSecurityException`, `IllegalArgumentException`, etc.), always rethrowing `CancellationException`; only use `@Suppress("TooGenericExceptionCaught")` at genuine top-level safety boundaries (e.g. `safeApiCall` / `SyncWorker` / `AppLogger`) with a brief inline comment.

- [ ] **Step 4: Verify Detekt and all existing tests pass**

Run: `./gradlew detektMain testDebugUnitTest --no-daemon`
Expected: PASS with zero Detekt findings and zero test regressions.

- [ ] **Step 5: Commit**

```bash
git add config/detekt/detekt.yml
git add -u
git commit -m "chore(detekt): enable InjectDispatcher, TooGenericExceptionCaught, NoNameShadowing, UseOrEmpty"
```

---

### Task 5: Remaining Room SQLite DAO Tests (`:core:database`)

**Files:**
- Create: `core/database/src/test/java/com/misterio/core/database/dao/RemainingDaosRoomTest.kt`

- [ ] **Step 1: Write `RemainingDaosRoomTest.kt` (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [34])`)**

Using in-memory `AppDatabase` (`allowMainThreadQueries().build()`), test:
- `ChartNormDao`: `insertNorms` + `getNorms(type, gender)` returns rows filtered by type & gender ordered by `x ASC`; `deleteNorms(type, gender)` removes only matching group.
- `ChildReportDao`: `insertReport` / `insertReports`, `getReportById`, `getReportBy(childId)`, `getReports(childId)` ordered by `createdAt DESC`, and `deleteReport(childId)` removes only that child's reports.
- `LifePeriodDao`: `insertLifePeriods` + `getLifePeriods()` ordered by `minMonths ASC`, `getLifePeriodById(id)`, `syncWithServer(newList)` prunes stale rows and upserts new ones, and `syncWithServer(emptyList())` clears all periods.

- [ ] **Step 2: Run `:core:database` tests**

Run: `./gradlew :core:database:testDebugUnitTest --no-daemon`
Expected: PASS.

- [ ] **Step 3: Commit**

```bash
git add core/database/src/test/java/com/misterio/core/database/dao/RemainingDaosRoomTest.kt
git commit -m "test(database): add Robolectric Room DAO tests for ChartNormDao, ChildReportDao, LifePeriodDao"
```

---

### Task 6: Domain Use-Case Unit Tests (`:core:domain`)

**Files:**
- Create: `core/domain/src/test/java/com/misterio/core/domain/usecase/AuthAndSecurityUseCasesTest.kt`
- Create: `core/domain/src/test/java/com/misterio/core/domain/usecase/ChildAndMeasurementUseCasesTest.kt`
- Create: `core/domain/src/test/java/com/misterio/core/domain/usecase/EventAndSyncUseCasesTest.kt`

- [ ] **Step 1: Write unit tests for core `:core:domain` use cases**
  - `AuthAndSecurityUseCasesTest`: `LoginUseCase`, `RegisterUseCase`, `LogoutUseCase`, `OAuthLoginUseCase`, `ForgotPasswordUseCase`, `ResetPasswordUseCase`, `VerifyEmailUseCase`, `RefreshTokenUseCase`, `GetAuthStateUseCase`, `SavePasscodeUseCase`, `VerifyPasscodeUseCase`, `ClearPasscodeUseCase`, `GetIsPasscodeEnabledUseCase`.
  - `ChildAndMeasurementUseCasesTest`: `AddChildUseCase`, `UpdateChildUseCase`, `GetChildUseCase`, `GetChildrenUseCase`, `SelectChildUseCase`, `AddMeasurementUseCase`, `GetGrowthChartTypeUseCase`, `GetPeriodReadinessUseCase`, `CompleteLifePeriodUseCase`, `SaveAssessmentDraftUseCase`, `PollReportStatusUseCase`.
  - `EventAndSyncUseCasesTest`: `AddEventUseCase`, `UpdateEventUseCase`, `DeleteEventUseCase`, `GetEventsUseCase`, `GetEventQuickPreviewUseCase`, `ScheduleVaccineEventsUseCase`, `ScheduleDoctorVisitsUseCase`, `SyncChildrenUseCase`, `SyncEventsUseCase`, `SyncMeasurementsUseCase`, `SyncHomeDataUseCase`, `SyncLifePeriodsUseCase`.
  - Verify both delegation contracts and any validation, sorting, filtering, or error propagation inside each use case.

- [ ] **Step 2: Run `:core:domain` tests**

Run: `./gradlew :core:domain:test --no-daemon`
Expected: PASS.

- [ ] **Step 3: Commit**

```bash
git add core/domain/src/test/java/com/misterio/core/domain/usecase/
git commit -m "test(domain): add unit tests for auth, security, child, measurement, event, and sync use cases"
```

---

### Task 7: Repository + Real In-Memory Room + `MockWebServer` Integration Tests (`:core:data`)

**Files:**
- Modify: `core/data/build.gradle.kts` (enable `testOptions.unitTests.isIncludeAndroidResources = true`, add `testImplementation(libs.robolectric)` and `testImplementation(libs.androidx.test.core)`, plus `testImplementation(libs.retrofit)` and `testImplementation(libs.retrofit.kotlinx.serialization)` if needed to instantiate real Retrofit APIs against `MockWebServer`)
- Create: `core/data/src/test/java/com/misterio/core/data/integration/OfflineSyncIntegrationTest.kt`

- [ ] **Step 1: Configure Robolectric in `core/data/build.gradle.kts`**

- [ ] **Step 2: Write `OfflineSyncIntegrationTest.kt` (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [34])`)**

Wire a real in-memory `AppDatabase` + real `Retrofit` (`NetworkJson.json.asConverterFactory(...)`) pointing at `MockWebServer`:
- **Child offline create → server sync pull protection → push sync:**
  1. Call `ChildRepositoryImpl.addChild(...)` while `MockWebServer` returns HTTP 503 (or offline); assert row is persisted in real Room with `isSynced == false`.
  2. Enqueue a `MockWebServer` `GET /children` response containing a different remote child; run `syncChildren()`; assert BOTH the remote child (`isSynced == true`) AND the unsynced local child (`isSynced == false`) exist in Room.
  3. Enqueue `POST /children` 200 response; run `syncPendingChanges()`; assert `SyncResult.Success` and local child in Room is now `isSynced == true`.
- **Event offline soft-delete → server pull protection → push delete:**
  1. Seed a synced event in real Room; call `deleteEvent(id)` while server returns 503; assert event is hidden from `getEvents()` and present in `eventDao.getPendingDeleteEvents()`.
  2. Enqueue `GET /events` still containing that event; run `syncEvents()`; assert pending-delete row is NOT resurrected in Room.
  3. Enqueue `DELETE /events/{id}` 200 response; run `syncPendingChanges()`; assert event is permanently deleted from Room.

- [ ] **Step 3: Run `:core:data` tests**

Run: `./gradlew :core:data:testDebugUnitTest --no-daemon`
Expected: PASS.

- [ ] **Step 4: Commit**

```bash
git add core/data/build.gradle.kts core/data/src/test/java/com/misterio/core/data/integration/OfflineSyncIntegrationTest.kt
git commit -m "test(data): add Room + MockWebServer offline-sync integration tests"
```

---

### Task 8: JVM Robolectric Compose UI Tests (`PasscodeContent`, `LoginContent`), JaCoCo Gate & Full CI Verification

**Files:**
- Modify: `feature/sign-up/build.gradle.kts` (enable `unitTests.isIncludeAndroidResources = true`, add `robolectric`, `androidx-test-core`, `androidx-compose-bom`, `androidx-compose-ui-test-junit4`, `debugImplementation(libs.androidx.compose.ui.test.manifest)`)
- Create: `feature/profile/src/test/java/com/misterio/curakid/feature/profile/PasscodeContentUiTest.kt`
- Create: `feature/sign-up/src/test/java/com/misterio/curakid/feature/signup/LoginContentUiTest.kt`
- Modify: `build.gradle.kts` (raise `jacocoRootVerification` minimum from `0.21` to verified sustainable floor >= `0.25`)

- [ ] **Step 1: Configure Robolectric + Compose UI test deps in `feature/sign-up/build.gradle.kts`** (`feature/profile` already has them from Stage 9).

- [ ] **Step 2: Write `PasscodeContentUiTest.kt` (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [34])`)**
  - Clicking digit buttons (`"1"`, `"5"`) invokes `onDigitClick(1)`, `onDigitClick(5)`.
  - Clicking backspace invokes `onDeleteClick`.
  - Non-null `errorMessage` renders error text.
  - `PasscodeMode.UNLOCK` with `isBiometricAvailable = true` displays biometric and forgot-passcode triggers and invokes `onBiometricClick` / `onForgotPasscode` (confirming dialog if applicable); `PasscodeMode.SETUP` hides forgot-passcode trigger.

- [ ] **Step 3: Write `LoginContentUiTest.kt` (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [34])`)**
  - Submit button is disabled initially and with invalid email; enabled when valid email + non-blank password are entered, and clicking it invokes `onLogin(email, password)`.
  - `emailError` / `passwordError` are rendered when passed.
  - Clicking sign-up and forgot-password links invokes `onNavigateToSignUp` and `onNavigateToForgotPassword`.

- [ ] **Step 4: Run UI tests and measure consolidated JaCoCo coverage**

Run: `./gradlew :feature:profile:testDebugUnitTest :feature:sign-up:testDebugUnitTest jacocoRootReport --no-daemon`
Expected: PASS; inspect `build/reports/jacoco/jacocoRootReport/jacocoRootReport.xml` to read exact consolidated instruction coverage.

- [ ] **Step 5: Raise JaCoCo threshold in `build.gradle.kts`**
  - Update `minimum` in `jacocoRootVerification` from `"0.21".toBigDecimal()` to the measured floor (at least `"0.25".toBigDecimal()`, leaving ~1% headroom below actual measured coverage).

- [ ] **Step 6: Run full CI gate locally**

Run: `./gradlew detektMain jacocoRootVerification lint assembleRelease --no-daemon`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Commit**

```bash
git add feature/sign-up/build.gradle.kts feature/profile/src/test/java/com/misterio/curakid/feature/profile/PasscodeContentUiTest.kt feature/sign-up/src/test/java/com/misterio/curakid/feature/signup/LoginContentUiTest.kt build.gradle.kts
git commit -m "test(ui,jacoco): add PasscodeContent and LoginContent UI tests and raise JaCoCo floor"
```
