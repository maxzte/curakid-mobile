# Stage 12 — Test Depth for Blind Spots Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Close the largest remaining JaCoCo and regression blind spots across `front/` (receivers/FCM, Navigation 3 multi-stack routing, Room + MockWebServer repository integration, and Robolectric Compose UI across `:core:ui`, `:feature:home`, `:feature:chat`, `:feature:development`) and raise the `jacocoRootVerification` gate from `0.32` to `>= 0.44`.

**Architecture:** All new tests run deterministically on the JVM using JUnit 4, MockK, Coroutines Test, Robolectric 4.16.1, Room in-memory SQLite, OkHttp `MockWebServer`, and Compose UI Test (`createComposeRule()`). Where Hilt `@AndroidEntryPoint` receivers/services block bare Robolectric instantiation, tests either delegate through package-internal testable entry helpers or assign `@Inject` fields directly on a test subclass; no production architecture or database schema is changed.

**Tech Stack:** Kotlin 2.3, Jetpack Compose + Material 3, Navigation 3, Room 2.8 (schema v4), Retrofit 3 + `kotlinx.serialization`, OkHttp SSE + `MockWebServer`, Robolectric 4.16.1, MockK, Detekt 2.0, JaCoCo 0.8.14.

**Spec:** `front/docs/superpowers/specs/2026-12-19-stage12-test-depth-blindspots-design.md`

## Global Constraints

- Zero new dependencies in `front/gradle/libs.versions.toml` (reuse existing test artifacts only; no `androidx.work:work-testing`).
- No `AppDatabase` schema changes (stays at version 4) and no SQLCipher.
- No public API changes or UI redesigns; only minimal `private` → `internal` visibility adjustments on `*Content` composables (or package-internal testable helpers for `@AndroidEntryPoint` receivers/services) and real bug fixes if integration tests uncover contract/persistence bugs (verified against `back/`).
- No `Thread.sleep`, no real network calls, no hardcoded wall-clock dates that break in future years, and thread-safe state (`CopyOnWriteArrayList` / `AtomicInteger`) in `MockWebServer.Dispatcher`.
- Every task must pass targeted `detektMain` and unit tests before committing; final gate must pass `./front/gradlew -p front detektMain jacocoRootVerification lint assembleRelease --no-daemon`.
- All Gradle commands are invoked from `/Users/lozovskyi/study/diploma/dev` as `./front/gradlew -p front ...`.

## Review Focus

1. `EventAlarmReceiver` on API 33+ without `POST_NOTIFICATIONS` permission must not throw `SecurityException` and must not post any notification → pinned in Task 1 (`EventAlarmReceiverTest`).
2. `CurakidFirebaseMessagingService` when `WorkManager.getInstance()` throws `IllegalStateException` (uninitialized) must catch/log it and still post the notification when `isNotificationsEnabled == true` → pinned in Task 1 (`CurakidFirebaseMessagingServiceTest`).
3. `Navigator.goBack()` on a missing top-level stack must throw `IllegalStateException`, and at the root of a non-start tab must switch back to `startRoute` → pinned in Task 2 (`NavigatorAndNavigationStateTest`).
4. `ChatRepositoryImpl.startChatStream()` on HTTP 500 or malformed SSE payload must emit an error state and terminate cleanly without hanging → pinned in Task 4 (`ChatRepositoryIntegrationTest`).
5. `HomeContent`, `ChatContent`, and `DevelopmentContent` must render empty/loading/error states safely without crashing on empty lists and invoke action callbacks accurately → pinned in Tasks 6, 7, and 8.

---

### Task 1: Receivers & FCM Notification Tests (`:core:data`, `:app`)

**Files:**
- Modify (only if Hilt `@AndroidEntryPoint` blocks bare Robolectric `onReceive`/`onMessageReceived`): `front/core/data/src/main/java/com/misterio/core/data/receiver/EventAlarmReceiver.kt`, `front/app/src/main/java/com/misterio/curakid/notification/CurakidFirebaseMessagingService.kt`
- Create: `front/core/data/src/test/java/com/misterio/core/data/receiver/EventAlarmReceiverTest.kt`
- Create: `front/core/data/src/test/java/com/misterio/core/data/receiver/BootCompletedReceiverTest.kt`
- Create: `front/app/src/test/java/com/misterio/curakid/notification/CurakidFirebaseMessagingServiceTest.kt`

**Interfaces:**
- Consumes: `EventAlarmReceiver` (`CHANNEL_ID`, `EXTRA_EVENT_ID`, `EXTRA_EVENT_TITLE`, `EXTRA_EVENT_DESCRIPTION`), `BootCompletedReceiver` & `internal suspend fun rescheduleActiveFutureEvents(eventDao: EventDao, notificationScheduler: EventNotificationScheduler)`, `CurakidFirebaseMessagingService` (`FCM_CHANNEL_ID`, `onRegistered`, `onMessageReceived`).
- Produces: Deterministic Robolectric coverage for `core.data.receiver` and `app.notification`.

- [ ] **Step 1: Inspect `CurakidFirebaseMessagingService.kt` lines 104–167**

Read the remainder of `CurakidFirebaseMessagingService.kt` to verify exact `FCM_CHANNEL_ID`, notification extras, `onDestroy()`, and `POST_NOTIFICATIONS` checks.

- [ ] **Step 2: Write `EventAlarmReceiverTest.kt` (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [34])`)**

Cover:
- `onReceive_notificationsEnabledAndPermissionGranted_postsNotificationWithExtras`: grants `POST_NOTIFICATIONS` via `Shadows.shadowOf(application).grantPermissions(...)`, verifies `ShadowNotificationManager` has 1 notification on `EventAlarmReceiver.CHANNEL_ID` with intent title and description.
- `onReceive_missingTitle_usesDefaultTitleResource`: omits `EXTRA_EVENT_TITLE`, asserts notification title equals `context.getString(R.string.event_default_title)`.
- `onReceive_notificationsDisabled_doesNotPostNotification`: `settingsManager.isNotificationsEnabled` emits `false`, asserts `shadowNotificationManager.allNotifications.isEmpty()`.
- `onReceive_missingPostNotificationsPermissionOnApi34_doesNotPostAndDoesNotThrow`: does not grant `POST_NOTIFICATIONS`, asserts `allNotifications.isEmpty()`.

*Hilt note:* If calling `onReceive` directly triggers Hilt's generated `Hilt_EventAlarmReceiver.onReceive` injection failure on a non-Hilt Robolectric `Application`, extract `internal fun handleAlarmReceive(context: Context, intent: Intent)` or use a small testable `internal` entry method called by `onReceive` (same pattern as `BootCompletedReceiver`'s `rescheduleActiveFutureEvents`), keeping production behavior identical.

- [ ] **Step 3: Write `BootCompletedReceiverTest.kt` (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [34])`)**

Cover:
- `rescheduleActiveFutureEvents_schedulesOnlyFutureEvents`: `eventDao.getAllActiveEvents()` returns one past (`LocalDateTime.now().minusHours(2)`) and one future (`LocalDateTime.now().plusHours(2)`) event; verifies `notificationScheduler.schedule(...)` is called once with only the future event.
- `rescheduleActiveFutureEvents_noFutureEvents_doesNotCallScheduler`: verifies `notificationScheduler.schedule(...)` is never called.
- `rescheduleActiveFutureEvents_nonCancellationError_swallowsWithoutThrowing`: `eventDao.getAllActiveEvents()` throws `IllegalStateException`; completes normally.
- `rescheduleActiveFutureEvents_cancellationException_rethrows`: throws `CancellationException`; asserts it propagates.
- `onReceive_bootCompletedAndPackageReplaced_reschedule; unrelatedAction_ignored`: verifies `ACTION_BOOT_COMPLETED` and `ACTION_MY_PACKAGE_REPLACED` invoke rescheduling while `Intent.ACTION_AIRPLANE_MODE_CHANGED` returns early without calling `eventDao`.

- [ ] **Step 4: Write `CurakidFirebaseMessagingServiceTest.kt` (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [34])`)**

Use `mockkStatic(WorkManager::class)` (and `unmockkStatic(WorkManager::class)` in `@After`) to keep `libs.versions.toml` frozen. Cover:
- `onRegistered_registersTokenAndPersistsToDataStore`: verifies `notificationRepository.registerDeviceToken("fcm-token-1")` and `appDataStore.saveFcmToken("fcm-token-1")`.
- `onMessageReceived_dataSyncPush_triggersSyncAndPostsNoNotification`: `data = mapOf("type" to "DATA_SYNC")`, verifies `syncController.triggerSync()` and 0 posted notifications.
- `onMessageReceived_notificationsDisabled_doesNotPostNotification`: `isNotificationsEnabled` = `false`, verifies 0 posted notifications.
- `onMessageReceived_withEventId_cancelsUniqueWorkAndPostsNotification`: verifies `workManager.cancelUniqueWork("event_notification_evt-42")` and notification posted on `FCM_CHANNEL_ID` with title/body.
- `onMessageReceived_workManagerThrowsIllegalStateException_stillPostsNotification`: `WorkManager.getInstance(any())` throws `IllegalStateException`, asserts notification is still posted cleanly.

- [ ] **Step 5: Run targeted tests and Detekt**

Run:
```bash
./front/gradlew -p front :core:data:detektMain :app:detektMain :core:data:testDebugUnitTest --tests "com.misterio.core.data.receiver.*" :app:testDebugUnitTest --tests "com.misterio.curakid.notification.*" --no-daemon
```
Expected: `BUILD SUCCESSFUL`, all tests green, 0 Detekt issues.

- [ ] **Step 6: Commit**

```bash
git -C front add core/data/ app/
git -C front commit -m "test(receiver,notification): add Robolectric tests for alarm, boot, and FCM service"
```

---

### Task 2: Navigation State & Multi-Stack Routing Tests (`:app`)

**Files:**
- Create: `front/app/src/test/java/com/misterio/curakid/navigation/NavigatorAndNavigationStateTest.kt`

**Interfaces:**
- Consumes: `Navigator(state: NavigationState)`, `NavigationState(startRoute: NavKey, topLevelRoute: MutableState<NavKey>, backStacks: Map<NavKey, NavBackStack<NavKey>>)`, `Route` top-level and detail keys.
- Produces: Unit/Robolectric coverage for `app.navigation`.

- [ ] **Step 1: Inspect `NavigationState.kt` lines 95–120 and `Route` definitions**

Verify exact `getTopLevelRoutesInUse()` return value and concrete `NavKey` routes (e.g., `Route.Home`, `Route.Development`, `Route.Calendar`, `Route.AiReport`, etc.) to construct real `NavBackStack<NavKey>` instances.

- [ ] **Step 2: Write `NavigatorAndNavigationStateTest.kt`**

Cover:
- `navigate_toTopLevelRoute_switchesTopLevelWithoutDuplicatingStack`: navigating from `startRoute` to another top-level tab updates `state.topLevelRoute` and leaves each tab's `NavBackStack` size unchanged.
- `navigate_toDetailRoute_appendsToActiveTopLevelStack`: pushes a detail route onto the currently active tab's stack without touching other tabs.
- `goBack_whenDetailRouteOnTop_popsDetailAndKeepsTopLevelTab`: pops last entry and keeps `state.topLevelRoute` unchanged.
- `goBack_atRootOfNonStartTab_returnsToStartRoute`: when active stack only holds its root top-level key, `goBack()` sets `state.topLevelRoute = state.startRoute`.
- `goBack_missingStackForTopLevelRoute_throwsIllegalStateException`: asserts `IllegalStateException` when `state.backStacks` lacks `state.topLevelRoute`.
- `getTopLevelRoutesInUse_returnsStartOnlyWhenOnStart_andStartPlusCurrentOtherwise`: verifies both cases on `NavigationState`.

- [ ] **Step 3: Run targeted tests and Detekt**

Run:
```bash
./front/gradlew -p front :app:detektMain :app:testDebugUnitTest --tests "com.misterio.curakid.navigation.NavigatorAndNavigationStateTest" --no-daemon
```
Expected: `BUILD SUCCESSFUL`, all tests pass.

- [ ] **Step 4: Commit**

```bash
git -C front add app/src/test/java/com/misterio/curakid/navigation/NavigatorAndNavigationStateTest.kt
git -C front commit -m "test(navigation): add unit tests for Navigator and NavigationState multi-stack routing"
```

---

### Task 3: Room + MockWebServer Integration Tests for Child & Measurement Repositories (`:core:data`)

**Files:**
- Create: `front/core/data/src/test/java/com/misterio/core/data/integration/ChildAndMeasurementIntegrationTest.kt`
- Modify (only if a real contract/persistence bug is uncovered): corresponding `:core:network` / `:core:data` file in a separate fix commit.

**Interfaces:**
- Consumes: In-memory `AppDatabase` (`ChildDao`, `MeasurementDao`, `ChartNormDao`), `ChildRepositoryImpl`, `MeasurementRepositoryImpl`, `ChildApi`, `MeasurementApi`, `NetworkJson`, `MockWebServer`.
- Produces: End-to-end Room + HTTP wire integration tests for `ChildRepositoryImpl` and `MeasurementRepositoryImpl`.

- [ ] **Step 1: Inspect `ChildRepositoryImpl.kt` and `MeasurementRepositoryImpl.kt` wire contracts and DTOs**

Confirm exact HTTP paths/methods, request/response JSON shapes, `SyncManager` staleness behavior, and `SyncStatus` transitions for:
- `ChildRepositoryImpl`: `syncChildren(force)`, `addChild(...)`, `updateChild(...)`, `getSelectedChild()`, `syncPending()`.
- `MeasurementRepositoryImpl`: `syncMeasurementsForChild(childId, force)`, `addMeasurement(...)`, `getMeasurementNorms(...)`, `syncPending()`.

- [ ] **Step 2: Write `ChildAndMeasurementIntegrationTest.kt` (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [34])`)**

Mirror `OfflineSyncIntegrationTest` setup (in-memory Room + `MockWebServer` + real Retrofit `NetworkJson` converter + thread-safe `CopyOnWriteArrayList`/`AtomicInteger` dispatcher). Cover:
- `syncChildren_persistsServerChildrenIntoRoomAndSelectsFirstIfNoneSelected`: verifies `GET` path, Room `childDao.getAllChildren().first()`, and `getSelectedChild()`.
- `addChild_offlineThenSyncPending_postsToServerAndMarksSynced`: queues 503/network failure on `addChild`, verifies local `PENDING_CREATE` row in Room, then returns 200 on `syncPending()` and asserts `POST` request body + `SYNCED` state in Room.
- `updateChild_sendsPutAndPersistsUpdatedFieldsInRoom`: verifies `PUT` wire contract and Room update.
- `syncMeasurementsForChild_persistsMeasurementsIntoRoom`: verifies `GET` path with `childId` and `measurementDao` contents.
- `addMeasurement_offlineThenSyncPending_postsAndSyncsInRoom`: verifies offline persistence + `syncPending()` upload and `SYNCED` transition.
- `getMeasurementNorms_cachesNormsInChartNormDaoAndFallsBackOnError`: verifies `GET` norms response is persisted in `ChartNormDao` and returned from cache when a subsequent server call fails with 500.

- [ ] **Step 3: Run targeted tests and Detekt**

Run:
```bash
./front/gradlew -p front :core:data:detektMain :core:data:testDebugUnitTest --tests "com.misterio.core.data.integration.ChildAndMeasurementIntegrationTest" --no-daemon
```
Expected: `BUILD SUCCESSFUL`, all tests pass.

- [ ] **Step 4: Commit**

```bash
git -C front add core/data/src/test/java/com/misterio/core/data/integration/ChildAndMeasurementIntegrationTest.kt
git -C front commit -m "test(data): add Room and MockWebServer integration tests for Child and Measurement repositories"
```

---

### Task 4: Room + MockWebServer Integration Tests for Chat Repository & SSE (`:core:data`)

**Files:**
- Create: `front/core/data/src/test/java/com/misterio/core/data/integration/ChatRepositoryIntegrationTest.kt`

**Interfaces:**
- Consumes: In-memory `AppDatabase` (`ChatDao`), `ChatRepositoryImpl`, `ChatApi`, real `OkHttpClient` + `EventSources.createFactory(okHttpClient)`, `MockWebServer`, `NetworkJson`.
- Produces: End-to-end Room + HTTP + SSE integration tests for `ChatRepositoryImpl`.

- [ ] **Step 1: Inspect `ChatRepositoryImpl.kt` lines 1–180**

Verify exact SSE endpoint URL construction, request headers/body, SSE event names (`data:`, `event:`), `ChatStreamEvent` sealed hierarchy, and `ChatDao` persistence.

- [ ] **Step 2: Write `ChatRepositoryIntegrationTest.kt` (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [34])`)**

Cover:
- `syncChatHistory_fetchesFromServerAndPersistsOrderedMessagesInRoom`: verifies `GET` path with `childId` and `chatRepository.getChatMessages(childId).first()` order/content.
- `saveMessage_persistsToChatDaoAndEmitsViaFlow`: saves a `ChatMessage` and asserts `getChatMessages(childId).first()` contains it.
- `startChatStream_streamsSseChunksAndCompletes`: enqueues `MockResponse` with `Content-Type: text/event-stream` and multiple SSE `data:` events matching `ChatRepositoryImpl`'s parser; collects flow via Turbine/list and asserts streamed chunks + completion event.
- `startChatStream_http500_emitsErrorAndTerminates`: enqueues `MockResponse().setResponseCode(500)` and asserts error event is emitted and flow completes without hanging.
- `startChatStream_malformedSseJson_handlesGracefullyWithoutCrashing`: enqueues malformed `data: {broken` event followed by valid/close and asserts graceful handling per `ChatRepositoryImpl` contract.

- [ ] **Step 3: Run targeted tests and Detekt**

Run:
```bash
./front/gradlew -p front :core:data:detektMain :core:data:testDebugUnitTest --tests "com.misterio.core.data.integration.ChatRepositoryIntegrationTest" --no-daemon
```
Expected: `BUILD SUCCESSFUL`, all tests pass.

- [ ] **Step 4: Commit**

```bash
git -C front add core/data/src/test/java/com/misterio/core/data/integration/ChatRepositoryIntegrationTest.kt
git -C front commit -m "test(data): add Room and MockWebServer SSE integration tests for ChatRepositoryImpl"
```

---

### Task 5: `:core:ui` Robolectric Compose UI Component Tests

**Files:**
- Modify: `front/core/ui/build.gradle.kts`
- Create: `front/core/ui/src/test/java/com/misterio/core/ui/components/CoreUiComponentsTest.kt`

**Interfaces:**
- Consumes: `CuraKidTheme`, `CuraKidButton`, `CuraKidTextField`, `CuraKidAlertDialog`, `EventListItem`, `MilestoneItem`, `AiReportCard`, `ScreenHeader`.
- Produces: Robolectric Compose UI test harness in `:core:ui` and behavioral tests for shared components.

- [ ] **Step 1: Enable Robolectric Compose UI testing in `front/core/ui/build.gradle.kts`**

Add `testOptions { unitTests.isReturnDefaultValues = true; unitTests.isIncludeAndroidResources = true; unitTests.all { it.jvmArgs("-XX:+EnableDynamicAgentLoading") } }` and existing catalog test deps (`libs.robolectric`, `libs.androidx.test.core`, `platform(libs.androidx.compose.bom)`, `libs.androidx.compose.ui.test.junit4`, `debugImplementation(libs.androidx.compose.ui.test.manifest)`), matching `front/feature/sign-up/build.gradle.kts`.

- [ ] **Step 2: Inspect the 7 target components' signatures**

Read `CuraKidButton.kt`, `CuraKidTextField.kt`, `CuraKidAlertDialog.kt`, `EventListItem.kt`, `MilestoneItem.kt`, `AiReportCard.kt`, `ScreenHeader.kt` to match exact parameters and labels.

- [ ] **Step 3: Write `CoreUiComponentsTest.kt` (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [34])`)**

Cover (wrapping each in `CuraKidTheme`):
- `curaKidButton_enabledTriggersClick_disabledAndLoadingBlockClick`: asserts `onClick` fires when enabled, does not fire when `enabled = false` or loading.
- `curaKidTextField_displaysLabelErrorAndPropagatesInput`: types text with `performTextInput`, asserts `onValueChange` and error message rendering.
- `curaKidAlertDialog_confirmAndDismissInvokeCallbacks`: clicks confirm and dismiss buttons, asserts both callbacks.
- `eventListItem_displaysTitleAndInvokesClick`: renders an `Event`, asserts title/subtitle and click callback.
- `milestoneItem_displaysTitleAndTogglesCompletion`: renders checked/unchecked states and asserts toggle callback.
- `aiReportCard_displaysSummaryAndInvokesClick`: renders report card content and asserts click callback.
- `screenHeader_displaysTitleAndBackNavigationCallback`: renders header with back button and asserts `onBackClick` fires.

- [ ] **Step 4: Run targeted tests and Detekt**

Run:
```bash
./front/gradlew -p front :core:ui:detektMain :core:ui:testDebugUnitTest --tests "com.misterio.core.ui.components.CoreUiComponentsTest" --no-daemon
```
Expected: `BUILD SUCCESSFUL`, all tests pass.

- [ ] **Step 5: Commit**

```bash
git -C front add core/ui/build.gradle.kts core/ui/src/test/java/com/misterio/core/ui/components/CoreUiComponentsTest.kt
git -C front commit -m "test(ui): enable Robolectric Compose tests and cover shared core UI components"
```

---

### Task 6: `:feature:home` Robolectric Compose UI Tests

**Files:**
- Modify: `front/feature/home/build.gradle.kts`
- Create: `front/feature/home/src/test/java/com/misterio/curakid/feature/home/HomeFeatureUiTest.kt`

**Interfaces:**
- Consumes: `HomeContent`, `AiReportContent`, `UpcomingEventsContent`, `VaccinationDetailContent` and their UI state models in `:feature:home`.
- Produces: Robolectric Compose UI test harness in `:feature:home` and behavioral UI tests for all 4 home screens.

- [ ] **Step 1: Enable Robolectric Compose UI testing in `front/feature/home/build.gradle.kts`**

Add `unitTests.isIncludeAndroidResources = true` and the same catalog Compose UI test deps as Task 5.

- [ ] **Step 2: Inspect `HomeContent`, `AiReportContent`, `UpcomingEventsContent`, `VaccinationDetailContent` signatures**

Read the exact parameter lists and state classes in `HomeScreen.kt`, `AiReportScreen.kt`, `UpcomingEventsScreen.kt`, and `VaccinationDetailScreen.kt`.

- [ ] **Step 3: Write `HomeFeatureUiTest.kt` (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [34])`)**

Cover:
- `homeContent_populatedState_rendersChildNameCardsAndCallbacks`: verifies child name, AI report / upcoming events / vaccine sections render and action clicks invoke callbacks.
- `homeContent_emptyOrNoChildState_rendersGracefullyWithoutCrashing`: verifies empty/no-child state and add-child action callback.
- `aiReportContent_loadingErrorAndSuccessStates`: verifies loading state, error state with retry callback, and success state rendering report text/recommendations.
- `upcomingEventsContent_emptyAndPopulatedLists`: verifies empty placeholder vs. populated event rows and item click / back callbacks.
- `vaccinationDetailContent_rendersDetailsAndInvokesActions`: verifies vaccine title/description/schedule display and action callbacks.

- [ ] **Step 4: Run targeted tests and Detekt**

Run:
```bash
./front/gradlew -p front :feature:home:detektMain :feature:home:testDebugUnitTest --tests "com.misterio.curakid.feature.home.HomeFeatureUiTest" --no-daemon
```
Expected: `BUILD SUCCESSFUL`, all tests pass.

- [ ] **Step 5: Commit**

```bash
git -C front add feature/home/build.gradle.kts feature/home/src/test/java/com/misterio/curakid/feature/home/HomeFeatureUiTest.kt
git -C front commit -m "test(home): add Robolectric Compose UI tests for Home, AiReport, UpcomingEvents, and Vaccination screens"
```

---

### Task 7: `:feature:chat` Robolectric Compose UI Tests

**Files:**
- Modify: `front/feature/chat/build.gradle.kts`
- Create: `front/feature/chat/src/test/java/com/misterio/curakid/feature/chat/ChatContentUiTest.kt`

**Interfaces:**
- Consumes: `ChatContent` and `ChatUiState` in `front/feature/chat/src/main/java/com/misterio/curakid/feature/chat/ChatScreen.kt`.
- Produces: Robolectric Compose UI test harness in `:feature:chat` and behavioral UI tests for `ChatContent`.

- [ ] **Step 1: Enable Robolectric Compose UI testing in `front/feature/chat/build.gradle.kts`**

Add `unitTests.isIncludeAndroidResources = true` and the same catalog Compose UI test deps as Task 5.

- [ ] **Step 2: Inspect `ChatContent` signature and states in `ChatScreen.kt`**

Verify exact parameters, empty-state prompts/suggestions, streaming indicator, send button enablement, and error display.

- [ ] **Step 3: Write `ChatContentUiTest.kt` (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [34])`)**

Cover:
- `chatContent_emptyHistory_showsWelcomeOrSuggestionsAndClickTriggersSend`: verifies empty state renders and clicking a suggestion (if present) invokes the callback.
- `chatContent_populatedMessages_rendersUserAndAssistantBubbles`: renders both user and assistant messages and asserts their texts are displayed.
- `chatContent_inputAndSend_invokesSendCallback`: enters text in input field, clicks send, asserts callback invoked with entered text.
- `chatContent_streamingOrLoading_blocksDuplicateSend`: verifies send action is disabled / blocked while streaming/loading.
- `chatContent_errorState_displaysErrorFeedback`: verifies error message/banner renders when state contains an error.

- [ ] **Step 4: Run targeted tests and Detekt**

Run:
```bash
./front/gradlew -p front :feature:chat:detektMain :feature:chat:testDebugUnitTest --tests "com.misterio.curakid.feature.chat.ChatContentUiTest" --no-daemon
```
Expected: `BUILD SUCCESSFUL`, all tests pass.

- [ ] **Step 5: Commit**

```bash
git -C front add feature/chat/build.gradle.kts feature/chat/src/test/java/com/misterio/curakid/feature/chat/ChatContentUiTest.kt
git -C front commit -m "test(chat): add Robolectric Compose UI tests for ChatContent"
```

---

### Task 8: `:feature:development` Robolectric Compose UI Tests & JaCoCo Gate Verification

**Files:**
- Modify: `front/feature/development/build.gradle.kts`
- Modify: `front/feature/development/src/main/java/com/misterio/curakid/feature/development/DevelopmentScreen.kt` (`private fun DevelopmentContent` → `internal fun DevelopmentContent`)
- Modify: `front/feature/development/src/main/java/com/misterio/curakid/feature/development/ChildDetailsScreen.kt` (`private fun ScreenContent` → `internal fun ScreenContent`)
- Create: `front/feature/development/src/test/java/com/misterio/curakid/feature/development/DevelopmentFeatureUiTest.kt`
- Modify: `front/build.gradle.kts` (raise `jacocoRootVerification` minimum from `0.32` to measured floor `>= 0.44` minus ~1–2% headroom)

**Interfaces:**
- Consumes: `internal fun DevelopmentContent(...)`, `internal fun ScreenContent(...)`, `TransitionReadinessContent(...)`.
- Produces: Robolectric Compose UI tests for `:feature:development`, raised JaCoCo coverage gate, and green full CI pipeline.

- [ ] **Step 1: Enable Robolectric Compose UI testing in `front/feature/development/build.gradle.kts` and open `DevelopmentContent` / `ScreenContent` to `internal`**

Keep all public signatures untouched; change only `private fun DevelopmentContent` → `internal fun DevelopmentContent` and `private fun ScreenContent` → `internal fun ScreenContent`.

- [ ] **Step 2: Write `DevelopmentFeatureUiTest.kt` (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [34])`)**

Cover:
- `developmentContent_loadingAndErrorStates_renderAndRetry`: verifies loading indicator and error retry callback.
- `developmentContent_populatedMilestones_rendersCategoriesAndTogglesMilestone`: renders life period + milestones, verifies category/milestone text and toggle callback.
- `childDetailsScreenContent_rendersMeasurementsAndAddCallback`: renders latest measurements (weight/height/head circumference) and asserts add/edit measurement action callback.
- `transitionReadinessContent_displaysReadinessAndInvokesConfirmDismiss`: verifies readiness text and confirm/dismiss callbacks.

- [ ] **Step 3: Run targeted tests and Detekt for `:feature:development`**

Run:
```bash
./front/gradlew -p front :feature:development:detektMain :feature:development:testDebugUnitTest --tests "com.misterio.curakid.feature.development.DevelopmentFeatureUiTest" --no-daemon
```
Expected: `BUILD SUCCESSFUL`, all tests pass.

- [ ] **Step 4: Commit `:feature:development` UI tests**

```bash
git -C front add feature/development/
git -C front commit -m "test(development): add Robolectric Compose UI tests for Development, ChildDetails, and TransitionReadiness"
```

- [ ] **Step 5: Run full CI gate and measure new JaCoCo coverage**

Run:
```bash
./front/gradlew -p front detektMain jacocoRootVerification lint assembleRelease --no-daemon
```
Inspect `front/build/reports/jacoco/jacocoRootReport/jacocoRootReport.xml` to record the exact new consolidated instruction coverage and per-package gains.

- [ ] **Step 6: Raise `jacocoRootVerification` threshold in `front/build.gradle.kts` and re-verify**

Update `minimum = "0.32".toBigDecimal()` to the achieved floor with ~1–2% headroom (target `>= 0.44`), then run:
```bash
./front/gradlew -p front jacocoRootVerification --no-daemon
```
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 7: Commit JaCoCo threshold update**

```bash
git -C front add build.gradle.kts
git -C front commit -m "chore(jacoco): raise consolidated coverage threshold after Stage 12 tests"
```
