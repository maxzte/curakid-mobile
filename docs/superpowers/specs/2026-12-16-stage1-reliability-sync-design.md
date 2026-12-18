# Етап 1: Надійність, синхронізація та крайові кейси — Дизайн

**Дата:** 2026-12-16  
**Розмір:** невелика зміна (Етап 1 із 4-етапного плану закриття технічних прогалин Android-клієнта `front/`)

---

## Мета та навіщо це потрібно

Усунути реальні ризики крешів і збоїв фонової синхронізації в офлайн-першому Android-додатку CuraKid:
- Прибрати дубльований баг класифікації помилок у `syncPending()` / `SyncWorker`, через який `ServerUnreachableError` (таймаут, відсутня мережа, DNS) і `RateLimitError` (429) трактуються як `PermanentFailure` і не ретраяться.
- Усунути всі 19 небезпечних `!!` у критичних шляхах (`core:data`, `core:ui`, `feature:development`) та захистити розрахунок BMI від ділення на нуль.
- Закласти явну інфраструктуру міграцій Room у `core:database`, щоб майбутні зміни схеми після `version = 4` не ламали release-збірки.

## Цілі, не-цілі та анти-цілі

**Цілі:**
1. Єдина класифікація тимчасових помилок через `DomainError.isTransient` (`NetworkError`, `ServerUnreachableError`, `ServerError`, `RateLimitError`).
2. Спільний акумулятор результатів синку `SyncBatchTracker` у `core:data`, який замінює копіпаст трекінгу `transientFailure` / `permanentFailure` у `ChildRepositoryImpl`, `MeasurementRepositoryImpl`, `AssessmentRepositoryImpl`, `EventRepositoryImpl` та `SyncWorker`.
3. Нуль операторів `!!` в основному коді (`src/main`) модулів `app`, `core:*`, `feature:*`; коректна обробка порожнього тіла в `safeApiCall` для `200`/`201` коли очікується `Unit`, та перевірка `height > 0.0` у розрахунках BMI.
4. Явний реєстр `DatabaseMigrations.ALL` у `core:database`, підключений у `DatabaseModule` через `.addMigrations(*DatabaseMigrations.ALL)`, із збереженням `fallbackToDestructiveMigration(false)` виключно для debug.
5. Юніт-тести на нову логіку (`DomainError.isTransient`, `SyncBatchTracker`, `SafeApiCall`, `GrowthChartCalculator`) та прогін існуючих тестів.

**Не-цілі (винесено в наступні етапи):**
- Прибирання хардкоду локалізованих рядків (Етап 2).
- Повне тестове покриття всіх 15 репозиторіїв і Compose UI-тести (Етап 3).
- Detekt/ktlint, заміна `android.util.Log` на Timber, Crashlytics (Етап 4).

**Анти-цілі:**
- Не ламати існуючі контракти `SyncResult` або публічні інтерфейси репозиторіїв.
- Не вмикати `fallbackToDestructiveMigration` у release-збірках.

## Обмеження

- Зберегти сумісність із поточною версією БД `AppDatabase` (`version = 4`, експортована схема `schemas/.../4.json`).
- Не змінювати поведінку синхронізації для `BadRequestError` / `NotFoundError` там, де репозиторії навмисно видаляють або позначають записи як невалідні.

## Розглянуті підходи

### Підхід 1: Точкові фікси в поточній структурі
- Додати `DomainError.isTransient` і вручну оновити 6 `if`-перевірок у репозиторіях та `SyncWorker`.
- Замінити 19 `!!` точково, додати порожній масив `MIGRATIONS` у `DatabaseModule`.
- **Трейдоф:** мінімальний diff, але копіпаст логіки `syncPending()` залишається в 4 репозиторіях — наступний репозиторій легко повторить той самий баг.

### Підхід 2: Уніфікація синку + безпечні контракти *(обрано)*
- Додати `DomainError.isTransient` у `core:domain` і `SyncBatchTracker` у `core:data`, перевести на нього `SyncWorker` і 4 репозиторії.
- Прибрати всі 19 `!!` у `core:data`, `core:ui`, `feature:development` і захистити BMI від `height <= 0.0`.
- Винести `DatabaseMigrations.ALL` у `core:database` і підключити в `DatabaseModule`.
- **Чому обрано:** усуває першопричину багу (копіпаст логіки класифікації помилок і `!!` у `syncPending()`), лишаючись компактною та безпечною зміною.

## Узгоджені рішення реалізації

- **`core:domain`**: `val DomainError.isTransient: Boolean` (або властивість на `DomainError`) повертає `true` для `NetworkError`, `ServerUnreachableError`, `ServerError`, `RateLimitError` і `false` для решти.
- **`core:data`**:
  - `SyncBatchTracker` приймає `Throwable`, перетворює через `DomainError.fromThrowable`, зберігає першу `transientFailure` / `permanentFailure` та повертає `SyncResult` без `!!` (пріоритет: `TransientFailure` -> `PermanentFailure` -> `Success`, як і зараз).
  - `AuthRepositoryImpl.refresh()`: локальна змінна `val refreshToken = tokenManager.currentRefreshToken ?: return@suspendRunCatching`.
  - `SafeApiCall.kt`: `val body = response.body()` без `!!`; для успішних відповідей із порожнім тілом (`204`, `205`, або коли `body == null` для `Unit`) повертати `Unit as T` безпечно, інакше — `mapToDomainError`.
- **`core:ui` та `feature:development`**:
  - `ErrorView.kt`: `cause?.message?.let { ... }`.
  - `DevelopmentScreen.kt`: `val error = uiState.error` перед гілкою `ErrorView`.
  - `GrowthChartCalculator.kt`: `mapNotNull` замість `filter` + `map` з `!!`, із перевіркою `height > 0.0` для `BMI`.
  - `MeasurementDetailsCard.kt`: локальні `val weight = measurement.weight; val height = measurement.height` з перевіркою `height > 0.0`.
- **`core:database`**: об'єкт `DatabaseMigrations` із `val ALL: Array<Migration> = emptyArray()` і коментарем-інструкцією додавання міграцій при піднятті `version > 4`, підключений у `DatabaseModule`.

## Що залишається на етап планування/реалізації

- Точний розподіл юніт-тестів по модулях (`core:domain`, `core:data`, `feature:development`).
- Деталі рефакторингу циклів у `EventRepositoryImpl` (де є окремі гілки для видалення та створення/оновлення).
