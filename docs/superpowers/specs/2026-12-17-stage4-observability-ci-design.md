# Етап 4: Якість коду, CI та спостережуваність — Дизайн

**Дата:** 2026-12-17  
**Розмір:** проєкт (Етап 4 із 4-етапного плану закриття технічних прогалин Android-клієнта `front/`)

---

## Мета та навіщо це потрібно

Закрити прогалини спостережуваності та автоматизованого контролю якості в `front/`:
- Ізолювати логування за власним фасадом `AppLogger` + `LogSink` у `:core:common`, щоб уникнути прив'язки модулів до конкретної бібліотеки (Timber сьогодні, легка заміна в майбутньому), вимкнути `d`/`i` логи в release і не світити чутливі дані.
- Підключити Firebase Crashlytics у release-збірці через `Timber` (`ReleaseTree`) для збору крашів і `AppLogger.e(...)` винятків.
- Додати статичний аналіз (Detekt) та верифікацію мінімального порогу Jacoco в Gradle і CI (`ci.yml`).

## Цілі, не-цілі та анти-цілі

**Цілі:**
1. **Абстракція логування (`:core:common`):**
   - `LogLevel` (`DEBUG`, `INFO`, `WARN`, `ERROR`), інтерфейс `LogSink`, і фасад `AppLogger` із методами `d`, `i`, `w`, `e` та `install(sink: LogSink)` / `reset()`.
   - У `src/main` усіх модулів (`app`, `core:*`, `feature:*`) замінити всі 21 використання `android.util.Log` на `AppLogger`.
2. **Timber + Firebase Crashlytics (`:app`):**
   - Підключити `timber` і `firebase-crashlytics` (через `firebase-bom` і плагін `com.google.firebase.crashlytics`).
   - Створити `TimberLogSink` + `ReleaseTree` (у debug: `Timber.DebugTree()`; у release: ігнорує `DEBUG`/`INFO`, а `ERROR` із `Throwable` відправляє у `FirebaseCrashlytics.getInstance().recordException(throwable)`).
   - Ініціалізувати `AppLogger.install(TimberLogSink(...))` у `CuraKidApplication.onCreate()`.
3. **Статичний аналіз та Jacoco-пороги (`build.gradle.kts`, `ci.yml`):**
   - Підключити **Detekt** на рівні root `build.gradle.kts` із конфігом `config/detekt/detekt.yml` (включно з правилами на заборону `android.util.Log` та `!!` у новому коді).
   - Додати `jacocoRootVerification` (`JacocoCoverageVerification`) у root `build.gradle.kts` з реалістичним мінімальним порогом покриття.
   - Оновити `.github/workflows/ci.yml`: додати крок `./gradlew detekt --no-daemon` та `./gradlew jacocoRootVerification --no-daemon`.

**Не-цілі:**
- Переписування існуючих файлів під стилістичні правила Detekt, не пов'язані з реальними ризиками (для існуючого коду — baseline або збалансовані пороги в `detekt.yml`).
- Підключення сторонніх APM/Sentry.

**Анти-цілі:**
- Не допускати витоку `DEBUG`/`INFO` логів або токенів/PII у `Logcat` чи Crashlytics у release-збірках.
- Не ламати `:app:assembleRelease` або `./gradlew testDebugUnitTest` у CI.

## Обмеження

- `:core:common` не повинен залежати від Timber чи Firebase (залишається чистим від конкретної реалізації логера).
- Усі існуючі тести + нові тести на `AppLogger` та `ReleaseTree` мають бути зеленими.

## Що залишається на етап планування

- Перевірити сумісність версій `detekt` та `firebase-crashlytics-gradle` з `agp = 9.5.0` і `kotlin = 2.4.21`.
- Виміряти поточний % покриття `jacocoRootReport`, щоб виставити реалістичний, але корисний поріг у `jacocoRootVerification`.
