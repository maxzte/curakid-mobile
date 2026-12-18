# Stage 1: Надійність, синхронізація та крайові кейси Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Усунути баги класифікації помилок у фоновій синхронізації, прибрати всі 19 небезпечних `!!` у `src/main` (та захистити BMI від ділення на нуль), і підключити явний реєстр Room-міграцій.

**Architecture:** Спільна класифікація тимчасових помилок (`DomainError.isTransient`) у `core:domain` живить єдиний акумулятор `SyncBatchTracker` у `core:data`, що прибирає дубльований код і `!!` у `SyncWorker` та 4 репозиторіях. Окремо прибираються `!!` у `SafeApiCall`, `AuthRepositoryImpl`, `ErrorView` і `feature:development`, а в `core:database` додається `DatabaseMigrations.ALL`.

**Tech Stack:** Kotlin 2.3, Coroutines, Retrofit/OkHttp, Room (`version = 4`), JUnit 4, MockK.

**Spec:** [2026-12-16-stage1-reliability-sync-design.md](file:///Users/lozovskyi/study/diploma/dev/front/docs/superpowers/specs/2026-12-16-stage1-reliability-sync-design.md)

## Global Constraints

- Не ламати існуючі контракти `SyncResult` або публічні інтерфейси репозиторіїв.
- Не вмикати `fallbackToDestructiveMigration` у release-збірках (`FLAG_DEBUGGABLE` check у `DatabaseModule` лишається).
- Зберегти сумісність із поточною версією БД `AppDatabase` (`version = 4`, експортована схема `core/database/schemas/com.misterio.core.database.AppDatabase/4.json`).
- Не змінювати поведінку синхронізації для `BadRequestError` / `NotFoundError` там, де репозиторії навмисно видаляють або позначають записи як невалідні.
- Запускати Gradle-команди з директорії `front/` (`./gradlew ...`).

## Review Focus

- `ServerUnreachableError` (таймаут, `UnknownHostException`, `ConnectException`) та `RateLimitError` (`429`) у `syncPending()` і `SyncWorker.syncCatalog()` повертають `SyncResult.TransientFailure`, а не `PermanentFailure`.
- Одночасна наявність `PermanentFailure` і `TransientFailure` в одній пачці синку завжди повертає `SyncResult.TransientFailure` незалежно від порядку помилок.
- У `safeApiCall` відповідь `200`/`201` з `body() == null` не кидає `NullPointerException` (повертає `DomainError.UnknownError` для не-`Unit` типів, або `Unit` для `204`/`205`).
- Розрахунок BMI у `GrowthChartCalculator` та `MeasurementDetailsCard` при `height == 0.0` (або `< 0.0`) не кидає `ArithmeticException`/`NaN` і не падає з `!!`.
- Пошук `grep -rn "!!" app/src/main core/*/src/main feature/*/src/main --include="*.kt"` у `front/` повертає 0 збігів після завершення плану.

---

### Task 1: Додати `DomainError.isTransient` у `core:domain`

**Files:**
- Modify: `front/core/domain/src/main/java/com/misterio/core/domain/model/DomainError.kt:5-16`
- Test: `front/core/domain/src/test/java/com/misterio/core/domain/model/DomainErrorTest.kt`

**Interfaces:**
- Produces: `val DomainError.isTransient: Boolean` у `com.misterio.core.domain.model.DomainError` (`true` для `NetworkError`, `ServerUnreachableError`, `ServerError`, `RateLimitError`; `false` для всіх інших підкласів).

- [ ] **Step 1: Write the failing test**

Створити `front/core/domain/src/test/java/com/misterio/core/domain/model/DomainErrorTest.kt`:
```kotlin
package com.misterio.core.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainErrorTest {

    @Test
    fun `transient errors return true for isTransient`() {
        assertTrue(DomainError.NetworkError().isTransient)
        assertTrue(DomainError.ServerUnreachableError().isTransient)
        assertTrue(DomainError.ServerError().isTransient)
        assertTrue(DomainError.RateLimitError().isTransient)
    }

    @Test
    fun `permanent errors return false for isTransient`() {
        assertFalse(DomainError.AuthenticationError().isTransient)
        assertFalse(DomainError.NotFoundError().isTransient)
        assertFalse(DomainError.BadRequestError().isTransient)
        assertFalse(DomainError.ForbiddenError().isTransient)
        assertFalse(DomainError.ConflictError().isTransient)
        assertFalse(DomainError.UnknownError().isTransient)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run (from `front/`): `./gradlew :core:domain:testDebugUnitTest --tests "com.misterio.core.domain.model.DomainErrorTest"`
Expected: FAIL with compilation error (`Unresolved reference 'isTransient'`).

- [ ] **Step 3: Implement `isTransient` on `DomainError`**

У `front/core/domain/src/main/java/com/misterio/core/domain/model/DomainError.kt` додати `val isTransient: Boolean` з `when (this)` всередині `sealed class DomainError`.

- [ ] **Step 4: Run test to verify it passes**

Run (from `front/`): `./gradlew :core:domain:testDebugUnitTest --tests "com.misterio.core.domain.model.DomainErrorTest"`
Expected: PASS (2 tests passed).

- [ ] **Step 5: Commit**

```bash
git -C front add core/domain/src/main/java/com/misterio/core/domain/model/DomainError.kt core/domain/src/test/java/com/misterio/core/domain/model/DomainErrorTest.kt
git -C front commit -m "feat(domain): add DomainError.isTransient classification"
```

---

### Task 2: Створити `SyncBatchTracker` і оновити `SyncWorker`

**Files:**
- Create: `front/core/data/src/main/java/com/misterio/core/data/util/SyncBatchTracker.kt`
- Modify: `front/core/data/src/main/java/com/misterio/core/data/worker/SyncWorker.kt:69-81`
- Test: `front/core/data/src/test/java/com/misterio/core/data/util/SyncBatchTrackerTest.kt`

**Interfaces:**
- Consumes: `DomainError.fromThrowable(throwable: Throwable): DomainError`, `DomainError.isTransient: Boolean` (Task 1)
- Produces:
  ```kotlin
  class SyncBatchTracker {
      fun recordFailure(throwable: Throwable)
      fun toSyncResult(): SyncResult
  }
  ```

- [ ] **Step 1: Write the failing test**

Створити `front/core/data/src/test/java/com/misterio/core/data/util/SyncBatchTrackerTest.kt`:
```kotlin
package com.misterio.core.data.util

import com.misterio.core.domain.model.DomainError
import com.misterio.core.domain.sync.SyncResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncBatchTrackerTest {

    @Test
    fun `empty tracker returns Success`() {
        val tracker = SyncBatchTracker()
        assertEquals(SyncResult.Success, tracker.toSyncResult())
    }

    @Test
    fun `transient errors produce TransientFailure`() {
        val errors = listOf(
            DomainError.NetworkError(),
            DomainError.ServerUnreachableError(),
            DomainError.ServerError(),
            DomainError.RateLimitError(),
        )
        errors.forEach { error ->
            val tracker = SyncBatchTracker()
            tracker.recordFailure(error)
            val result = tracker.toSyncResult()
            assertTrue("Expected TransientFailure for $error", result is SyncResult.TransientFailure)
        }
    }

    @Test
    fun `permanent error produces PermanentFailure`() {
        val tracker = SyncBatchTracker()
        tracker.recordFailure(DomainError.BadRequestError("invalid"))
        assertTrue(tracker.toSyncResult() is SyncResult.PermanentFailure)
    }

    @Test
    fun `TransientFailure takes precedence over PermanentFailure regardless of order`() {
        val tracker = SyncBatchTracker()
        tracker.recordFailure(DomainError.BadRequestError())
        tracker.recordFailure(DomainError.ServerUnreachableError())
        assertTrue(tracker.toSyncResult() is SyncResult.TransientFailure)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run (from `front/`): `./gradlew :core:data:testDebugUnitTest --tests "com.misterio.core.data.util.SyncBatchTrackerTest"`
Expected: FAIL with compilation error (`Unresolved reference 'SyncBatchTracker'`).

- [ ] **Step 3: Implement `SyncBatchTracker` and update `SyncWorker.syncCatalog()`**

1. Створити `SyncBatchTracker.kt` у `com.misterio.core.data.util`: зберігати `private var transientFailure: DomainError? = null` та `private var permanentFailure: DomainError? = null`. У `recordFailure(throwable: Throwable)` конвертувати через `DomainError.fromThrowable(throwable)`: якщо `domainError.isTransient`, записувати в `transientFailure` (якщо ще `null` або перезаписувати — зберігаємо першу чи останню, головне без `!!`), інакше в `permanentFailure`. У `toSyncResult()` повертати через `transientFailure?.let { SyncResult.TransientFailure(it) } ?: permanentFailure?.let { SyncResult.PermanentFailure(it) } ?: SyncResult.Success`.
2. У `SyncWorker.kt:69-81` замінити `if (error is DomainError.NetworkError || error is DomainError.ServerError)` на `if (DomainError.fromThrowable(error).isTransient)`.

- [ ] **Step 4: Run test to verify it passes**

Run (from `front/`): `./gradlew :core:data:testDebugUnitTest --tests "com.misterio.core.data.util.SyncBatchTrackerTest"`
Expected: PASS (4 tests passed).

- [ ] **Step 5: Commit**

```bash
git -C front add core/data/src/main/java/com/misterio/core/data/util/SyncBatchTracker.kt core/data/src/main/java/com/misterio/core/data/worker/SyncWorker.kt core/data/src/test/java/com/misterio/core/data/util/SyncBatchTrackerTest.kt
git -C front commit -m "feat(data): add SyncBatchTracker and fix SyncWorker transient error check"
```

---

### Task 3: Перевести 4 репозиторії на `SyncBatchTracker` (прибрати `!!` і копіпаст)

**Files:**
- Modify: `front/core/data/src/main/java/com/misterio/core/data/repository/ChildRepositoryImpl.kt:141-185`
- Modify: `front/core/data/src/main/java/com/misterio/core/data/repository/MeasurementRepositoryImpl.kt:132-173`
- Modify: `front/core/data/src/main/java/com/misterio/core/data/repository/AssessmentRepositoryImpl.kt:215-268`
- Modify: `front/core/data/src/main/java/com/misterio/core/data/repository/EventRepositoryImpl.kt:161-237`
- Test: `front/core/data/src/test/java/com/misterio/core/data/repository/ChildRepositoryImplTest.kt`

**Interfaces:**
- Consumes: `SyncBatchTracker` (Task 2)

- [ ] **Step 1: Write the failing test in `ChildRepositoryImplTest.kt`**

Додати в `ChildRepositoryImplTest.kt` тест, що перевіряє `ServerUnreachableError` (`UnknownHostException`) та `429` у `syncPending()`:
```kotlin
    @Test
    fun syncPending_serverUnreachable_returnsTransientFailure() = runTest {
        val unsynced = testChildEntity.copy(isSynced = false)
        coEvery { childDao.getUnsyncedChildren() } returns listOf(unsynced)
        coEvery { childApi.updateChild(any(), any()) } throws java.net.UnknownHostException("offline")

        val result = repository.syncPending()

        assertTrue(result is SyncResult.TransientFailure)
    }
```

- [ ] **Step 2: Run test to verify it fails**

Run (from `front/`): `./gradlew :core:data:testDebugUnitTest --tests "com.misterio.core.data.repository.ChildRepositoryImplTest.syncPending_serverUnreachable_returnsTransientFailure"`
Expected: FAIL (`AssertionError`, бо зараз `UnknownHostException` повертає `PermanentFailure`).

- [ ] **Step 3: Refactor `syncPending()` in all 4 repositories to use `SyncBatchTracker`**

Замінити локальні `transientFailure`/`permanentFailure`, ручні `if (error is DomainError.NetworkError || error is DomainError.ServerError)` та фінальний `when` із `!!` на `val tracker = SyncBatchTracker()`, `tracker.recordFailure(error)` і `return tracker.toSyncResult()`.
Зберегти специфічну бізнес-логіку перед `tracker.recordFailure(error)`:
- `MeasurementRepositoryImpl`: якщо `error is DomainError.BadRequestError`, викликати `measurementDao.insertMeasurement(measurement.copy(isSynced = true))`, інакше `tracker.recordFailure(error)`.
- `EventRepositoryImpl` (видалення): якщо `error is DomainError.NotFoundError`, викликати `eventDao.hardDeleteEvent(event.id)`, інакше `tracker.recordFailure(error)`.

- [ ] **Step 4: Run tests to verify they pass**

Run (from `front/`): `./gradlew :core:data:testDebugUnitTest`
Expected: PASS (усі тести `core:data`, включно з `ChildRepositoryImplTest`).

- [ ] **Step 5: Commit**

```bash
git -C front add core/data/src/main/java/com/misterio/core/data/repository/ChildRepositoryImpl.kt core/data/src/main/java/com/misterio/core/data/repository/MeasurementRepositoryImpl.kt core/data/src/main/java/com/misterio/core/data/repository/AssessmentRepositoryImpl.kt core/data/src/main/java/com/misterio/core/data/repository/EventRepositoryImpl.kt core/data/src/test/java/com/misterio/core/data/repository/ChildRepositoryImplTest.kt
git -C front commit -m "refactor(data): unify syncPending error tracking with SyncBatchTracker"
```

---

### Task 4: Прибрати `!!` і підстрахувати `safeApiCall` та `AuthRepositoryImpl.refresh()`

**Files:**
- Modify: `front/core/data/src/main/java/com/misterio/core/data/util/SafeApiCall.kt:11-22`
- Modify: `front/core/data/src/main/java/com/misterio/core/data/repository/AuthRepositoryImpl.kt:138-157`
- Test: `front/core/data/src/test/java/com/misterio/core/data/util/SafeApiCallTest.kt`

- [ ] **Step 1: Write the failing test**

Створити `front/core/data/src/test/java/com/misterio/core/data/util/SafeApiCallTest.kt`:
```kotlin
package com.misterio.core.data.util

import com.misterio.core.domain.model.DomainError
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.net.SocketTimeoutException

class SafeApiCallTest {

    @Test
    fun `returns success when response is 200 with body`() = runTest {
        val result = safeApiCall { Response.success("ok") }
        assertEquals("ok", result.getOrNull())
    }

    @Test
    fun `returns Unit when response is 204 with null body`() = runTest {
        val result = safeApiCall<Unit> { Response.success(204, null) }
        assertTrue(result.isSuccess)
    }

    @Test
    fun `maps 429 to transient RateLimitError`() = runTest {
        val errorBody = """{"message":"slow down"}""".toResponseBody("application/json".toMediaType())
        val result = safeApiCall<String> { Response.error(429, errorBody) }
        val error = result.exceptionOrNull()
        assertTrue(error is DomainError.RateLimitError)
        assertTrue((error as DomainError).isTransient)
    }

    @Test
    fun `maps SocketTimeoutException to transient ServerUnreachableError`() = runTest {
        val result = safeApiCall<String> { throw SocketTimeoutException("timeout") }
        val error = result.exceptionOrNull()
        assertTrue(error is DomainError.ServerUnreachableError)
        assertTrue((error as DomainError).isTransient)
    }
}
```

- [ ] **Step 2: Run test to verify it passes/compiles**

Run (from `front/`): `./gradlew :core:data:testDebugUnitTest --tests "com.misterio.core.data.util.SafeApiCallTest"`
Expected: PASS (базові кейси проходять; тепер безпечно рефакторимо `SafeApiCall.kt` і `AuthRepositoryImpl.kt`).

- [ ] **Step 3: Remove `!!` in `SafeApiCall.kt` and `AuthRepositoryImpl.kt`**

1. У `SafeApiCall.kt:13-21`: винести `val body = response.body()`; перевіряти `when { response.isSuccessful && body != null -> body; response.isSuccessful && response.code() in listOf(204, 205) -> @Suppress("UNCHECKED_CAST") (Unit as T); else -> throw mapToDomainError(response) }`.
2. У `AuthRepositoryImpl.kt:143-145`: замінити `val hasRefreshToken = ...; if (hasRefreshToken) { ... tokenManager.currentRefreshToken!! }` на `val refreshToken = tokenManager.currentRefreshToken ?: return@suspendRunCatching` і передавати `RefreshTokenRequest(refreshToken)`.

- [ ] **Step 4: Run tests to verify they pass**

Run (from `front/`): `./gradlew :core:data:testDebugUnitTest --tests "com.misterio.core.data.util.SafeApiCallTest"`
Expected: PASS (4 tests passed).

- [ ] **Step 5: Commit**

```bash
git -C front add core/data/src/main/java/com/misterio/core/data/util/SafeApiCall.kt core/data/src/main/java/com/misterio/core/data/repository/AuthRepositoryImpl.kt core/data/src/test/java/com/misterio/core/data/util/SafeApiCallTest.kt
git -C front commit -m "fix(data): remove non-null assertions in SafeApiCall and AuthRepositoryImpl"
```

---

### Task 5: Прибрати `!!` і захистити BMI від ділення на нуль у `core:ui` та `feature:development`

**Files:**
- Modify: `front/core/ui/src/main/java/com/misterio/core/ui/components/ErrorView.kt:42-50`
- Modify: `front/feature/development/src/main/java/com/misterio/curakid/feature/development/DevelopmentScreen.kt:85-90`
- Modify: `front/feature/development/src/main/java/com/misterio/curakid/feature/development/GrowthChartCalculator.kt:62-89`
- Modify: `front/feature/development/src/main/java/com/misterio/curakid/feature/development/MeasurementDetailsCard.kt:65-70`
- Test: `front/feature/development/src/test/java/com/misterio/curakid/feature/development/GrowthChartCalculatorTest.kt`

- [ ] **Step 1: Write the failing test**

Створити `front/feature/development/src/test/java/com/misterio/curakid/feature/development/GrowthChartCalculatorTest.kt` (перевірити, що при `height = 0.0` у `GrowthChartType.BMI` точка ігнорується без `NaN`/`Infinity`, а валідні виміри рахуються коректно):
```kotlin
package com.misterio.curakid.feature.development

import com.misterio.core.domain.model.Child
import com.misterio.core.domain.model.Gender
import com.misterio.core.domain.model.Measurement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

class GrowthChartCalculatorTest {

    private val child = Child(
        id = UUID.randomUUID(),
        name = "Test",
        birthDate = LocalDate.of(2024, 1, 1),
        gender = Gender.MALE,
        isPremature = false,
        gestationalWeeks = null
    )

    @Test
    fun `BMI chart skips measurements with zero height`() {
        val measurements = listOf(
            Measurement(
                id = UUID.randomUUID(),
                childId = child.id,
                date = LocalDateTime.of(2024, 7, 1, 12, 0),
                weight = 8.0,
                height = 0.0,
                headCirc = null
            ),
            Measurement(
                id = UUID.randomUUID(),
                childId = child.id,
                date = LocalDateTime.of(2024, 7, 1, 12, 0),
                weight = 8.0,
                height = 100.0,
                headCirc = null
            )
        )

        val result = GrowthChartCalculator.calculate(
            chartType = GrowthChartType.BMI,
            chartData = measurements,
            norms = emptyList(),
            child = child,
            autoPeriodLabel = "0-12m",
            lifePeriods = listOf("0-12m")
        )

        assertEquals(1, result.childSeries.size)
        assertTrue(result.childSeries.first().second.isFinite())
        assertEquals(8.0, result.childSeries.first().second, 0.01)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run (from `front/`): `./gradlew :feature:development:testDebugUnitTest --tests "com.misterio.curakid.feature.development.GrowthChartCalculatorTest"`
Expected: FAIL (`expected:<1> but was:<2>` або `Infinity` через ділення на `0.0`).

- [ ] **Step 3: Remove all `!!` and guard BMI division in UI modules**

1. `ErrorView.kt:42-50`: замінити `val cause = error.cause; if (cause?.message != null) { Text(text = cause.message!!, ...) }` на `error.cause?.message?.let { causeMessage -> Text(text = causeMessage, ...) }`.
2. `DevelopmentScreen.kt:85-90`: винести `val uiError = uiState.error` і перевіряти `else if (uiError != null && uiState.lifePeriods.isEmpty())` передаючи `error = uiError`.
3. `GrowthChartCalculator.kt:62-89`: замінити `filter { ... }.map { ... !! ... }` на один `mapNotNull { m -> ... }` із безпечним `when (chartType)` і перевіркою `val height = m.height?.takeIf { it > 0.0 }` для `BMI` (та `val x = if (isWfh) { m.height ?: return@mapNotNull null } else ...`).
4. `MeasurementDetailsCard.kt:67-69`: замінити `measurement.weight!! / (measurement.height!! / 100.0).pow(2.0)` на `val w = measurement.weight; val h = measurement.height; if (w != null && h != null && h > 0.0) { ... } else "—"`.

- [ ] **Step 4: Run test and verify zero `!!` remain in `src/main`**

Run (from `front/`):
- `./gradlew :feature:development:testDebugUnitTest --tests "com.misterio.curakid.feature.development.GrowthChartCalculatorTest"`
- `grep -rn "!!" app/src/main core/*/src/main feature/*/src/main --include="*.kt" || true`
Expected: Test PASS; `grep` returns 0 matches.

- [ ] **Step 5: Commit**

```bash
git -C front add core/ui/src/main/java/com/misterio/core/ui/components/ErrorView.kt feature/development/src/main/java/com/misterio/curakid/feature/development/DevelopmentScreen.kt feature/development/src/main/java/com/misterio/curakid/feature/development/GrowthChartCalculator.kt feature/development/src/main/java/com/misterio/curakid/feature/development/MeasurementDetailsCard.kt feature/development/src/test/java/com/misterio/curakid/feature/development/GrowthChartCalculatorTest.kt
git -C front commit -m "fix(ui): remove non-null assertions and guard BMI against zero height"
```

---

### Task 6: Додати явний реєстр Room-міграцій у `core:database` та фінальна верифікація

**Files:**
- Create: `front/core/database/src/main/java/com/misterio/core/database/DatabaseMigrations.kt`
- Modify: `front/core/database/src/main/java/com/misterio/core/database/DatabaseModule.kt:27-38`

- [ ] **Step 1: Create `DatabaseMigrations.kt`**

Створити `front/core/database/src/main/java/com/misterio/core/database/DatabaseMigrations.kt`:
```kotlin
package com.misterio.core.database

import androidx.room.migration.Migration

/**
 * Registry of explicit Room schema migrations starting from AppDatabase version 4.
 * Every schema bump (> 4) MUST add a corresponding Migration(N, N + 1) here so release
 * builds never crash on upgrade.
 */
object DatabaseMigrations {
    val ALL: Array<Migration> = emptyArray()
}
```

- [ ] **Step 2: Wire `DatabaseMigrations.ALL` into `DatabaseModule.kt`**

У `DatabaseModule.kt:28-37` додати `.addMigrations(*DatabaseMigrations.ALL)` до `builder`, залишаючи `if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) { builder.fallbackToDestructiveMigration(false) }` незмінним.

- [ ] **Step 3: Run full unit test suite across all modules**

Run (from `front/`): `./gradlew testDebugUnitTest --no-daemon`
Expected: BUILD SUCCESSFUL, all unit tests pass.

- [ ] **Step 4: Commit**

```bash
git -C front add core/database/src/main/java/com/misterio/core/database/DatabaseMigrations.kt core/database/src/main/java/com/misterio/core/database/DatabaseModule.kt
git -C front commit -m "chore(database): add explicit Room migrations registry for release safety"
```
