# Stage 12 Design: Test Depth for Blind Spots (Receivers, Notifications, Navigation, Repositories, Compose UI)

**Date:** 2026-12-19  
**Scope:** `front/` (CuraKid Android client)  
**Branch:** `main`  
**Status:** Approved

---

## 1. Intent & Why

After Stages 10–11, `front/` has a solid security baseline (`FLAG_SECURE`, `allowBackup=false`, narrowed R8 rules, optional release TLS pinning, synchronized `AndroidKeyStore` recovery), clean Detekt rules, and strong unit test coverage in `:core:domain` (80.5%) and `:core:network` DTOs (71.3%).

However, the latest consolidated JaCoCo report (**33.49%** total instruction coverage; gate at `0.32`) shows a sharp imbalance — several high-impact runtime paths remain nearly untested:

| Package | Current Coverage | Missed Instructions | Risk |
|---|---|---|---|
| `feature.home` | 8.8% | 6,469 | Main dashboard, AI reports, upcoming events, vaccine details |
| `feature.development` | 20.1% | 18,514 | Core pediatric growth & milestone tracking screens |
| `feature.chat` | 22.6% | 4,083 | Medical AI chat UI & streaming states |
| `core.ui.components` | 22.0% | 5,754 | Shared design system components used across all screens |
| `core.data.repository` | 44.5% | 4,652 | Only `EventRepositoryImpl` has Room + MockWebServer integration tests |
| `app.navigation` | 0.0% | 1,404 | Multi-stack Navigation 3 tab switching and back-stack logic |
| `app.notification` | 0.0% | 490 | FCM silent sync, WorkManager deduplication, notification display |
| `core.data.receiver` | 3.1% | 406 | Alarm reminders and post-boot rescheduling |

Stage 10 proved the value of end-to-end JVM integration tests when `OfflineSyncIntegrationTest` caught a real P0 wire bug in `EventApi.deleteEvent`. Stage 12 targets these exact blind spots on the JVM (unit + Robolectric) without adding production dependencies or risking database schema changes.

---

## 2. Goals, Non-Goals & Anti-Goals

### Goals
1. **Receivers & Push Notifications (`:core:data`, `:app`):** Cover `EventAlarmReceiver`, `BootCompletedReceiver`, and `CurakidFirebaseMessagingService` behavior under Robolectric (permission checks, settings toggles, silent `DATA_SYNC`, WorkManager deduplication, token registration, boot rescheduling).
2. **Navigation State & Back Stack (`:app`):** Cover `Navigator` and `NavigationState` multi-stack tab switching, nested push/pop, and `goBack()` return-to-start behavior.
3. **Room + MockWebServer Repository Integration (`:core:data`):** Add real in-memory Room SQLite + `MockWebServer` + Retrofit/`kotlinx.serialization` integration tests for `ChildRepositoryImpl`, `MeasurementRepositoryImpl`, and `ChatRepositoryImpl` (including SSE streaming / error handling).
4. **Robolectric Compose UI Tests (`:core:ui`, `:feature:home`, `:feature:chat`, `:feature:development`):** Enable Robolectric Compose UI testing in those 4 modules and add behavioral UI tests for shared components and primary screens (`HomeContent`, `AiReportContent`, `UpcomingEventsContent`, `VaccinationDetailContent`, `ChatContent`, `DevelopmentContent`, `ChildDetailsScreen`'s `ScreenContent`, `TransitionReadinessContent`).
5. **Raise CI Coverage Gate:** Re-measure consolidated JaCoCo coverage across `front/` and raise `jacocoRootVerification` from `0.32` to a sustainable floor based on the measured result (target `>= 0.44`, leaving ~1–2% headroom below the actual measurement).

### Non-Goals
- No new production dependencies in `libs.versions.toml` or module `build.gradle.kts` files (only reusing existing test artifacts already declared in `libs.versions.toml`).
- No `AppDatabase` schema changes (stays at version 4) and no SQLCipher integration (deferred to a potential future stage).
- No UI redesign, new user-facing features, or Compose stability/Detekt complexity refactoring.
- No emulator-dependent `androidTest` suites — all new tests must run deterministically in JVM CI (`./gradlew jacocoRootVerification`).

### Anti-Goals
- **No coverage padding:** Every UI and integration test must assert real user-visible state, interactions/callbacks, Room persistence, or HTTP wire contracts — not empty "renders without crashing" smoke tests.
- **No flaky tests:** No `Thread.sleep`, no real network calls, no unsynchronized shared state in `MockWebServer.Dispatcher`, and no hardcoded wall-clock dates that break in future years.

---

## 3. Approaches Considered

| Approach | Summary | Trade-offs |
|---|---|---|
| **A — Test Depth for Blind Spots (Selected)** | Close the largest JaCoCo & regression gaps across receivers/notifications, navigation, Room+MockWebServer repositories, and Robolectric Compose UI; raise JaCoCo floor. | Zero new prod deps, zero DB risk, highest regression protection; does not add at-rest DB encryption or Compose runtime optimizations yet. |
| **B — Room At-Rest Encryption (SQLCipher)** | Encrypt `AppDatabase` with `sqlcipher-android` + KeyStore-wrapped key and one-time plaintext migration. | Strong medical-PII security story, but adds 2–4 MB native `.so` dependency and requires physical device/emulator verification outside Robolectric. |
| **C — Compose Performance & Code Complexity** | Add Compose stability config (`@Immutable`, `UUID`/`java.time.*`), audit recompositions, enable stricter Detekt complexity rules. | Cleaner and smoother UI code, but leaves 0–22% blind spots in notifications, navigation, and repositories untested. |

**Decision:** User selected **Approach A** to maximize engineering reliability and close the remaining untested runtime surfaces first. Approaches B and C remain clean candidates for future stages.

---

## 4. Technical Design

### 4.1 Receivers & Push Notifications (`:core:data`, `:app`)

- **`EventAlarmReceiverTest` (`:core:data`, Robolectric):**
  - Instantiate `EventAlarmReceiver` directly in Robolectric and assign its `@Inject` `lateinit` fields (`settingsManager`, `ioDispatcher` = `UnconfinedTestDispatcher()`), invoking `onReceive(context, intent)` via Robolectric's `BroadcastReceiver` support (or `shadowOf(receiver)` / `PendingResult` handling).
  - Verify:
    - When `isNotificationsEnabled` is `true` and `POST_NOTIFICATIONS` is granted (on API 33+ via `Shadows.shadowOf(application).grantPermissions(...)`), `NotificationManager` posts a notification on `CHANNEL_ID` with the intent title/description and expected `PendingIntent` extras.
    - Missing title falls back to `R.string.event_default_title`.
    - When `isNotificationsEnabled` is `false`, no notification is posted.
    - On API 33+ without `POST_NOTIFICATIONS` permission, no notification is posted and no exception escapes.
- **`BootCompletedReceiverTest` (`:core:data`, Robolectric):**
  - Test `BootCompletedReceiver.onReceive` for `Intent.ACTION_BOOT_COMPLETED`, `Intent.ACTION_MY_PACKAGE_REPLACED`, and an unrelated action (ignored without querying `eventDao`).
  - Test `rescheduleActiveFutureEvents` directly: filters out past events and schedules only future active events; catches non-cancellation exceptions without crashing; rethrows `CancellationException`.
- **`CurakidFirebaseMessagingServiceTest` (`:app`, Robolectric):**
  - Build the service via `Robolectric.buildService(CurakidFirebaseMessagingService::class.java).create().get()` (or subclass/direct field injection for `@Inject` dependencies: `notificationRepository`, `appDataStore`, `settingsManager`, `syncController`, `ioDispatcher` = `UnconfinedTestDispatcher()`).
  - Use `mockkStatic(WorkManager::class)` (author call: keeps `libs.versions.toml` completely frozen with zero new dependencies, avoiding `androidx.work:work-testing`) to verify `cancelUniqueWork("event_notification_$eventId")` and graceful handling of `IllegalStateException`.
  - Verify:
    - `DATA_SYNC` silent push triggers `syncController.triggerSync()` and does not post a notification.
    - When `isNotificationsEnabled` is `false`, regular push does not post a notification.
    - When `isNotificationsEnabled` is `true`, regular push extracts title/body (from notification payload or data map fallback), cancels `event_notification_$eventId` in `WorkManager` when `eventId` is present, and posts a notification on `FCM_CHANNEL_ID`.
    - `onRegistered(token)` calls `notificationRepository.registerDeviceToken(token)` and `appDataStore.saveFcmToken(token)`.

*Note on `@AndroidEntryPoint` under Robolectric:* Because Hilt's generated base class attempts Hilt injection in `super.onReceive` / `super.onCreate` when invoked on a non-Hilt `Application`, the builder may either use `@HiltAndroidTest` / Robolectric test application or extract/invoke package-internal testable entry helpers (as `BootCompletedReceiver.kt` already does with `internal suspend fun rescheduleActiveFutureEvents`), keeping production behavior identical and avoiding unnecessary Hilt test-runner complexity.

### 4.2 Navigation State & Multi-Stack Routing (`:app`)

- **`NavigatorAndNavigationStateTest` (`:app`, unit / Robolectric):**
  - Test `Navigator` with a real `NavigationState` (`mutableStateOf` + `NavBackStack` per top-level route):
    - Navigating to a top-level route switches `state.topLevelRoute` without duplicating stack entries.
    - Navigating to a child/detail route appends it to the active top-level stack.
    - `goBack()` pops a child route from the current stack.
    - `goBack()` at the root of a non-start top-level tab returns `state.topLevelRoute` to `state.startRoute`.
    - `goBack()` throws `IllegalStateException` if the current top-level stack is missing.
  - Test `NavigationState.getTopLevelRoutesInUse()` (when on `startRoute` vs. another tab).

### 4.3 Room + MockWebServer Repository Integration Tests (`:core:data`)

Following the established pattern in `OfflineSyncIntegrationTest.kt` (in-memory `AppDatabase` + `MockWebServer` + real Retrofit + `kotlinx.serialization` JSON + thread-safe `Dispatcher` using `CopyOnWriteArrayList`/`AtomicInteger`):

- **`ChildAndMeasurementIntegrationTest` (`:core:data`, Robolectric):**
  - `ChildRepositoryImpl`: strictly covers existing repository methods (`syncChildren`, `addChild`, `updateChild`, `syncPending`, `getSelectedChild`) — verifying HTTP method/path/body + `ChildDao` persistence + graceful offline/HTTP error handling.
  - `MeasurementRepositoryImpl`: strictly covers existing repository methods (`syncMeasurementsForChild`, `addMeasurement`, `getMeasurementNorms`, `syncPending`) — verifying HTTP contract + `MeasurementDao`/`ChartNormDao` persistence + error propagation.
- **`ChatRepositoryIntegrationTest` (`:core:data`, Robolectric):**
  - `ChatRepositoryImpl`: fetch/sync message history into `ChatDao`, send message over SSE/HTTP against `MockWebServer` (streaming chunks + completion), verify persisted messages in Room and error handling when server returns HTTP 500 or malformed stream.
- **Bug-fix policy:** If any integration test uncovers a real contract or persistence bug (as in Stage 10's `EventApi.deleteEvent`), fix the production bug in a dedicated commit before finalizing the test, keeping backend compatibility verified against `back/`.

### 4.4 Robolectric Compose UI Tests (`:core:ui`, `:feature:home`, `:feature:chat`, `:feature:development`)

- **Gradle test setup:** In `:core:ui`, `:feature:home`, `:feature:chat`, and `:feature:development` `build.gradle.kts`, enable `testOptions { unitTests.isIncludeAndroidResources = true }` and add the same test dependencies already used in `:feature:sign-up` and `:feature:profile` (`libs.robolectric`, `libs.androidx.compose.ui.test.junit4`, `debugImplementation(libs.androidx.compose.ui.test.manifest)`, plus `compose.bom` for `testImplementation`).
- **Minimal visibility adjustments (only where private):**
  - `feature/development/.../DevelopmentScreen.kt`: change `private fun DevelopmentContent` → `internal fun DevelopmentContent`.
  - `feature/development/.../ChildDetailsScreen.kt`: change `private fun ScreenContent` → `internal fun ScreenContent`.
  - No public API changes; no business logic changes unless a real UI bug is uncovered.
- **Test suites:**
  - **`:core:ui` (`CoreUiComponentsTest`):** Behavioral Compose tests for `CuraKidButton` (enabled/disabled/loading click handling), `CuraKidTextField` (text input, error state, password visibility toggle if applicable), `CuraKidAlertDialog` (confirm/dismiss callbacks), `EventListItem` (title/time/click), `MilestoneItem` (checked/unchecked toggle), `AiReportCard` (content + click), `ScreenHeader` (title + back button).
  - **`:feature:home` (`HomeFeatureUiTest`):** Tests for `HomeContent` (loading, empty child, populated dashboard with child switcher/cards/actions), `AiReportContent` (loading, error retry, report sections), `UpcomingEventsContent` (empty vs. populated list + item click), `VaccinationDetailContent` (details display + action callbacks).
  - **`:feature:chat` (`ChatContentUiTest`):** Tests for `ChatContent` (empty state/suggestions, rendering user & AI messages, typing and sending a message via button/callback, disabled/streaming state while AI responds, error state).
  - **`:feature:development` (`DevelopmentFeatureUiTest`):** Tests for `DevelopmentContent` (tabs/periods, milestone list & toggle callbacks, empty/loading/error states), `ScreenContent` in `ChildDetailsScreen` (measurement metrics, add/edit actions), and `TransitionReadinessContent` (readiness summary + confirm/dismiss actions).

### 4.5 Verification & JaCoCo Gate

1. Run targeted module Detekt + unit tests as each task completes.
2. Run the full CI verification gate after all tasks:
   ```bash
   ./front/gradlew -p front detektMain jacocoRootVerification lint assembleRelease --no-daemon
   ```
3. Inspect the generated `jacocoRootReport.xml`, verify coverage gains across all target packages, and raise the `jacocoRootVerification` minimum threshold in `front/build.gradle.kts` from `0.32` to the achieved level minus ~1–2% headroom (target `>= 0.44`), then re-verify `jacocoRootVerification`.

---

## 5. Decisions Left to the Builder

- Exact decomposition of test files (e.g., one file per screen vs. grouped per feature module) and shared test fixtures/builders.
- Whether `@AndroidEntryPoint` receivers/services are tested via direct helper delegation or Robolectric test-application setup, provided real lifecycle/intent/notification paths are exercised cleanly without flaking.
- Exact `jacocoRootVerification` threshold value once the final report is measured (must be `>= 0.44` if achieved, or documented with exact measured percentage if slightly lower).
- Exact subset of `core:ui:components` composables beyond the listed 7 if additional high-instruction components (e.g. `RulerSlider`, `SectionHeader`, `LoadingScreen`) are straightforward to cover.
