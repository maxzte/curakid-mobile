# Stage 3: Тестове покриття Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Покрити юніт-тестами 5 критичних репозиторіїв у `core:data`, розширити тести синку й BMI, полагодити опівнічний баг у `CalendarViewModel`, та додати базові Compose UI-тести в `app/src/androidTest`.

**Architecture:** Тести репозиторіїв у `core:data` використовують JUnit 4 + MockK + `kotlinx.coroutines.test` (без нових залежностей), перевіряючи реальну логіку офлайн-синхронізації, маппінгу помилок, кешування та SSE-подій. У `app/src/androidTest` використовуються вже підключені `compose-ui-test-junit4` і `compose-ui-test-manifest`.

**Tech Stack:** Kotlin 2.3, JUnit 4, MockK, `kotlinx-coroutines-test`, Turbine, OkHttp SSE, Jetpack Compose UI Test.

**Spec:** [2026-12-17-stage3-test-coverage-design.md](file:///Users/lozovskyi/study/diploma/dev/front/docs/superpowers/specs/2026-12-17-stage3-test-coverage-design.md)

## Global Constraints

- Не додавати нових Gradle-залежностей (Robolectric тощо).
- Усі тести мають перевіряти реальну логіку, а не лише виклики моків.
- Повний прогін `./gradlew testDebugUnitTest :core:domain:test --no-daemon` має проходити на 100% у будь-який час доби.

## Review Focus

- `CalendarViewModel.onOpenEventSheet()` між 23:00 та 23:59 залишає `eventForm.date.toLocalDate() == targetDate` (не перестрибує на наступну добу).
- `SyncWorkerTest` перевіряє `ServerUnreachableError` і `RateLimitError` (`429`) у `syncCatalog()`, а `SyncBatchTrackerTest` — обидва порядки (`Permanent -> Transient` і `Transient -> Permanent`).
- `MeasurementRepositoryImplTest`, `AssessmentRepositoryImplTest`, `EventRepositoryImplTest` перевіряють реальні гілки `syncPending()` (пропуск несинхронізованої дитини, `BadRequestError` / `NotFoundError`, `TransientFailure`).
- `AuthRepositoryImplTest` перевіряє `refresh()` без `!!` (включно з `currentRefreshToken == null`), `login()`, `logout()` і `deleteAccount()`.
- `ChatRepositoryImplTest` перевіряє реальний `EventSourceListener` (парсинг `metadata`/`chunk`, мапінг HTTP `400`/`401`/`404`/`500` у `DomainError`).

---

### Task 1: Виправити опівнічний перехід у `CalendarViewModel.onOpenEventSheet()`

**Files:**
- Modify: `front/feature/calendar/src/main/java/com/misterio/curakid/feature/calendar/CalendarViewModel.kt:219-228`
- Modify: `front/feature/calendar/src/test/java/com/misterio/curakid/feature/calendar/CalendarViewModelTest.kt:142-159`

- [ ] **Step 1: Add deterministic midnight boundary test or helper overload in `CalendarViewModel`**

У `CalendarViewModel.kt:219-228`: додати параметр `now: LocalDateTime = LocalDateTime.now()` (або приватний/internal helper `computeInitialEventDateTime(targetDate: LocalDate, now: LocalDateTime)`), який при `targetDate == now.toLocalDate()` обмежує `plusHours(1).withMinute(0)...` межею `targetDate.atTime(23, 59)` (якщо `plusHours(1).toLocalDate() != targetDate`, повертає `targetDate.atTime(23, 59)`).
У `CalendarViewModelTest.kt`: додати тест `computeInitialEventDateTime_at2355_staysOnSameDate()` (RED → GREEN).

- [ ] **Step 2: Run `:feature:calendar:testDebugUnitTest`**

Run (from `front/`): `./gradlew :feature:calendar:testDebugUnitTest --no-daemon`
Expected: PASS (all tests including `onOpenEventSheet_invoked_opensSheetAndInitializesForm`).

- [ ] **Step 3: Commit**

```bash
git -C front add feature/calendar/src/main/java/com/misterio/curakid/feature/calendar/CalendarViewModel.kt feature/calendar/src/test/java/com/misterio/curakid/feature/calendar/CalendarViewModelTest.kt
git -C front commit -m "fix(calendar): clamp initial event time to target date to prevent midnight rollover"
```

---

### Task 2: Розширити `SyncWorkerTest`, `SyncBatchTrackerTest` та `GrowthChartCalculatorTest`

**Files:**
- Modify: `front/core/data/src/test/java/com/misterio/core/data/worker/SyncWorkerTest.kt`
- Modify: `front/core/data/src/test/java/com/misterio/core/data/util/SyncBatchTrackerTest.kt`
- Modify: `front/feature/development/src/test/java/com/misterio/curakid/feature/development/GrowthChartCalculatorTest.kt`

- [ ] **Step 1: Add edge-case tests**

1. `SyncWorkerTest.kt`: додати тести для `DomainError.ServerUnreachableError()` та `DomainError.RateLimitError()` у `developmentRepository.syncLifePeriods(any())` -> `ListenableWorker.Result.retry()`.
2. `SyncBatchTrackerTest.kt`: додати `TransientFailure takes precedence when recorded before PermanentFailure`.
3. `GrowthChartCalculatorTest.kt`: додати тест для негативного зросту (`height = -10.0`) у `BMI` та `WeightForHeight` (має пропускатись без крашу).

- [ ] **Step 2: Run tests for `:core:data` and `:feature:development`**

Run (from `front/`): `./gradlew :core:data:testDebugUnitTest :feature:development:testDebugUnitTest --no-daemon`
Expected: PASS.

- [ ] **Step 3: Commit**

```bash
git -C front add core/data/src/test/java/com/misterio/core/data/worker/SyncWorkerTest.kt core/data/src/test/java/com/misterio/core/data/util/SyncBatchTrackerTest.kt feature/development/src/test/java/com/misterio/curakid/feature/development/GrowthChartCalculatorTest.kt
git -C front commit -m "test(sync,development): cover ServerUnreachable, RateLimit, reverse tracker order, and negative height"
```

---

### Task 3: Додати `AuthRepositoryImplTest` та `ChatRepositoryImplTest` (`core:data`)

**Files:**
- Create: `front/core/data/src/test/java/com/misterio/core/data/repository/AuthRepositoryImplTest.kt`
- Create: `front/core/data/src/test/java/com/misterio/core/data/repository/ChatRepositoryImplTest.kt`

- [ ] **Step 1: Write `AuthRepositoryImplTest.kt`**

Покрити:
- `login` успішний -> зберігає `onboardingCompleted` та токени у `TokenManager`.
- `refresh` коли `currentRefreshToken == null` -> не викликає `authApi.refresh`.
- `refresh` успішний -> викликає `authApi.refresh` та зберігає нову пару токенів.
- `logout` -> викликає `authApi.logout`, очищає токени і БД.
- `deleteAccount` -> при 200 очищає сесію; при помилці повертає `Result.failure`.

- [ ] **Step 2: Write `ChatRepositoryImplTest.kt`**

Покрити:
- `getChatMessages` мапить `ChatMessageEntity` у `ChatMessage`.
- `syncChatHistory` вставляє отримані повідомлення в `chatDao`.
- `startChatStream` через перехоплення `EventSourceListener` (мок `OkHttpClient.Call.Factory` або `EventSources` / реальний `EventSourceListener` у `callbackFlow`): перевірити парсинг `metadata` (`urgencyLevel`, `verifiedSources`, `suggestedPrompts`), `chunk` та `onFailure` (401 -> `AuthenticationError`, 500 -> `ServerError`).

- [ ] **Step 3: Run `:core:data:testDebugUnitTest`**

Run (from `front/`): `./gradlew :core:data:testDebugUnitTest --tests "com.misterio.core.data.repository.AuthRepositoryImplTest" --tests "com.misterio.core.data.repository.ChatRepositoryImplTest" --no-daemon`
Expected: PASS.

- [ ] **Step 4: Commit**

```bash
git -C front add core/data/src/test/java/com/misterio/core/data/repository/AuthRepositoryImplTest.kt core/data/src/test/java/com/misterio/core/data/repository/ChatRepositoryImplTest.kt
git -C front commit -m "test(data): add unit tests for AuthRepositoryImpl and ChatRepositoryImpl"
```

---

### Task 4: Додати `MeasurementRepositoryImplTest`, `AssessmentRepositoryImplTest` та `EventRepositoryImplTest`

**Files:**
- Create: `front/core/data/src/test/java/com/misterio/core/data/repository/MeasurementRepositoryImplTest.kt`
- Create: `front/core/data/src/test/java/com/misterio/core/data/repository/AssessmentRepositoryImplTest.kt`
- Create: `front/core/data/src/test/java/com/misterio/core/data/repository/EventRepositoryImplTest.kt`

- [ ] **Step 1: Write `MeasurementRepositoryImplTest.kt`**

Покрити: `syncPending` (пропуск при `!child.isSynced`, `BadRequestError` позначає `isSynced = true` та повертає `Success`, `UnknownHostException` повертає `TransientFailure`), `getChartNorms` (повертає кеш при свіжому timestamp і fallback на кеш при помилці мережі).

- [ ] **Step 2: Write `AssessmentRepositoryImplTest.kt`**

Покрити: `syncPending` (пропуск при `!child.isSynced`, заміна локального `assessment.id` при іншому ID з сервера, `markAsSynced` при порожньому `assessments`, `TransientFailure` при мережевій помилці).

- [ ] **Step 3: Write `EventRepositoryImplTest.kt`**

Покрити: `syncPending` (видалення `pendingDeletes` і `hardDeleteEvent` при 204 або `NotFoundError`, `createEvents` -> fallback на `updateEvent` при `BadRequestError`, `TransientFailure` при мережевій помилці).

- [ ] **Step 4: Run `:core:data:testDebugUnitTest`**

Run (from `front/`): `./gradlew :core:data:testDebugUnitTest --no-daemon`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git -C front add core/data/src/test/java/com/misterio/core/data/repository/MeasurementRepositoryImplTest.kt core/data/src/test/java/com/misterio/core/data/repository/AssessmentRepositoryImplTest.kt core/data/src/test/java/com/misterio/core/data/repository/EventRepositoryImplTest.kt
git -C front commit -m "test(data): add unit tests for Measurement, Assessment, and Event repositories"
```

---

### Task 5: Базові Compose UI-тести в `app/src/androidTest` та повна верифікація

**Files:**
- Create: `front/app/src/androidTest/java/com/misterio/curakid/ui/CoreComponentsUiTest.kt`

- [ ] **Step 1: Write `CoreComponentsUiTest.kt` in `app/src/androidTest`**

Написати 2-3 Compose UI-тести з `createComposeRule()` (перевіряють `ErrorView` з кнопкою Retry та `OfflineIndicator` у стані `!isConnected`).

- [ ] **Step 2: Verify AndroidTest compilation and run full unit test suite across ALL modules**

Run (from `front/`):
`./gradlew :app:compileDebugAndroidTestKotlin testDebugUnitTest :core:domain:test --no-daemon`
Expected: BUILD SUCCESSFUL, 0 failures across all modules.

- [ ] **Step 3: Commit**

```bash
git -C front add app/src/androidTest/java/com/misterio/curakid/ui/CoreComponentsUiTest.kt
git -C front commit -m "test(ui): add baseline Compose UI tests for ErrorView and OfflineIndicator"
```
