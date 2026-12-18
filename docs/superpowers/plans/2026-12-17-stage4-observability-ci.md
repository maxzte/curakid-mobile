# Stage 4: Якість коду, CI та спостережуваність Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ізолювати логування за власним фасадом `AppLogger` + `LogSink` у `:core:common`, підключити Timber + Firebase Crashlytics у `:app`, налаштувати Detekt і пороги Jacoco в Gradle та оновити `.github/workflows/ci.yml`.

**Architecture:** Модуль `:core:common` надає `LogLevel`, `LogSink` і потокобезпечний фасад `AppLogger` без залежностей на Timber/Firebase. У `:app` створюється `TimberLogSink` і `ReleaseTree` (у release глушить `DEBUG`/`INFO`, а `ERROR` з `Throwable` шле у `FirebaseCrashlytics`), ініціалізований у `CuraKidApplication.onCreate()`. Root `build.gradle.kts` додає Detekt (з `detekt.yml` + baseline при потребі) і `jacocoRootVerification`.

**Tech Stack:** Kotlin 2.4, Timber, Firebase Crashlytics, Detekt, Jacoco 0.8.14, GitHub Actions.

**Spec:** [2026-12-17-stage4-observability-ci-design.md](file:///Users/lozovskyi/study/diploma/dev/front/docs/superpowers/specs/2026-12-17-stage4-observability-ci-design.md)

## Global Constraints

- `:core:common` не повинен залежати від Timber чи Firebase.
- У release-збірці `DEBUG`/`INFO` логи не потрапляють у `Logcat` чи Crashlytics.
- У `src/main` не повинно залишатися жодного `android.util.Log`.
- Існуючі тести + `:app:assembleRelease` (перевіримо хоча б `:app:compileReleaseKotlin` / `:app:lint` або `assembleRelease`) мають працювати без збоїв.

## Review Focus

- `AppLogger` потокобезпечно делегує в поточний `LogSink` (за замовчуванням безпечний no-op для pure-JVM тестів, або `AndroidLogSink` при установці), і `install(sink)` / `reset()` дозволяють повну ізоляцію в тестах.
- `ReleaseTree` у `TimberLogSink` ігнорує `Log.VERBOSE`, `Log.DEBUG`, `Log.INFO` (`isLoggable` повертає `false` для `priority < Log.WARN`) і пересилає `Log.ERROR` із `Throwable` у `FirebaseCrashlytics` (без передачі PII/сирих тіл повідомлень при `DEBUG`/`INFO`).
- Усі 21 файл у `src/main` переведені з `android.util.Log` на `AppLogger` (`grep -rn "android.util.Log" app/src/main core/*/src/main feature/*/src/main` повертає 0 збігів).
- `detekt` запускається без помилок на всіх модулях.
- `jacocoRootVerification` виконується і проходить на поточному проєкті, а `ci.yml` запускає `detekt` і `jacocoRootVerification`.

---

### Task 1: Додати `AppLogger` і `LogSink` у `:core:common`

**Files:**
- Create: `front/core/common/src/main/java/com/misterio/curakid/core/common/log/AppLogger.kt`
- Test: `front/core/common/src/test/java/com/misterio/curakid/core/common/log/AppLoggerTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  enum class LogLevel { DEBUG, INFO, WARN, ERROR }
  fun interface LogSink {
      fun log(level: LogLevel, tag: String, message: String, throwable: Throwable?)
  }
  object AppLogger {
      fun install(sink: LogSink)
      fun reset()
      fun d(tag: String, message: String)
      fun i(tag: String, message: String)
      fun w(tag: String, message: String, throwable: Throwable? = null)
      fun e(tag: String, message: String, throwable: Throwable? = null)
  }
  ```

- [ ] **Step 1: Write the failing test `AppLoggerTest.kt`**

Перевірити: делегування `d`/`i`/`w`/`e` у `LogSink` з точними `LogLevel`, `tag`, `message`, `throwable`, а також `reset()`.

- [ ] **Step 2: Run `:core:common:testDebugUnitTest` to verify RED**

Run (from `front/`): `./gradlew :core:common:testDebugUnitTest --tests "com.misterio.curakid.core.common.log.AppLoggerTest" --no-daemon`
Expected: FAIL (`Unresolved reference 'AppLogger'`).

- [ ] **Step 3: Implement `AppLogger.kt`**

Реалізувати `@Volatile private var sink: LogSink = NoOpLogSink` (у `LogSink`), `install(sink: LogSink)`, `reset()`, `d`, `i`, `w`, `e`.

- [ ] **Step 4: Run `:core:common:testDebugUnitTest` to verify GREEN**

Run (from `front/`): `./gradlew :core:common:testDebugUnitTest --no-daemon`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git -C front add core/common/src/main/java/com/misterio/curakid/core/common/log/AppLogger.kt core/common/src/test/java/com/misterio/curakid/core/common/log/AppLoggerTest.kt
git -C front commit -m "feat(common): add AppLogger and LogSink abstraction"
```

---

### Task 2: Замінити всі `android.util.Log` у `src/main` на `AppLogger`

**Files:**
- Modify (21 files): `MainViewModel.kt`, `Navigator.kt`, `TokenManager.kt`, `AppDataStore.kt`, `MeasurementRepositoryImpl.kt`, `AuthRepositoryImpl.kt`, `AssessmentRepositoryImpl.kt`, `ChildRepositoryImpl.kt`, `EventRepositoryImpl.kt`, `DevelopmentRepositoryImpl.kt`, `VaccineRepositoryImpl.kt`, `SyncWorker.kt`, `AuthInterceptor.kt`, `TokenAuthenticator.kt`, `CalendarViewModel.kt`, `ChatViewModel.kt`, `DevelopmentViewModel.kt`, `GrowthChartCard.kt`, `HomeViewModel.kt`, `VaccineDetailsViewModel.kt`, `ProfileViewModel.kt`

- [ ] **Step 1: Replace `android.util.Log` with `AppLogger` across all 21 files**

Замінити `import android.util.Log` на `import com.misterio.curakid.core.common.log.AppLogger` та `Log.d`/`Log.i`/`Log.w`/`Log.e` на `AppLogger.d`/`AppLogger.i`/`AppLogger.w`/`AppLogger.e` (за потреби додати `implementation(projects.core.common)` у модулі, де його ще немає, напр. `core:network` або `feature:*` — перевірити при компіляції).

- [ ] **Step 2: Verify zero `android.util.Log` in `src/main` and run tests**

Run (from `front/`):
- `grep -rn "android.util.Log" app/src/main core/*/src/main feature/*/src/main --include="*.kt" || true`
- `./gradlew testDebugUnitTest --no-daemon`
Expected: 0 matches; all unit tests PASS.

- [ ] **Step 3: Commit**

```bash
git -C front add app/src/main core/*/src/main feature/*/src/main
git -C front commit -m "refactor(logging): migrate all android.util.Log usages to AppLogger"
```

---

### Task 3: Підключити Timber + Firebase Crashlytics у `:app`

**Files:**
- Modify: `front/gradle/libs.versions.toml`
- Modify: `front/build.gradle.kts`
- Modify: `front/app/build.gradle.kts`
- Create: `front/app/src/main/java/com/misterio/curakid/logging/TimberLogSink.kt`
- Modify: `front/app/src/main/java/com/misterio/curakid/CuraKidApplication.kt`
- Test: `front/app/src/test/java/com/misterio/curakid/logging/ReleaseTreeTest.kt`

- [ ] **Step 1: Add `timber`, `firebase-crashlytics` library + plugin to `libs.versions.toml`, root `build.gradle.kts`, and `app/build.gradle.kts`**

Додати `timber = "5.0.1"`, `firebaseCrashlyticsGradle = "3.0.3"`, `firebase-crashlytics = { group = "com.google.firebase", name = "firebase-crashlytics" }`, плагін `firebase-crashlytics = { id = "com.google.firebase.crashlytics", version.ref = "firebaseCrashlyticsGradle" }`. Увімкнути `buildConfig = true` в `app/build.gradle.kts` (для `BuildConfig.DEBUG`).

- [ ] **Step 2: Write `ReleaseTreeTest.kt` (RED)**

Перевірити, що `ReleaseTree` відхиляє `Log.VERBOSE`, `Log.DEBUG`, `Log.INFO`, пропускає `Log.WARN`/`Log.ERROR`, та при `Log.ERROR` із `Throwable` викликає переданий `crashReporter(throwable)` callback (у продакшні це `FirebaseCrashlytics.getInstance()::recordException`).

- [ ] **Step 3: Implement `TimberLogSink.kt` and wire into `CuraKidApplication.onCreate()`**

1. `ReleaseTree(private val recordException: (Throwable) -> Unit)` наслідує `Timber.Tree()`, перевизначає `isLoggable(tag: String?, priority: Int) = priority >= Log.WARN`, а в `log(priority, tag, message, t)` при `priority == Log.ERROR && t != null` викликає `recordException(t)`.
2. `TimberLogSink : LogSink` делегує `LogLevel` у `Timber.tag(tag).d/i/w/e(...)`.
3. `CuraKidApplication.onCreate()`: якщо `BuildConfig.DEBUG`, `Timber.plant(Timber.DebugTree())`, інакше `Timber.plant(ReleaseTree { FirebaseCrashlytics.getInstance().recordException(it) })`, і `AppLogger.install(TimberLogSink())`.

- [ ] **Step 4: Run `:app:testDebugUnitTest` to verify GREEN**

Run (from `front/`): `./gradlew :app:testDebugUnitTest --no-daemon`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git -C front add gradle/libs.versions.toml build.gradle.kts app/build.gradle.kts app/src/main/java/com/misterio/curakid/logging/TimberLogSink.kt app/src/main/java/com/misterio/curakid/CuraKidApplication.kt app/src/test/java/com/misterio/curakid/logging/ReleaseTreeTest.kt
git -C front commit -m "feat(observability): wire Timber and Firebase Crashlytics via AppLogger sink"
```

---

### Task 4: Налаштувати Detekt (`config/detekt/detekt.yml`)

**Files:**
- Modify: `front/gradle/libs.versions.toml`
- Modify: `front/build.gradle.kts`
- Create: `front/config/detekt/detekt.yml`

- [ ] **Step 1: Add Detekt plugin to `libs.versions.toml` and `build.gradle.kts` (`subprojects`)**

Підключити `io.gitlab.arturbosch.detekt` (`1.23.8`), налаштувати `config.setFrom(rootProject.files("config/detekt/detekt.yml"))` та `buildUponDefaultConfig = true`.

- [ ] **Step 2: Create `config/detekt/detekt.yml` and run `./gradlew detekt --no-daemon`**

Увімкнути `ForbiddenImport` (заборона `android.util.Log` у `src/main`), `UnsafeCallOnNullableType` (заборона `!!`), і збалансувати/відфільтрувати `test` / занадто шумні правила (або згенерувати baseline для pre-existing зауважень, щоб `detekt` проходив чисто).

- [ ] **Step 3: Commit**

```bash
git -C front add gradle/libs.versions.toml build.gradle.kts config/detekt/detekt.yml
git -C front commit -m "chore(quality): configure Detekt static analysis across modules"
```

---

### Task 5: Налаштувати `jacocoRootVerification`, оновити `ci.yml` та фінальна верифікація

**Files:**
- Modify: `front/build.gradle.kts`
- Modify: `front/.github/workflows/ci.yml`

- [ ] **Step 1: Add `jacocoRootVerification` task in `front/build.gradle.kts`**

Виміряти фактичний % покриття з `jacocoRootReport` XML, налаштувати `JacocoCoverageVerification` (`jacocoRootVerification`, `dependsOn("jacocoRootReport")`) з реалістичним мінімальним порогом (`INSTRUCTION` або `LINE` counter `minimum`, нижчим або рівним фактичному з невеликим запасом).

- [ ] **Step 2: Update `front/.github/workflows/ci.yml`**

Додати крок `Run Detekt` (`./gradlew detekt --no-daemon`) і замінити або доповнити Jacoco крок викликом `./gradlew jacocoRootVerification --no-daemon`.

- [ ] **Step 3: Run full verification (`detekt`, `jacocoRootVerification`, `:app:compileDebugAndroidTestKotlin`, `testDebugUnitTest`, `:core:domain:test`)**

Run (from `front/`):
`./gradlew detekt jacocoRootVerification :app:compileDebugAndroidTestKotlin --no-daemon`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git -C front add build.gradle.kts .github/workflows/ci.yml
git -C front commit -m "ci(quality): add Detekt and Jacoco coverage verification to Gradle and CI"
```
