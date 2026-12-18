# Stage 9: Database, Schema & JVM Compose UI Test Coverage Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Eliminate database and Compose UI blind spots in CI by adding TypeConverter & schema tests, real in-memory Room SQLite DAO tests via Robolectric, and JVM Compose UI tests for critical banners and forms, then raising the JaCoCo coverage gate.

**Architecture:** All new tests run on the standard JVM (`testDebugUnitTest`) using Robolectric 4.14.1 (`@Config(sdk = [34])`), Room in-memory SQLite, and Compose `createComposeRule()`. Zero production code or schema changes are required; every test executes automatically under `./gradlew jacocoRootVerification` in GitHub Actions CI.

**Tech Stack:** Room 2.8.5, Robolectric 4.14.1, AndroidX Test Core 1.6.1, Jetpack Compose UI Test (`ui-test-junit4`, `ui-test-manifest`), JUnit 4, Coroutines Test, JaCoCo 0.8.14.

**Spec:** `docs/superpowers/specs/2026-12-18-stage9-db-ui-test-coverage-design.md`

## Global Constraints

- Test-only dependencies (`testImplementation` / `debugImplementation`); zero production APK impact.
- `@Config(sdk = [34])` on all Robolectric test classes for JDK 17 compatibility.
- Keep `AppDatabase` at version 4 (zero schema migrations).
- Must pass `./gradlew detektMain jacocoRootVerification --no-daemon`.

## Review Focus

1. **Offline sync protection in `ChildDao.syncWithServer` and `EventDao.syncWithServer`:** Unsynced local rows (`isSynced = 0`) and pending-delete rows (`isDeleted = 1`) must NOT be overwritten or deleted when remote server sync runs (including empty remote lists).
2. **Malformed JSON in `DescriptionConverter` / `ListConverter`:** Corrupted SQLite text columns must return `null` / `emptyList()` instead of throwing `SerializationException`.
3. **Banner priority in `OfflineIndicator`:** Disconnected state must take precedence over `isSyncing` and `hasSyncFailure`; clicking the failure banner invokes `onRetrySync`, while clicking offline/syncing does not.
4. **Form validation & submit button enablement in `AddChildContent` and `EventCreationSheet`:** Submit button must stay disabled when form is invalid and invoke `onSubmit` when valid; delete button in `EventCreationSheet` must only appear in edit mode (`state.id != null`).

---

### Task 1: TypeConverter & Exported Room Schema Contract Tests (`:core:database`)

**Files:**
- Create: `core/database/src/test/java/com/misterio/core/database/converter/DatabaseConvertersTest.kt`
- Create: `core/database/src/test/java/com/misterio/core/database/AppDatabaseSchemaTest.kt`

- [ ] **Step 1: Write `DatabaseConvertersTest.kt`** covering `DateConverters` (LocalDate/LocalDateTime round-trip + null), `DescriptionConverter` (round-trip, null/blank, malformed JSON), and `ListConverter` (string list, questions list, answers list round-trip + malformed JSON fallback).
- [ ] **Step 2: Write `AppDatabaseSchemaTest.kt`** reading `schemas/com.misterio.core.database.AppDatabase/4.json` and asserting schema version `4` and all 9 expected tables (`children`, `measurements`, `assessments`, `events`, `life_periods`, `child_skill_assessments`, `child_reports`, `chart_norms`, `chat_messages`).
- [ ] **Step 3: Run tests**
  Run: `./gradlew :core:database:testDebugUnitTest --no-daemon`
  Expected: PASS.
- [ ] **Step 4: Commit**

---

### Task 2: Real In-Memory Room SQLite DAO Tests via Robolectric (`:core:database`)

**Files:**
- Modify: `gradle/libs.versions.toml` (add `robolectric = "4.14.1"`, `androidx-test-core = "1.6.1"`)
- Modify: `core/database/build.gradle.kts` (enable `testOptions.unitTests.isIncludeAndroidResources = true`, add `robolectric` and `androidx-test-core` test deps)
- Create: `core/database/src/test/java/com/misterio/core/database/dao/ChildDaoRoomTest.kt`
- Create: `core/database/src/test/java/com/misterio/core/database/dao/EventDaoRoomTest.kt`
- Create: `core/database/src/test/java/com/misterio/core/database/dao/DomainDaosRoomTest.kt` (covers `MeasurementDao`, `AssessmentDao`, `ChatDao`)

- [ ] **Step 1: Add Robolectric & AndroidX Test Core to `libs.versions.toml` and `core/database/build.gradle.kts`**
- [ ] **Step 2: Implement `ChildDaoRoomTest.kt`** verifying CRUD, `syncWithServer` preserving unsynced local children while pruning stale synced children, empty-list sync preserving unsynced children, and `markAsSynced`.
- [ ] **Step 3: Implement `EventDaoRoomTest.kt`** verifying chronological ordering, `softDeleteEvent` hiding rows from active queries while exposing them in `getPendingDeleteEvents`, and `syncWithServer` protecting both unsynced and pending-delete rows from remote overwrites.
- [ ] **Step 4: Implement `DomainDaosRoomTest.kt`** verifying `MeasurementDao` descending date order + sync status, `AssessmentDao` child/age filtering + skill assessment sync status, and `ChatDao` ascending `createdAt` order + `clearMessagesForChild`.
- [ ] **Step 5: Run tests**
  Run: `./gradlew :core:database:testDebugUnitTest --no-daemon`
  Expected: PASS.
- [ ] **Step 6: Commit**

---

### Task 3: JVM Robolectric Compose UI Tests for App Banners & Core Components (`:app`)

**Files:**
- Modify: `app/build.gradle.kts` (enable `testOptions.unitTests.isIncludeAndroidResources = true`, add `testImplementation(platform(libs.androidx.compose.bom))`, `testImplementation(libs.androidx.compose.ui.test.junit4)`, `testImplementation(libs.robolectric)`, `testImplementation(libs.androidx.test.core)`)
- Create: `app/src/test/java/com/misterio/curakid/ui/OfflineIndicatorUiTest.kt`
- Create: `app/src/test/java/com/misterio/curakid/ui/ErrorViewUiTest.kt`

- [ ] **Step 1: Configure Robolectric + Compose UI test deps in `app/build.gradle.kts`**
- [ ] **Step 2: Write `OfflineIndicatorUiTest.kt`** testing offline state, syncing state, permanent sync failure + tap-to-retry callback, offline precedence over sync failure, and hidden state when connected/idle/healthy.
- [ ] **Step 3: Write `ErrorViewUiTest.kt`** testing localized `DomainError.NetworkError` display and retry button click callback.
- [ ] **Step 4: Run tests**
  Run: `./gradlew :app:testDebugUnitTest --tests "com.misterio.curakid.ui.*" --no-daemon`
  Expected: PASS.
- [ ] **Step 5: Commit**

---

### Task 4: JVM Robolectric Compose UI Tests for Critical User Forms (`:feature:profile`, `:feature:calendar`)

**Files:**
- Modify: `feature/profile/build.gradle.kts` (enable `unitTests.isIncludeAndroidResources = true` + Robolectric/Compose UI test deps)
- Modify: `feature/calendar/build.gradle.kts` (enable `unitTests.isIncludeAndroidResources = true` + Robolectric/Compose UI test deps)
- Create: `feature/profile/src/test/java/com/misterio/curakid/feature/profile/AddChildContentUiTest.kt`
- Create: `feature/calendar/src/test/java/com/misterio/curakid/feature/calendar/EventCreationSheetUiTest.kt`

- [ ] **Step 1: Configure Robolectric + Compose UI test deps in `:feature:profile` and `:feature:calendar`**
- [ ] **Step 2: Write `AddChildContentUiTest.kt`** testing submit button disabled on invalid form, enabled & invokes `onSubmit` on valid form, and premature checkbox toggling `onPrematureChange`.
- [ ] **Step 3: Write `EventCreationSheetUiTest.kt`** testing create mode hides delete button and invokes `onSave`, while edit mode (`state.id != null`) displays delete button and invokes `onDelete`.
- [ ] **Step 4: Run tests**
  Run: `./gradlew :feature:profile:testDebugUnitTest :feature:calendar:testDebugUnitTest --no-daemon`
  Expected: PASS.
- [ ] **Step 5: Commit**

---

### Task 5: Raise JaCoCo Coverage Floor & Full Verification

**Files:**
- Modify: `build.gradle.kts` (raise `jacocoRootVerification` minimum based on measured consolidated coverage)

- [ ] **Step 1: Run `./gradlew detektMain jacocoRootReport --no-daemon` and inspect consolidated coverage percentage from `build/reports/jacoco/jacocoRootReport/jacocoRootReport.xml`**
- [ ] **Step 2: Raise `minimum` in `build.gradle.kts` (leaving ~1% headroom below actual measured coverage)**
- [ ] **Step 3: Run `./gradlew detektMain jacocoRootVerification --no-daemon`**
  Expected: BUILD SUCCESSFUL.
- [ ] **Step 4: Commit**
