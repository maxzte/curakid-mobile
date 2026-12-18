# Stage 6: Architecture, `DevelopmentViewModel` Decomposition, `CoroutineDispatcher` Injection & Compose Stability Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Decompose the 600-line `DevelopmentViewModel` into a pure `DevelopmentStateReducer` and two feature coordinators, replace hardcoded `Dispatchers.IO`/`Dispatchers.Default` with Hilt-injected dispatchers from `:core:common`, and annotate missing Compose UI state/model classes with `@Immutable`.

**Architecture:** Place `@IoDispatcher`, `@DefaultDispatcher`, `@MainDispatcher` qualifiers and `DispatchersModule` in `:core:common` (which already includes Hilt) so all modules can inject dispatchers without new module dependencies. In `:feature:development`, extract pure state transitions into `DevelopmentStateReducer` and side-effect orchestration into `DevelopmentSyncCoordinator` and `PeriodCompletionCoordinator`, keeping `DevelopmentViewModel`'s public API unchanged.

**Tech Stack:** Kotlin 2.4.21, Jetpack Compose, Hilt, Coroutines/Flow, Detekt 2.0, JUnit 4, MockK, Turbine, Coroutines Test, JaCoCo.

**Spec:** `docs/superpowers/specs/2026-12-18-stage6-architecture-coroutines-design.md`

## Global Constraints

- No new cross-module dependencies (all modules already depend on `:core:common`).
- Keep `DevelopmentViewModel`'s public API (`uiState`, `selectedChild`, and all action methods used by `DevelopmentScreen`) unchanged.
- Do not change visible UI behavior, auto-save debounce (1000ms), or polling intervals.
- Keep `config/detekt/detekt.yml` green with 0 warnings and no `@Suppress` workarounds.
- Final verification must keep `./gradlew detekt detektMain testDebugUnitTest jacocoRootVerification assembleDebug` green.

## Review Focus

- `CurakidFirebaseMessagingService` lifecycle: `ioDispatcher` is Hilt field-injected in `super.onCreate()`, so `serviceScope` MUST be initialized lazily (`by lazy`) and `onDestroy()` must guard against cancelling an uninitialized lazy scope (or initialize safely) to avoid `UninitializedPropertyAccessException`. (Pinned in Task 2)
- `DevelopmentStateReducer.applyAnswerSelection`: selecting the same `optionId` as `existingAnswer?.option?.id` must be a no-op; selecting `existingAnswer?.originalOptionId` must update UI answers without adding to `pendingAnswers` or triggering auto-save; selecting a new option must add to `pendingAnswers` and trigger auto-save. (Pinned in Task 3)
- `DevelopmentViewModel.completePeriod`: client-side min-answers guard, server readiness re-check, flushing pending drafts before calling `completeLifePeriodUseCase`, and report polling must preserve exact state transitions (`isLoading`, `showEarlyTransitionDialog`, `isCompleted`, `isPollingReport`, `error`). (Pinned in Task 4)
- `ChildDetailsViewModel.computeChartData`: moving `withContext(defaultDispatcher)` from `ChildDetailsScreen` to `ChildDetailsViewModel` must preserve cancellation when `DisposableEffect` cancels `chartJob` on rapid chart-type switching. (Pinned in Task 2)
- `BootCompletedReceiver` / `EventAlarmReceiver`: `@Inject @IoDispatcher lateinit var ioDispatcher: CoroutineDispatcher` must work cleanly with Hilt `@AndroidEntryPoint` field injection in `onReceive`. (Pinned in Task 2)

---

### Task 1: Add Hilt `CoroutineDispatcher` qualifiers and `DispatchersModule` in `:core:common`

**Files:**
- Create: `core/common/src/main/java/com/misterio/curakid/core/common/di/DispatchersModule.kt`
- Create: `core/common/src/test/java/com/misterio/curakid/core/common/di/DispatchersModuleTest.kt`

**Interfaces:**
- Consumes: `kotlinx.coroutines.Dispatchers`, Dagger/Hilt `@Module`, `@InstallIn(SingletonComponent::class)`, `@Provides`, `@Qualifier`
- Produces:
  - `@Qualifier @Retention(AnnotationRetention.BINARY) annotation class IoDispatcher`
  - `@Qualifier @Retention(AnnotationRetention.BINARY) annotation class DefaultDispatcher`
  - `@Qualifier @Retention(AnnotationRetention.BINARY) annotation class MainDispatcher`
  - `object DispatchersModule` providing `provideIoDispatcher(): CoroutineDispatcher`, `provideDefaultDispatcher(): CoroutineDispatcher`, `provideMainDispatcher(): CoroutineDispatcher`

- [ ] **Step 1: Write the failing unit test**

Create `core/common/src/test/java/com/misterio/curakid/core/common/di/DispatchersModuleTest.kt` asserting:
- `DispatchersModule.provideIoDispatcher() === Dispatchers.IO`
- `DispatchersModule.provideDefaultDispatcher() === Dispatchers.Default`
- `DispatchersModule.provideMainDispatcher() === Dispatchers.Main`

- [ ] **Step 2: Run test to verify it fails**

Run: `cd /Users/lozovskyi/study/diploma/dev/front && ./gradlew :core:common:testDebugUnitTest --tests "com.misterio.curakid.core.common.di.DispatchersModuleTest" --offline`
Expected: FAIL with unresolved reference `DispatchersModule`.

- [ ] **Step 3: Implement `DispatchersModule.kt`**

Create `core/common/src/main/java/com/misterio/curakid/core/common/di/DispatchersModule.kt` with the three qualifiers and `DispatchersModule`.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd /Users/lozovskyi/study/diploma/dev/front && ./gradlew :core:common:testDebugUnitTest --tests "com.misterio.curakid.core.common.di.DispatchersModuleTest" --offline`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git -C /Users/lozovskyi/study/diploma/dev/front add core/common/src/main/java/com/misterio/curakid/core/common/di/DispatchersModule.kt core/common/src/test/java/com/misterio/curakid/core/common/di/DispatchersModuleTest.kt
git -C /Users/lozovskyi/study/diploma/dev/front commit -m "feat(common): add Hilt CoroutineDispatcher qualifiers and DispatchersModule"
```

---

### Task 2: Inject `CoroutineDispatcher` across `:app`, `:core:data`, `:feature:chat`, and `:feature:development`

**Files:**
- Modify: `app/src/main/java/com/misterio/curakid/di/AppModule.kt`
- Modify: `app/src/main/java/com/misterio/curakid/notification/CurakidFirebaseMessagingService.kt`
- Modify: `core/data/src/main/java/com/misterio/core/data/repository/AiRepositoryImpl.kt`
- Modify: `core/data/src/main/java/com/misterio/core/data/repository/LegalDocumentRepositoryImpl.kt`
- Modify: `core/data/src/main/java/com/misterio/core/data/repository/AuthRepositoryImpl.kt`
- Modify: `core/data/src/main/java/com/misterio/core/data/receiver/EventAlarmReceiver.kt`
- Modify: `core/data/src/main/java/com/misterio/core/data/receiver/BootCompletedReceiver.kt`
- Modify: `feature/chat/src/main/java/com/misterio/curakid/feature/chat/ChatViewModel.kt`
- Modify: `feature/development/src/main/java/com/misterio/curakid/feature/development/ChildDetailsViewModel.kt`
- Modify: `feature/development/src/main/java/com/misterio/curakid/feature/development/ChildDetailsScreen.kt`
- Modify (as needed for constructor params): `core/data/src/test/...`, `feature/chat/src/test/...`, `feature/development/src/test/.../ChildDetailsViewModelTest.kt`

**Interfaces:**
- Consumes: `@IoDispatcher`, `@DefaultDispatcher` from Task 1
- Produces:
  - `ChildDetailsViewModel.computeChartData(child: Child, chartData: List<Measurement>, norms: List<ChartNormPoint>, chartType: GrowthChartType, autoPeriodLabel: String, lifePeriods: List<String>): ChartComputationResult`

- [ ] **Step 1: Inject dispatchers in `:app` and `:core:data`**

- `AppModule.kt`: `provideApplicationScope(@DefaultDispatcher defaultDispatcher: CoroutineDispatcher): CoroutineScope = CoroutineScope(SupervisorJob() + defaultDispatcher)`.
- `CurakidFirebaseMessagingService.kt`: `@Inject @IoDispatcher lateinit var ioDispatcher: CoroutineDispatcher`, lazy `serviceScope` with `isInitialized` check in `onDestroy()` (e.g. `private val serviceScopeLazy = lazy { CoroutineScope(SupervisorJob() + ioDispatcher) }` and `if (serviceScopeLazy.isInitialized()) serviceScopeLazy.value.cancel()`).
- `AiRepositoryImpl`, `LegalDocumentRepositoryImpl`, `AuthRepositoryImpl`: add `@IoDispatcher private val ioDispatcher: CoroutineDispatcher` to `@Inject constructor` (or default parameter `= Dispatchers.IO`? No — inject cleanly via `@IoDispatcher` and pass `testDispatcher` / `UnconfinedTestDispatcher()` in their unit tests so zero hardcoded `Dispatchers.IO` remain in `src/main`!).
- `EventAlarmReceiver`, `BootCompletedReceiver`: `@Inject @IoDispatcher lateinit var ioDispatcher: CoroutineDispatcher` and use `CoroutineScope(ioDispatcher).launch`.

- [ ] **Step 2: Inject `@DefaultDispatcher` in `ChatViewModel` and `ChildDetailsViewModel`**

- `ChatViewModel.kt`: collapse the two constructors into one `@Inject constructor(private val chatRepository: ChatRepository, private val getChildUseCase: GetChildUseCase, @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher)`.
- `ChildDetailsViewModel.kt`: inject `@DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher` and add `suspend fun computeChartData(...) = withContext(defaultDispatcher) { GrowthChartCalculator.computeChartData(...) }`.
- `ChildDetailsScreen.kt`: replace `withContext(Dispatchers.Default) { GrowthChartCalculator.computeChartData(...) }` with `viewModel.computeChartData(...)` and remove unused `Dispatchers` / `withContext` imports.
- Add a unit test in `ChildDetailsViewModelTest.kt` verifying `computeChartData(...)` delegates to `GrowthChartCalculator` on the injected dispatcher.

- [ ] **Step 3: Update affected unit tests and verify zero hardcoded `Dispatchers.IO`/`Default` in `src/main` outside `DispatchersModule.kt`**

Run:
1. `grep -rn "Dispatchers\." /Users/lozovskyi/study/diploma/dev/front/app /Users/lozovskyi/study/diploma/dev/front/core /Users/lozovskyi/study/diploma/dev/front/feature --include="*.kt" | grep -v "/test/"`
   Expected: only `DispatchersModule.kt`.
2. `cd /Users/lozovskyi/study/diploma/dev/front && ./gradlew :app:testDebugUnitTest :core:data:testDebugUnitTest :feature:chat:testDebugUnitTest :feature:development:testDebugUnitTest --offline`
   Expected: PASS.

- [ ] **Step 4: Commit**

```bash
git -C /Users/lozovskyi/study/diploma/dev/front add app core feature
git -C /Users/lozovskyi/study/diploma/dev/front commit -m "refactor(coroutines): inject CoroutineDispatcher via Hilt across modules"
```

---

### Task 3: Extract `DevelopmentStateReducer` with synchronous unit tests

**Files:**
- Create: `feature/development/src/main/java/com/misterio/curakid/feature/development/DevelopmentStateReducer.kt`
- Create: `feature/development/src/test/java/com/misterio/curakid/feature/development/DevelopmentStateReducerTest.kt`

**Interfaces:**
- Consumes: `DevelopmentUiState`, `AnswerUI`, `MilestoneSummary`, `PeriodReadinessCalculator`, domain models (`Child`, `LifePeriod`, `ChildAssessment`, `LifePeriodAiReport`, `Measurement`, `Answer`)
- Produces:
  - `internal data class DevelopmentDataSnapshot(val periods: List<LifePeriod>, val assessments: List<ChildAssessment>, val reports: List<LifePeriodAiReport>, val measurements: List<Measurement>, val child: Child)`
  - `internal data class AnswerSelectionResult(val state: DevelopmentUiState, val shouldTriggerAutoSave: Boolean)`
  - `internal object DevelopmentStateReducer` with pure methods:
    - `applySnapshot(state: DevelopmentUiState, snapshot: DevelopmentDataSnapshot): DevelopmentUiState`
    - `applyPeriodSelection(state: DevelopmentUiState, period: LifePeriod, childAgeInMonths: Int): DevelopmentUiState`
    - `applyAnswerSelection(state: DevelopmentUiState, questionId: UUID, optionId: UUID): AnswerSelectionResult?` (returns `null` when no-op or missing period/question/option)
    - `applyAnswerCleared(state: DevelopmentUiState, questionId: UUID): DevelopmentUiState`
    - `calculateRequirementMet(answers: List<AnswerUI>, pendingAnswers: Map<UUID, Answer>, period: LifePeriod?): Pair<Int, Boolean>`

- [ ] **Step 1: Write failing unit tests in `DevelopmentStateReducerTest.kt`**

Cover:
1. `applySnapshot` resolves `currentPeriod` by child's `ageInMonths` when none selected, and preserves selected period by ID when already set.
2. `applySnapshot` merges DB answers with `pendingAnswers` (pending overrides existing DB answer and adds unsaved answers).
3. `applySnapshot` sets `showAgeTransitionPrompt = true` only when `ageInMonths > period.maxMonths` and `ageInMonths <= period.maxMonths + 1` and `currentAiReport == null` and `!isCompleted`.
4. `applyAnswerSelection`: returns `null` when selecting same `optionId`; updates answers without adding to `pendingAnswers` and sets `shouldTriggerAutoSave = false` when reverting to `originalOptionId`; updates `pendingAnswers` and sets `shouldTriggerAutoSave = true` for a new option.
5. `applyAnswerCleared`: clears `option` to `null`, sets `showSummary = false`, and recalculates `summary` & `remainingQuestions`.

- [ ] **Step 2: Run test to verify it fails**

Run: `cd /Users/lozovskyi/study/diploma/dev/front && ./gradlew :feature:development:testDebugUnitTest --tests "com.misterio.curakid.feature.development.DevelopmentStateReducerTest" --offline`
Expected: FAIL with unresolved reference `DevelopmentStateReducer`.

- [ ] **Step 3: Implement `DevelopmentStateReducer.kt`**

Move the exact pure state-computation logic from `DevelopmentViewModel.kt` into `DevelopmentStateReducer.kt`.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd /Users/lozovskyi/study/diploma/dev/front && ./gradlew :feature:development:testDebugUnitTest --tests "com.misterio.curakid.feature.development.DevelopmentStateReducerTest" --offline`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git -C /Users/lozovskyi/study/diploma/dev/front add feature/development/src/main/java/com/misterio/curakid/feature/development/DevelopmentStateReducer.kt feature/development/src/test/java/com/misterio/curakid/feature/development/DevelopmentStateReducerTest.kt
git -C /Users/lozovskyi/study/diploma/dev/front commit -m "refactor(development): extract pure DevelopmentStateReducer with unit tests"
```

---

### Task 4: Extract `DevelopmentSyncCoordinator` & `PeriodCompletionCoordinator` and slim down `DevelopmentViewModel`

**Files:**
- Create: `feature/development/src/main/java/com/misterio/curakid/feature/development/DevelopmentSyncCoordinator.kt`
- Create: `feature/development/src/main/java/com/misterio/curakid/feature/development/PeriodCompletionCoordinator.kt`
- Modify: `feature/development/src/main/java/com/misterio/curakid/feature/development/DevelopmentViewModel.kt`
- Modify: `feature/development/src/test/java/com/misterio/curakid/feature/development/DevelopmentViewModelTest.kt`

**Interfaces:**
- Consumes: `DevelopmentStateReducer`, `DevelopmentDataSnapshot`, `AnswerSelectionResult` from Task 3
- Produces:
  - `class DevelopmentSyncCoordinator @Inject constructor(...)` with `observeSnapshot(child: Child): Flow<DevelopmentDataSnapshot>`, `syncChildData(scope: CoroutineScope, childId: UUID)`, `refresh(childId: UUID?): DomainError?`
  - `class PeriodCompletionCoordinator @Inject constructor(...)` with `saveDraft(...)`, `fetchReadiness(...)`, `completePeriod(...)`, `pollReport(reportId: UUID, childId: UUID): Flow<Result<Boolean>>`
  - `DevelopmentViewModel @Inject constructor(getChildUseCase: GetChildUseCase, private val syncCoordinator: DevelopmentSyncCoordinator, private val completionCoordinator: PeriodCompletionCoordinator)`

- [ ] **Step 1: Implement `DevelopmentSyncCoordinator.kt` and `PeriodCompletionCoordinator.kt`**

Move the sync/combine orchestration into `DevelopmentSyncCoordinator` and draft-save / readiness / complete / report-poll orchestration into `PeriodCompletionCoordinator`.

- [ ] **Step 2: Refactor `DevelopmentViewModel.kt` to delegate to the reducer and coordinators**

Keep all public properties and methods of `DevelopmentViewModel` identical (`uiState`, `selectedChild`, `selectPeriod`, `onAnswerChange`, `onToggleSummary`, `onAnswerSelected`, `onAnswerCleared`, `completePeriod`, `dismissEarlyTransitionDialog`, `dismissAgeTransitionPrompt`, `refresh`). Remove the duplicated `_uiState.update` block in `completePeriod` (lines 481–487).

- [ ] **Step 3: Update `DevelopmentViewModelTest.kt` to construct the coordinators with the existing mocked use cases and run tests**

Run: `cd /Users/lozovskyi/study/diploma/dev/front && ./gradlew :feature:development:testDebugUnitTest --offline`
Expected: PASS (all existing `DevelopmentViewModelTest` and new `DevelopmentStateReducerTest` green).

- [ ] **Step 4: Commit**

```bash
git -C /Users/lozovskyi/study/diploma/dev/front add feature/development/src/main/java/com/misterio/curakid/feature/development/DevelopmentSyncCoordinator.kt feature/development/src/main/java/com/misterio/curakid/feature/development/PeriodCompletionCoordinator.kt feature/development/src/main/java/com/misterio/curakid/feature/development/DevelopmentViewModel.kt feature/development/src/test/java/com/misterio/curakid/feature/development/DevelopmentViewModelTest.kt
git -C /Users/lozovskyi/study/diploma/dev/front commit -m "refactor(development): decompose DevelopmentViewModel with sync and completion coordinators"
```

---

### Task 5: Audit and add `@Immutable` annotations to Compose UI states & models, then run full verification

**Files:**
- Modify: `feature/profile/src/main/java/com/misterio/curakid/feature/profile/PasscodeViewModel.kt` (`PasscodeUiState`)
- Modify: `feature/profile/src/main/java/com/misterio/curakid/feature/profile/AddChildFormState.kt` (`AddChildFormState`)
- Modify: `feature/calendar/src/main/java/com/misterio/curakid/feature/calendar/CalendarModels.kt` (`EventFormState`)
- Modify: `feature/development/src/main/java/com/misterio/curakid/feature/development/DevelopmentViewModel.kt` (`AnswerUI`)
- Modify: `feature/development/src/main/java/com/misterio/curakid/feature/development/MilestoneModels.kt` (`MilestoneSummary` / any UI data classes)
- Modify: `core/ui/src/main/java/com/misterio/core/ui/util/UiText.kt` (`UiText`)

**Interfaces:**
- Consumes: `androidx.compose.runtime.Immutable`
- Produces: `@Immutable`-annotated UI state and UI model classes across `feature/*` and `core/ui`

- [ ] **Step 1: Add `@Immutable` annotations to unannotated UI state/model classes**

Inspect each target file (and verify `ChatMessageUiModel` already has `@Immutable`), add `@Immutable` to `PasscodeUiState`, `AddChildFormState`, `EventFormState`, `AnswerUI`, `MilestoneSummary`, and `UiText` (if all fields are immutable `val`s).

- [ ] **Step 2: Run full Stage 6 verification suite**

Run: `cd /Users/lozovskyi/study/diploma/dev/front && ./gradlew detekt detektMain testDebugUnitTest jacocoRootVerification assembleDebug --offline`
Expected: `BUILD SUCCESSFUL` with 0 Detekt warnings, all unit tests passing, JaCoCo passing, and debug APK assembled.

- [ ] **Step 3: Commit**

```bash
git -C /Users/lozovskyi/study/diploma/dev/front add core feature
git -C /Users/lozovskyi/study/diploma/dev/front commit -m "perf(ui): annotate Compose UI state and model classes with @Immutable"
```
