# Етап 3: Тестове покриття — Дизайн

**Дата:** 2026-12-17  
**Розмір:** проєкт (Етап 3 із 4-етапного плану закриття технічних прогалин Android-клієнта `front/`)

---

## Мета та навіщо це потрібно

Підняти реальне тестове покриття (Jacoco) критичної бізнес-логіки у `core:data`, усунути перед-існуючу нестабільність `CalendarViewModelTest` опівночі, щоб повний прогін `./gradlew testDebugUnitTest` був зеленим у будь-який час доби, та задіяти вже підключений `compose-ui-test-junit4` у `app/src/androidTest`.

## Цілі, не-цілі та анти-цілі

**Цілі:**
1. **Юніт-тести для 5 критичних репозиторіїв у `core:data`:**
   - `AuthRepositoryImplTest`: `login`, `register`, `refresh`, `logout`, `deleteAccount` (без `!!`, очищення сесії/токенів).
   - `MeasurementRepositoryImplTest`: `syncPending()` (`BadRequestError` позначає як `isSynced = true`, `ServerUnreachableError` -> `TransientFailure`), кеш норм `getChartNorms`.
   - `AssessmentRepositoryImplTest`: `syncPending()` (оновлення ID при відповіді сервера, `markAsSynced` при порожньому списку, пропуск несинхронізованої дитини).
   - `EventRepositoryImplTest`: `syncPending()` (pending deletes + `NotFoundError` -> `hardDeleteEvent`; `createEvents` -> `BadRequestError` fallback на `updateEvent`).
   - `ChatRepositoryImplTest`: парсинг SSE `metadata` / `chunk` подій і мапінг HTTP-помилок (`400`, `401`, `404`, `500`) у `DomainError`.
2. **Розширення тестів синку та крайових кейсів (з Етапу 1):**
   - `SyncWorkerTest`: перевірка `ServerUnreachableError` і `RateLimitError` (`429`) -> `Result.retry()`.
   - `SyncBatchTrackerTest`: зворотний порядок (`TransientFailure` перед `PermanentFailure`).
   - `GrowthChartCalculatorTest`: `height < 0.0` у `BMI` і `WeightForHeight`.
3. **Фікс `CalendarViewModel` / `CalendarViewModelTest`:**
   - Усунути баг переходу через північ у `CalendarViewModel.onOpenEventSheet()` (коли `23:xx + 1 hour` змінює дату на завтра і ламає `CalendarViewModelTest.onOpenEventSheet_invoked_opensSheetAndInitializesForm`), затиснувши час межею `targetDate.atTime(23, 59)` або використовуючи `targetDate`.
4. **Базові Compose UI-тести в `app/src/androidTest`:**
   - Створити перші UI-тести на `compose-ui-test-junit4` (`ErrorViewUiTest`, `OfflineBannerUiTest`) і перевірити їх компіляцію через `:app:compileDebugAndroidTestKotlin`.

**Не-цілі:**
- Додавання нових тестових фреймворків (Robolectric, Espresso-intents тощо).
- Покриття решти простих pass-through репозиторіїв (`Connectivity`, `LegalDocument`, `Security`, `Vaccine`, `Development`, `Ai`).

**Анти-цілі:**
- Не додавати тести, що перевіряють лише моки без реальної логіки репозиторіїв або маппінгу.

## Обмеження

- Використовувати виключно вже підключені тестові залежності (`junit`, `mockk`, `kotlinx-coroutines-test`, `turbine`, `okhttp3.mockwebserver` якщо є, або `OkHttp` `EventSourceListener` напряму, `compose-ui-test-junit4`).
- Повний прогін `./gradlew testDebugUnitTest :core:domain:test --no-daemon` має проходити на 100% у будь-який час доби.

## Що залишається на етап планування

- Перевірити сигнатури конструкторів і залежностей у `AuthRepositoryImpl`, `MeasurementRepositoryImpl`, `AssessmentRepositoryImpl`, `EventRepositoryImpl`, `ChatRepositoryImpl` та `SyncWorkerTest`.
- Розбити реалізацію на 5-6 незалежних завдань по модулях/репозиторіях.
