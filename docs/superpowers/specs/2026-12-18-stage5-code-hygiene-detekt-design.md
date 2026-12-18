# Етап 5: Коректність, гігієна коду та посилення Detekt — Дизайн

**Дата:** 2026-12-18  
**Розмір:** проєкт (Етап 5 із 3-етапної інженерної ревізії `front/`: Етап 5 — гігієна й баги, Етап 6 — декомпозиція `DevelopmentViewModel` / `CoroutineDispatcher` / стабільність Compose, Етап 7 — великі UI-екрани та підняття порогу JaCoCo)

---

## Мета та навіщо це потрібно

Після завершення Етапів 1–4 (синхронізація, локалізація, unit-тести, Timber/Crashlytics, базовий Detekt і JaCoCo в CI) у кодовій базі `front/` залишилися приховані баги, мертвий код та занадто м'яка конфігурація статичного аналізу (`config/detekt/detekt.yml`, де більшість базових правил гігієни вимкнені).

Мета Етапу 5 — усунути виявлені дефекти коректності та зафіксувати суворіші правила статичного аналізу в CI до того, як переходити до великого архітектурного рефакторингу в Етапах 6–7.

---

## Розглянуті підходи

Під час обговорення розглядалися три варіанти обсягу робіт:
1. **Варіант A — Коректність + посилення Detekt:** лише точкові багфікси та увімкнення базових правил Detekt. Мінімальний ризик, але залишає без змін 600-рядковий `DevelopmentViewModel` і захардкоджені `Dispatchers.*`.
2. **Варіант B — Варіант A + декомпозиція `DevelopmentViewModel` і стабільність Compose:** додатково розвантажує головний монолітний ViewModel, але не чіпає інжекцію диспатчерів, великі UI-файли й поріг JaCoCo.
3. **Варіант C — Повна архітектурна ревізія *(обрано користувачем)*:** охоплює всі перелічені напрями, але за обсягом це три незалежні проєкти. Домовилися виконувати послідовно як **Етап 5 → Етап 6 → Етап 7**. Цей документ описує **Етап 5**.

---

## Цілі, не-цілі та анти-цілі

### Цілі

1. **Виправлення багу `FLAG_SECURE` у `MainActivity.kt` (`:app`):**
   - Зараз `window.setFlags(FLAG_SECURE, FLAG_SECURE)` виставляється в `onCreate`, але `LaunchedEffect(currentEntry)` перевіряє лише `currentEntry` із `navigationState` (який ініціалізується `Route.HomeRoot`) і ігнорує `startDestination`. У результаті, коли `startDestination` є `Route.Passcode` або ще не визначений (`null` під час splash), `FLAG_SECURE` помилково знімається.
   - Оновити `LaunchedEffect(startDestination, currentEntry)` через pure-функцію `isSensitiveDestination(startDestination: Route?, currentEntry: NavKey?): Boolean` із чітким контрактом:
     - `startDestination == null` → `true` *(fail-closed під час завантаження стану, моє рішення)*;
     - `startDestination is Route.Passcode` → `true`;
     - `startDestination is Route.HomeRoot` → `true`, якщо `currentEntry is Route.Passcode || currentEntry is Route.AiReport || currentEntry is Route.Chat`, інакше `false`;
     - інші стартові стани (`Route.Login`, `Route.RegisterChild`) → `false` *(відповідає поточному коментарю в `MainActivity.kt`: захищаємо лише passcode, AI-звіти та чат; моє рішення)*.
   - Покрити всі гілки `isSensitiveDestination(...)` unit-тестами.

2. **Типобезпечне порівняння маршрутів у `NavDisplay.transitionSpec` (`MainActivity.kt`):**
   - Замінити крихке порівняння `BottomTab.entries.find { it.root.toString() == initialState.key.toString() }` на типобезпечне зіставлення через `when` або `BottomTab` helper, який працює безпосередньо з `Route` / `NavKey` (з урахуванням параметризованого `Route.CalendarRoot(eventId)`).

3. **Динамічна версія застосунку в `SettingsScreen` (`:feature:profile`, `:app`):**
   - Замінити захардкоджений рядок `"1.0.0"` у `SettingsScreen.kt` на параметр `appVersion: String`, що передається з `:app` (`BuildConfig.VERSION_NAME`) через `profileEntry` у `navigation/Entries.kt`.
   - `:feature:profile` не повинен залежати від `:app`.

4. **Прибирання мертвого коду в `Theme.kt` (`:core:ui`):**
   - Видалити порожній `LaunchedEffect(Unit) { // Window.setNavigationBarContrastEnforced() }` у `core/ui/src/main/java/com/misterio/core/ui/theme/Theme.kt` (налаштування `isNavigationBarContrastEnforced = false` уже виконується в `MainActivity.onCreate`).

5. **Аудит обробки винятків (`CancellationException` та проковтнуті помилки):**
   - Перевірити всі широкі `catch (e: Exception)` / `catch (_: Exception)` у `src/main` усіх модулів, особливо в `suspend`-функціях і корутинах (`CurakidFirebaseMessagingService.kt`, `TokenManager.kt`, `ChatRepositoryImpl.kt`, `AuthInterceptor.kt`, `TokenAuthenticator.kt`, `SafeApiCall.kt`, `AssessmentMapper.kt` тощо).
   - У кожному місці всередині `suspend`-функції або `CoroutineScope`, де перехоплюється загальний `Exception`, гарантувати прокидання `CancellationException` (або звузити тип винятку до конкретного, наприклад `IllegalArgumentException`, `DateTimeParseException`, `JsonSyntaxException`).
   - У не-корутинному коді, де перехоплюється `Exception` для парсингу чи декодування, або звузити тип винятку, або додати коректне логування через `AppLogger` там, де помилка не є очікуваним fallback.

6. **Посилення конфігурації Detekt (`config/detekt/detekt.yml`) та зачистка попереджень:**
   - Увімкнути в `config/detekt/detekt.yml` наступні правила гігієни (перевіривши їхню сумісність із Detekt `2.0.0-alpha.8`):
     - `style.UnusedImport`
     - `style.UnusedParameter`
     - `style.UnusedPrivateProperty`
     - `style.UnusedVariable`
     - `style.WildcardImport`
     - `exceptions.SwallowedException`
     - `potential-bugs.ImplicitDefaultLocale`
   - Виправити всі знайдені попередження в `src/main` усіх модулів без масового додавання `@Suppress` (дозволені лише точкові, обґрунтовані `@Suppress` для специфічних API-контрактів, де інший спосіб неможливий).
   - Переконатися, що `./gradlew detekt` проходить із 0 попереджень.

### Не-цілі
- Декомпозиція `DevelopmentViewModel.kt`, інжекція `CoroutineDispatcher` через Hilt, аудит `@Immutable` (це **Етап 6**).
- Розбиття великих UI-екранів (`CalendarScreen`, `ChatMessageList`, `ChildDetailsScreen`) і зміна порогу `jacocoRootVerification` (це **Етап 7**).
- Візуальний редизайн, зміна типографіки (`fontSize`) або accessibility (`contentDescription`) — це окремий UI/UX-трек.
- Увімкнення суворих правил складності Detekt (`LongMethod`, `CyclomaticComplexMethod`, `TooManyFunctions`, `MagicNumber`), які масово спрацюють до Етапів 6–7.

### Анти-цілі
- Не маскувати проблеми Detekt створенням baseline-файлу або бездумним `@Suppress(...)`.
- Не змінювати видиму для користувача поведінку екранів (окрім виправлення багу `FLAG_SECURE` та показу реальної `BuildConfig.VERSION_NAME` у Налаштуваннях).
- Не ламати збірку `:app:assembleRelease`, `./gradlew testDebugUnitTest`, `./gradlew detekt` або `./gradlew jacocoRootVerification`.

---

## Обмеження

- Зберігаємо поточну структуру модулів (`:app`, `:core:*`, `:feature:*`) без додавання нових залежностей між модулями.
- Версія Detekt залишається `2.0.0-alpha.8` (як у `gradle/libs.versions.toml`).
- Для логування використовується виключно `AppLogger` із `:core:common` (`android.util.Log` заборонений правилом `ForbiddenImport`).

---

## Що залишається на етап планування / виконавцю

- Перевірити точні назви правил у Detekt `2.0.0-alpha.8` (частина правил у 2.0 може мати оновлені імена або секції — якщо правило перейменоване, використати актуальну назву Detekt 2.0).
- Для `MainActivity.kt` (`transitionSpec`): перевірити, який саме тип має `initialState.key` / `targetState.key` у Navigation 3 (`1.2.0`) і як коректно зіставляти його з `BottomTab` (включно з `Route.CalendarRoot(eventId != null)`).
- Під час виправлення `ImplicitDefaultLocale` (якщо є форматування чисел/дат через `String.format`) — обрати `Locale.US` для технічних/API-рядків або `Locale.getDefault()` для UI-рядків залежно від контексту.
- Зробити фінальну верифікацію повним прогоном `./gradlew detekt testDebugUnitTest jacocoRootVerification assembleDebug`.
