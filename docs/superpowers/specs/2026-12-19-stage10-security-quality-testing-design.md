# Stage 10: Security Hardening, Static Analysis & Test Depth — Design Spec

**Date:** 2026-12-19
**Module Scope:** `front/` (`:app`, `:core:common`, `:core:network`, `:core:database`, `:core:domain`, `:core:data`, `:feature:profile`, `:feature:sign-up`)

## Intent & Why

Stages 1–9 established offline sync, localization, Crashlytics/Timber, Detekt 2.0, runtime reliability (`kotlinx.serialization`, `SavedStateHandle`, `StrictMode`), and initial Room + Robolectric Compose UI tests (consolidated JaCoCo instruction coverage: **21.8%**). However, a targeted audit of engineering quality, medical-data security, and test depth in `front/` surfaced three concrete gaps:

1. **Medical PII & release-hardening gaps:**
   - `AndroidManifest.xml` declares `android:allowBackup="true"` and `USE_EXACT_ALARM` (Play Store restricts `USE_EXACT_ALARM` to alarm/calendar apps; `EventNotificationSchedulerImpl` already gracefully falls back via `canScheduleExactAlarms()`).
   - `MainActivity` clears `FLAG_SECURE` on non-chat/report authenticated screens even when the user has enabled app passcode protection, allowing child medical profiles and measurements to appear in Android Recents task snapshots.
   - `proguard-rules.pro` globally keeps all `com.misterio.core.domain.model.**` and `com.misterio.core.database.entity.**` members (`{ *; }`), weakening R8 shrinking and obfuscation of medical domain models.
   - `core:network` has no configurable TLS certificate pinning (`CertificatePinner`) for release builds.
   - `SecurityManager.encrypt()` does not recover if an existing AndroidKeyStore alias becomes corrupted/unrecoverable, whereas `decrypt()` only handles failure on read.
2. **Static analysis blind spots:**
   - `config/detekt/detekt.yml` still disables high-signal rules (`InjectDispatcher`, `TooGenericExceptionCaught`, `NoNameShadowing`, `UseOrEmpty`), allowing coroutine dispatcher leaks and overly broad exception swallowing to creep back in.
3. **Critical-path test gaps:**
   - `:core:domain:usecase` has **12.6%** instruction coverage (only 2 of ~40 use cases have unit tests).
   - `:core:database` still has 3 DAOs without real SQLite/Room tests (`ChartNormDao`, `ChildReportDao`, `LifePeriodDao`, including `LifePeriodDao.syncWithServer` `@Transaction`).
   - `:core:data:repository` (**37.6%** coverage) is tested only with MockK DAOs and MockK APIs separately — no integration test exercises a real `Repository + in-memory Room + MockWebServer` offline-sync round-trip.
   - Security-critical screens (`PasscodeContent`, `LoginContent`) have zero JVM Compose UI tests in CI.

## Goals

- **Security & Release Hardening:**
  - Set `android:allowBackup="false"` and remove `USE_EXACT_ALARM` from `app/src/main/AndroidManifest.xml` (retain `SCHEDULE_EXACT_ALARM`).
  - Expose `isPasscodeEnabled: StateFlow<Boolean>` in `MainViewModel` and update `isSensitiveDestination(startDestination, currentEntry, isPasscodeEnabled)` so `FLAG_SECURE` stays active on all authenticated screens whenever passcode protection is enabled (while keeping existing `Passcode` / `AiReport` / `Chat` / `null` protection when passcode is off).
  - Add optional `API_CERT_PINS` Gradle property (`BuildConfig.API_CERT_PINS`, defaulting to `""`) in `:core:network` and configure OkHttp `CertificatePinner` (for both `AuthClient` and main `OkHttpClient`, inherited by `@SseClient`) when pins are provided, with unit tests verifying pin parsing and attachment.
  - Harden `SecurityManager` key recovery: if `getOrCreateKey()` or `encrypt()` hits an unrecoverable/invalidated KeyStore key (`UnrecoverableKeyException` / `KeyPermanentlyInvalidatedException`), delete the corrupted alias, regenerate the key, and retry once (covered by unit tests).
  - Narrow `app/proguard-rules.pro` by removing overly broad `-keep class com.misterio.core.domain.model.** { *; }` and `-keep class com.misterio.core.database.entity.** { *; }` rules (retaining only what Retrofit, `kotlinx.serialization`, and Room actually require) and verify `assembleRelease` passes cleanly.
- **Static Analysis (Detekt):**
  - Enable `InjectDispatcher`, `TooGenericExceptionCaught`, `NoNameShadowing`, and `UseOrEmpty` in `front/config/detekt/detekt.yml` and resolve all findings cleanly across `front/` (preferring real fixes over `@Suppress`; only suppress at genuine top-level boundaries with an explicit justification).
- **Test Depth & Coverage:**
  - Add unit tests for high-value `:core:domain:usecase` classes (auth, child, events, measurements, security/passcode, sync orchestration).
  - Add Robolectric in-memory Room SQLite DAO tests for the remaining 3 DAOs: `ChartNormDao`, `ChildReportDao`, and `LifePeriodDao` (including `syncWithServer` transaction).
  - Add a Robolectric + in-memory Room + `MockWebServer` integration test in `:core:data` verifying real offline-first repository + serialization + SQLite persistence (`ChildRepositoryImpl` and/or `EventRepositoryImpl` sync round-trip).
  - Add Robolectric JVM Compose UI tests (`createComposeRule()`) for `PasscodeContent` (`:feature:profile`) and `LoginContent` (`:feature:sign-up`).
  - Raise the consolidated JaCoCo instruction coverage threshold in `front/build.gradle.kts` from `0.21` to `0.25` (or the highest verified sustainable floor after tests pass).

## Non-Goals

- Encrypting the Room SQLite database with SQLCipher (adds ~5–10 MB native `.so` libraries, complicates JVM Robolectric DB tests, and requires on-device plaintext-to-encrypted migration — deferred to a potential Stage 11 if needed).
- Mass Compose UI test coverage across all 17 screens and `:core:ui:components` (deferred to a separate UI-testing stage).
- Changing backend API contracts, Room database schema version (remains version 4), or user-visible UI layouts/copy.
- Enabling Crashlytics mapping file upload without CI credentials (remains `false` when credentials are absent).

## Anti-Goals

- Breaking local development or ngrok debug builds by requiring TLS pins when `API_CERT_PINS` is empty.
- Adding blanket `@Suppress("TooGenericExceptionCaught")` across the codebase instead of catching specific exceptions or preserving `CancellationException`.
- Introducing flaky emulator-only tests into GitHub Actions CI.

## Constraints

- Kotlin `2.5.0`, AGP `9.5.3`, Retrofit `3.0.0`, `kotlinx-serialization-json` `1.13.0`, Hilt `2.61`, Robolectric `4.14.1`, Min SDK `26`.
- All Robolectric tests must use `@Config(sdk = [34])` for deterministic JDK 17 execution.
- Must pass full CI gate locally: `./gradlew detektMain jacocoRootVerification lint assembleRelease --no-daemon`.
- No new production dependencies required (all test libraries — Robolectric, Compose UI test, MockWebServer — are already in `gradle/libs.versions.toml`).

## Approaches Considered

1. **Approach A — Balanced Security Hygiene + Stricter Detekt + Critical Logic & Integration Tests (Selected):**
   - Addresses all three user goals (engineering quality, security, tests) in one cohesive stage without APK bloat or Robolectric breakage: manifest/R8/`FLAG_SECURE`/KeyStore/optional TLS pinning hardening, 4 stricter Detekt rules, remaining 3 Room DAOs, domain use-case tests, real Room+MockWebServer integration tests, and 2 security-critical Compose UI tests.
   - *Trade-off:* Does not encrypt Room at rest (SQLCipher) and does not push JaCoCo to 40% via bulk UI screen tests, keeping scope clean and CI fast.
2. **Approach B — Maximum Test Coverage Push (Bulk Compose UI + Integration Tests):**
   - Would jump JaCoCo to ~35–40% by testing 7+ Compose screens and `:core:ui:components`, but leaves real security/release gaps (`allowBackup`, `USE_EXACT_ALARM`, overly broad R8 rules, `FLAG_SECURE`, Detekt rules) unaddressed. Not selected.
3. **Approach C — Deep Security Hardening with SQLCipher + Mandatory TLS Pinning:**
   - Encrypts `curakid_db` at rest with KeyStore-wrapped passphrase, but adds ~5–10 MB native `.so` overhead, requires separate Room factory wiring for JVM Robolectric tests, and carries migration risk for existing installs. Deferred.

## Key Design Decisions

### 1. `FLAG_SECURE` Policy (`:app`)
- `MainViewModel` exposes `val isPasscodeEnabled: StateFlow<Boolean>` backed by `getIsPasscodeEnabledUseCase().stateIn(viewModelScope, SharingStarted.Eagerly, true)` (fail-closed initial value until DataStore emits).
- `isSensitiveDestination(startDestination: Route?, currentEntry: NavKey?, isPasscodeEnabled: Boolean = false)`:
  - `startDestination == null` → `true` (fail-closed)
  - `startDestination is Route.Passcode` → `true`
  - `isPasscodeEnabled && (startDestination == Route.HomeRoot || startDestination == Route.RegisterChild)` → `true`
  - `startDestination == Route.HomeRoot` → `currentEntry is Route.Passcode || currentEntry is Route.AiReport || currentEntry is Route.Chat`
  - Otherwise → `false`

### 2. Optional TLS Certificate Pinning (`:core:network`)
- `core/network/build.gradle.kts` reads `providers.gradleProperty("API_CERT_PINS").getOrElse("")` into `BuildConfig.API_CERT_PINS`.
- Format: comma-separated `sha256/...` pins (whitespace trimmed, blank entries ignored).
- Extract a pure helper `CertificatePinnerFactory.create(baseUrl: String, pinsCsv: String): CertificatePinner?` that parses the host from `baseUrl` via `HttpUrl.toHttpUrlOrNull()?.host` and returns `null` when `pinsCsv` is blank or host is invalid, or a configured `CertificatePinner` with all pins attached to that host.
- Both `provideAuthOkHttpClient` and `provideOkHttpClient` apply `.certificatePinner(pinner)` when non-null (`@SseClient` inherits from `baseClient.newBuilder()`).

### 3. `SecurityManager` KeyStore Recovery (`:core:common`)
- In `SecurityManager.encrypt(data: String)`, catch `UnrecoverableKeyException` and `KeyPermanentlyInvalidatedException` (and `InvalidKeyException` wrapping key invalidation), delete the corrupted KeyStore alias, regenerate the AES-256-GCM key, and retry encryption once.
- Keep `getOrCreateKey()` / KeyStore deletion overridable or delegated through a minimal internal/open seam so `SecurityManagerTest` can deterministically test key-invalidation recovery on JVM without AndroidKeyStore hardware.

### 4. ProGuard / R8 Narrowing (`:app`)
- Remove `-keep class com.misterio.core.domain.model.** { *; }` and `-keep class com.misterio.core.database.entity.** { *; }` from `app/proguard-rules.pro`.
- Keep Room database class (`* extends androidx.room.RoomDatabase`), `@kotlinx.serialization.Serializable` / `$$serializer` rules, and Retrofit API interface / DTO rules.
- Verify release build succeeds via `./gradlew assembleRelease --no-daemon`.

### 5. Detekt Rule Hardening (`front/config/detekt/detekt.yml`)
- Activate:
  - `coroutines.InjectDispatcher: active: true`
  - `exceptions.TooGenericExceptionCaught: active: true`
  - `naming.NoNameShadowing: active: true`
  - `standard-library.UseOrEmpty: active: true`
- Fix all violations in `src/main` across all modules so `./gradlew detektMain --no-daemon` passes with zero errors.

### 6. Test Expansion Plan
- **`:core:domain`**: Unit tests for key use cases across auth, child, event, measurement, security, and sync orchestration (focusing on use cases with real logic/validation/combining, plus contract delegation tests for core flows).
- **`:core:database`**: Robolectric Room tests for `ChartNormDao`, `ChildReportDao`, and `LifePeriodDao` (`syncWithServer` replacement + empty clear).
- **`:core:data`**: Robolectric + in-memory `AppDatabase` + `MockWebServer` integration tests for `ChildRepositoryImpl` and `EventRepositoryImpl` (local write → `MockWebServer` push/pull → SQLite state verification).
- **`:feature:profile` & `:feature:sign-up`**: Robolectric Compose UI tests for `PasscodeContent` (digit entry, delete, error display, biometric/forgot visibility per `PasscodeMode`) and `LoginContent` (email/password validation, submit enablement, loading state, navigation callbacks).
- **JaCoCo**: Raise `minimum` in `front/build.gradle.kts` from `0.21` to at least `0.25` (exact value locked to measured coverage minus ~1% buffer).

## Left to the Builder

- Exact grouping of `:core:domain` use-case test files (e.g., grouped by domain area such as `AuthUseCasesTest`, `ChildUseCasesTest`, `SecurityUseCasesTest`, `EventAndMeasurementUseCasesTest`, `SyncUseCasesTest`).
- Choosing the exact specific exception types when fixing `TooGenericExceptionCaught` findings per call site (always rethrowing `CancellationException`).
- Exact Robolectric resource/test-tag selectors for `PasscodeContentUiTest` and `LoginContentUiTest`.
