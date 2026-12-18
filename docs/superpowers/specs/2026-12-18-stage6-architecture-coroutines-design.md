# Етап 6: Архітектура, декомпозиція `DevelopmentViewModel`, інжекція `CoroutineDispatcher` та стабільність Compose — Дизайн

**Дата:** 2026-12-18  
**Розмір:** проєкт (Етап 6 із 3-етапної інженерної ревізії `front/`: Етап 5 — гігієна й Detekt [завершено], Етап 6 — архітектура та корутини, Етап 7 — великі UI-екрани та поріг JaCoCo)

---

## Мета та навіщо це потрібно

Після зачистки багів і посилення Detekt на Етапі 5 у `front/` залишаються три структурні проблеми, що ускладнюють підтримку та тестування:
1. `DevelopmentViewModel.kt` виріс до 600 рядків і 12 залежностей у конструкторі — змішує чисту логіку обчислення стейту, синхронізацію даних, автозбереження чернеток, перевірку готовності та polling AI-звітів.
2. `Dispatchers.IO` та `Dispatchers.Default` захардкоджені в 10+ місцях (`AppModule`, `CurakidFirebaseMessagingService`, репозиторії, `BroadcastReceiver`, `ChildDetailsScreen`, `ChatViewModel`), що ускладнює детерміноване тестування та контроль потоків.
3. Частина Compose UI-стейтів і моделей (`PasscodeUiState`, `EventFormState`, `AddChildFormState`, `AnswerUI` тощо) не мають `@Immutable`, що провокує зайві рекомпозиції.

---

## Розглянуті підходи до декомпозиції `DevelopmentViewModel`

1. **Варіант 1 — Feature-координатори + чистий Reducer у `:feature:development` *(обрано)***:
   Винести чисту трансформацію стейту в `DevelopmentStateReducer`, а оркестрацію синхронізації та завершення періоду/чернеток — у два feature-координатори (`DevelopmentSyncCoordinator`, `PeriodCompletionCoordinator`). `DevelopmentViewModel` лишається єдиним `@HiltViewModel` (~180–220 рядків, 3–4 залежності), не змінює публічний контракт для `DevelopmentScreen` і не роздуває `:core:domain` обгортками.
2. **Варіант 2 — Складені UseCase-фасади в `:core:domain`**:
   Винести оркестрацію в нові композитні UseCase у `:core:domain`. Відхилено, щоб не додавати зайвий шар обгорток над існуючими UseCase у `:core:domain`.

---

## Цілі, не-цілі та анти-цілі

### Цілі

1. **Декомпозиція `DevelopmentViewModel` (`:feature:development`):**
   - **`DevelopmentStateReducer`** (pure Kotlin, без Android/Hilt/Coroutines):
     - Злиття `assessments` із БД та локальних `pendingAnswers` у `List<AnswerUI>`.
     - Вибір `currentPeriod` (за поточним ID або віком дитини в місяцях).
     - Обчислення `shouldShowAgeTransitionPrompt`, `MilestoneSummary`, `calculateRequirementMet(...)`.
     - Чисті переходи для `applySnapshot`, `applyPeriodSelection`, `applyAnswerSelection`, `applyAnswerCleared`.
     - Повністю покритий синхронними unit-тестами (`DevelopmentStateReducerTest`).
   - **`DevelopmentSyncCoordinator`** (`@Inject constructor` у `:feature:development`):
     - Інкапсулює `getLifePeriodsUseCase`, `getChildAssessmentsUseCase`, `getChildAiReportsUseCase`, `getMeasurementsUseCase`, `syncLifePeriodsUseCase`, `syncChildAssessmentsUseCase`, `syncChildAiReportsUseCase`.
     - Надає `observeSnapshot(child: Child): Flow<DevelopmentDataSnapshot>`, `syncChildData(scope: CoroutineScope, childId: UUID)`, `refresh(childId: UUID?): DomainError?`.
   - **`PeriodCompletionCoordinator`** (`@Inject constructor` у `:feature:development`):
     - Інкапсулює `saveAssessmentDraftUseCase`, `getPeriodReadinessUseCase`, `completeLifePeriodUseCase`, `pollReportStatusUseCase`, `syncChildAiReportsUseCase`.
     - Надає методи збереження чернетки, перевірки готовності (`fetchReadiness`), завершення періоду (`completePeriod`) та опитування звіту (`pollReport`).
   - **`DevelopmentViewModel`**:
     - Залежить лише від `GetChildUseCase`, `DevelopmentSyncCoordinator`, `PeriodCompletionCoordinator` (і `DevelopmentStateReducer`).
     - Публічний інтерфейс (`uiState`, `selectedChild`, усі методи дій UI) залишається незмінним.
     - Існуючий `DevelopmentViewModelTest` оновлюється/проходить без втрати сценаріїв.

2. **Hilt-інжекція `CoroutineDispatcher` (`:core:common` + модулі):**
   - У `:core:common` створити кваліфікатори `@IoDispatcher`, `@DefaultDispatcher`, `@MainDispatcher` (`@Qualifier @Retention(AnnotationRetention.BINARY)`) та `DispatchersModule` (`@Module @InstallIn(SingletonComponent::class)`).
   - Замінити захардкоджені `Dispatchers.IO` та `Dispatchers.Default` на інжектовані диспатчери в:
     - `:app`: `CoroutineScopeModule` (`AppModule.kt`), `CurakidFirebaseMessagingService.kt` (`@IoDispatcher` + скасування `serviceScope` у `onDestroy`, якщо ще не додано).
     - `:core:data`: `AiRepositoryImpl`, `LegalDocumentRepositoryImpl`, `AuthRepositoryImpl`, `EventAlarmReceiver`, `BootCompletedReceiver` (`@IoDispatcher`).
     - `:feature:chat`: `ChatViewModel` (видалити дефолтне `= Dispatchers.Default` та secondary-конструктор, інжектити `@DefaultDispatcher` через `@Inject constructor`).
     - `:feature:development`: винести обчислення з `withContext(Dispatchers.Default)` у `ChildDetailsScreen.kt:262` у `ChildDetailsViewModel` із інжектованим `@DefaultDispatcher` (щоб Composable не керував диспатчерами напряму).
   - Додати `DispatchersModule` / unit-тести або оновити існуючі тести, які створювали класи напряму без диспатчера.

3. **Аудит `@Immutable` для Compose UI-стейтів:**
   - Додати `@Immutable` до `PasscodeUiState`, `EventFormState`, `AddChildFormState`, `AnswerUI`, а також перевірити всі `*UiState` / `*State` класи та UI-обгортки в `feature/*` і `core/ui` (наприклад, `UiText`, `MilestoneSummary`), щоб Compose-компілятор гарантовано вважав їх стабільними.

### Не-цілі
- Розбиття великих UI-екранів (`CalendarScreen.kt`, `ChatMessageList.kt`, `ChildDetailsScreen.kt` UI-частина) та підняття порогу `jacocoRootVerification` — це **Етап 7**.
- Зміна бізнес-логіки автозбереження, polling-інтервалів або API-контрактів.
- Повна заміна `ApplicationScope` чи рефакторинг `WorkManager`-воркерів.

### Анти-цілі
- Не змінювати публічну поведінку `DevelopmentScreen` чи інших екранів для користувача.
- Не додавати нових залежностей між модулями (усі модулі вже залежать від `:core:common`).
- Не ламати `./gradlew detekt detektMain testDebugUnitTest jacocoRootVerification assembleDebug`.

---

## Обмеження

- `:core:common` уже має підключений Hilt (`hilt-android` + `ksp`), тому `DispatchersModule` і кваліфікатори розміщуються саме там.
- Усі правила `config/detekt/detekt.yml` (включно з новими правилами гігієни з Етапу 5) мають залишатися зеленими без `@Suppress`.

---

## Що залишається на етап планування / виконавцю

- Перевірити сигнатури `ChildDetailsScreen.kt:262` та `ChildDetailsViewModel.kt`, щоб акуратно перенести обчислення під `@DefaultDispatcher` без зміни поведінки діаграм/форми.
- Перевірити конструктори всіх тестів (`ChatViewModelTest`, `AuthRepositoryImplTest`, `AiRepositoryImplTest`, `DevelopmentViewModelTest` тощо), які інстанціюють класи з новими `CoroutineDispatcher` або координаторами, і передати `StandardTestDispatcher` / `UnconfinedTestDispatcher` або моки.
