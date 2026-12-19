# Stage 11: Security Follow-Ups, Domain Validation & Test Polish Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Close every non-blocking security, domain-validation, UI-scrolling, and test-polish follow-up surfaced by Stage 10's Task 6 audit and final whole-branch review.

**Architecture:** Four small, independent tasks grouped by module boundary (`:core:network` + `:core:common`, `:core:domain`, `:core:data`, and `:feature:profile` + `:feature:sign-up`), keeping each diff minimal and ending with the full CI gate.

**Tech Stack:** Kotlin 2.5.0, OkHttp, AndroidKeyStore, Room 2.8.5, MockWebServer, Jetpack Compose, Robolectric 4.16.1, MockK, JUnit 4, Coroutines Test, Detekt 2.0, JaCoCo 0.8.14.

**Spec:** `docs/superpowers/specs/2026-12-19-stage11-hardening-validation-polish-design.md`

## Global Constraints

- Zero new production dependencies.
- Keep `AppDatabase` at version 4 (zero schema migrations).
- `@Config(sdk = [34])` on all Robolectric test classes.
- Must pass `./gradlew detektMain jacocoRootVerification lint assembleRelease --no-daemon`.

## Review Focus

1. **`CertificatePinnerFactory` typo fail-fast vs blank default:** `""` / `"   "` / `" , "` still returns `null` (so unset pins stay disabled), whereas `"sha257/AAA="` or `"sha256/"` throws `IllegalArgumentException` (never silently disables pinning). (Task 1.)
2. **`SecurityManager` thread-safe recovery:** Holding `keyLock` across key lookup, deletion, and single-retry encryption ensures concurrent calls cannot delete a freshly rotated key; single-retry bound still fails fast without recursion. (Task 1.)
3. **`AddMeasurementUseCase` mixed valid + invalid metrics:** Passing `weight = 7.5, height = 0.0` or `weight = 7.5, headCirc = -2.0` must fail with `IllegalArgumentException`, while `weight = 7.5, height = null, headCirc = null` succeeds. (Task 2.)
4. **`SyncHomeDataUseCase` short-circuit:** When `syncChildrenUseCase` fails and `childId != null`, neither `syncEventsUseCase` nor `syncChildAiReportsUseCase` is called (`coVerify(exactly = 0)`). (Task 2.)
5. **Same-ID conflict in `OfflineSyncIntegrationTest`:** When an unsynced local child (`isSynced = false`) has an updated name and server pull returns a stale payload with the SAME `id`, Room preserves the local unsynced name and `isSynced = false`. (Task 3.)

---

### Task 1: Security Follow-Ups (`:core:network`, `:core:common`)

**Files:**
- Modify: `core/network/build.gradle.kts:21-35`
- Modify: `core/network/src/main/java/com/misterio/core/network/CertificatePinnerFactory.kt`
- Modify: `core/network/src/test/java/com/misterio/core/network/CertificatePinnerFactoryTest.kt`
- Modify: `core/network/src/test/java/com/misterio/core/network/TokenAuthenticatorTest.kt`
- Modify: `core/common/src/main/java/com/misterio/curakid/core/common/SecurityManager.kt`

- [ ] **Step 1: Update tests first (TDD RED)**
  - In `CertificatePinnerFactoryTest.kt`: update the malformed-pin test to assert `IllegalArgumentException` is thrown for `"sha257/AAA="`, `"pin-sha256/AAA="`, and `"sha256/"` / `"sha1/"`; keep blank/whitespace/trailing-comma-only returning `null`, and add a positive `sha1/` pin test.
  - In `TokenAuthenticatorTest.kt`: add a test where `tokenManager.save(...)` throws `ProviderException("Keystore unavailable")` and assert `authenticate(...)` returns `null`.
- [ ] **Step 2: Run focused tests to confirm failure**
  Run: `./gradlew :core:network:testDebugUnitTest --tests "com.misterio.core.network.CertificatePinnerFactoryTest" --no-daemon`
  Expected: FAIL on unrecognized-prefix assertions.
- [ ] **Step 3: Implement minimal changes**
  - `CertificatePinnerFactory.kt`: split by `,`, trim, drop blank entries; if none remain return `null`; for each remaining entry `require(...)` it starts with `sha256/` or `sha1/` and has non-empty hash after `/`.
  - `core/network/build.gradle.kts`: set `buildConfigField("String", "API_CERT_PINS", "\"\"")` in `debug`, and use `providers.gradleProperty("API_CERT_PINS").getOrElse("")` only in `release`.
  - `SecurityManager.kt`: add `private val keyLock = Any()` and wrap `encrypt()` (lookup + optional single retry) and `getOrCreateKey()`/`deleteKey()` inside `synchronized(keyLock)` (avoiding `deleteKey()` wiping a key freshly created by another thread).
- [ ] **Step 4: Verify `:core:network` and `:core:common` tests pass**
  Run: `./gradlew :core:network:testDebugUnitTest :core:common:testDebugUnitTest --no-daemon`
  Expected: PASS.
- [ ] **Step 5: Commit**
  `git commit -m "security(network,common): fail fast on malformed cert pins, scope to release, and synchronize KeyStore recovery"`

---

### Task 2: Domain Validation & Sync Correctness (`:core:domain`)

**Files:**
- Modify: `core/domain/src/main/java/com/misterio/core/domain/usecase/AddMeasurementUseCase.kt`
- Modify: `core/domain/src/main/java/com/misterio/core/domain/usecase/RegisterUseCase.kt`
- Modify: `core/domain/src/main/java/com/misterio/core/domain/usecase/ScheduleVaccineEventsUseCase.kt`
- Modify: `core/domain/src/main/java/com/misterio/core/domain/usecase/SyncHomeDataUseCase.kt`
- Modify: `core/domain/src/test/java/com/misterio/core/domain/usecase/ChildAndMeasurementUseCasesTest.kt`
- Modify: `core/domain/src/test/java/com/misterio/core/domain/usecase/AuthAndSecurityUseCasesTest.kt`
- Modify: `core/domain/src/test/java/com/misterio/core/domain/usecase/EventAndSyncUseCasesTest.kt`

- [ ] **Step 1: Update/add failing tests (TDD RED)**
  - `ChildAndMeasurementUseCasesTest.kt`: add cases asserting `AddMeasurementUseCase` fails with `IllegalArgumentException` (without calling repo) for `(weight = 7.5, height = 0.0, headCirc = null)` and `(weight = 7.5, height = null, headCirc = -2.0)`.
  - `AuthAndSecurityUseCasesTest.kt`: add invalid emails `user@..com`, `.user@example.com`, `user.@example.com`, `user@.example.com`, `user@example.com.`, `user..name@example.com`.
  - `EventAndSyncUseCasesTest.kt`: update `ScheduleVaccineEventsUseCase` call to `useCase(childId)` (no `childBirthDate`); update `SyncHomeDataUseCase` children-failure test to assert `coVerify(exactly = 0) { syncEventsUseCase(any()) }` and `coVerify(exactly = 0) { syncChildAiReportsUseCase(any()) }`.
- [ ] **Step 2: Run `:core:domain:test` to confirm RED**
- [ ] **Step 3: Implement minimal fixes**
  - `AddMeasurementUseCase.kt`: validate `listOfNotNull(weight, height, headCirc)` is non-empty and `.all { it > 0.0 }` (keep `IllegalArgumentException`).
  - `RegisterUseCase.kt`: replace `EMAIL_REGEX` with `"^(?!.*\\.\\.)[A-Za-z0-9+_.-]+(?<!\\.)@[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)*\\.[A-Za-z]{2,}$".toRegex()` (and reject leading dot via `^[A-Za-z0-9+_-]`).
  - `ScheduleVaccineEventsUseCase.kt`: drop unused `childBirthDate: LocalDate` parameter and unused `LocalDate` import.
  - `SyncHomeDataUseCase.kt`: if `childrenResult.isFailure`, return `childrenResult` immediately before launching events/reports syncs.
- [ ] **Step 4: Run `:core:domain:test --no-daemon`**
  Expected: PASS.
- [ ] **Step 5: Commit**
  `git commit -m "fix(domain): tighten measurement/email validation, drop unused param, and short-circuit home sync"`

---

### Task 3: Warning Cleanup & Same-ID Offline Conflict Test (`:core:data`)

**Files:**
- Modify: `core/data/src/main/java/com/misterio/core/data/repository/EventRepositoryImpl.kt:105-110`
- Modify: `core/data/src/test/java/com/misterio/core/data/integration/OfflineSyncIntegrationTest.kt`

- [ ] **Step 1: Remove redundant `.map { Unit }` in `EventRepositoryImpl.kt:109`.**
- [ ] **Step 2: Add `child server pull does not overwrite unsynced local edit with same id` in `OfflineSyncIntegrationTest.kt`**
  - Seed an unsynced local child (`id = localId`, `name = "Offline Edit"`, `isSynced = false`).
  - Enqueue `GET /api/v1/children` returning a child with the exact same `id = localId` and stale `name = "Stale Server Name"`.
  - Run `childRepository.syncChildren(force = true)` and assert Room still holds `name == "Offline Edit"` and `isSynced == false`.
- [ ] **Step 3: Run `:core:data:testDebugUnitTest --no-daemon`**
  Expected: PASS with no `Expression is unused.` warning on `EventRepositoryImpl.kt`.
- [ ] **Step 4: Commit**
  `git commit -m "fix(data): remove redundant map call and test same-ID offline conflict protection"`

---

### Task 4: `PasscodeContent` Scroll Polish, UI Test Additions & Full CI Gate (`:feature:profile`, `:feature:sign-up`, root)

**Files:**
- Modify: `feature/profile/src/main/java/com/misterio/curakid/feature/profile/PasscodeScreen.kt:158-229`
- Modify: `feature/profile/src/test/java/com/misterio/curakid/feature/profile/PasscodeContentUiTest.kt`
- Modify: `feature/sign-up/src/test/java/com/misterio/curakid/feature/signup/LoginContentUiTest.kt`

- [ ] **Step 1: Make `PasscodeContent`'s `Column` scrollable & clear the Back button**
  - Add `.verticalScroll(rememberScrollState())` and top padding (e.g. `padding(horizontal = 24.dp, vertical = 72.dp)` or keeping Back button above/outside scroll clearance so it never overlaps the title on compact viewports).
- [ ] **Step 2: Update `PasscodeContentUiTest.kt` & `LoginContentUiTest.kt`**
  - `PasscodeContentUiTest.kt`: switch `assertEquals(false, forgotConfirmed)` → `assertFalse(forgotConfirmed)`.
  - Create or add a compact-viewport check (`@Config(sdk = [34], qualifiers = "w320dp-h470dp-mdpi")` via a tiny companion test class or separate method class in the same file) asserting `passcode_forgot` is reachable with `performScrollTo().assertIsDisplayed()`.
  - `LoginContentUiTest.kt`: add `loading state disables submit button and suppresses onLogin` passing `uiState = UiState.Loading` with valid email + password and asserting the submit button is not enabled and `onLogin` is not called.
- [ ] **Step 3: Run full CI gate locally**
  Run: `./gradlew detektMain jacocoRootVerification lint assembleRelease --no-daemon`
  Expected: `BUILD SUCCESSFUL` (exit code 0, zero Detekt findings, zero test failures).
- [ ] **Step 4: Commit**
  `git commit -m "fix(profile,tests): make PasscodeContent scrollable and polish UI tests"`
