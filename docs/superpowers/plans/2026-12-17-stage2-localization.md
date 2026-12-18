# Stage 2: Прибирання хардкоду ресурсів та повна локалізація (`uk` / `en`) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Прибрати всі захардкоджені українські рядки та жорстку українську локаль з продакшн-коду всіх модулів (`app`, `core:ui`, `core:data`, `core:domain`, `feature:*`) і забезпечити 100% паритет між `values/strings.xml` (EN) та `values-uk/strings.xml` (UK).

**Architecture:** Усі UI-тексти, назви вкладок навігації, канали сповіщень, медичні категорії та одиниці виміру виносяться в `values/strings.xml` (EN) і `values-uk/strings.xml` (UK). `DateTimeUtils` переходить на динамічний `Locale.getDefault()`, а `core:domain` / `core:data` використовують типізовані `DomainError` та нейтральні технічні повідомлення замість хардкоду українською, щоб UI рендерив локалізовані `R.string.*`.

**Tech Stack:** Android Resources (`strings.xml`, `string-array`), Jetpack Compose (`stringResource`), Kotlin (`java.time.format.DateTimeFormatter`, `Locale.getDefault()`), JUnit 4.

**Spec:** [2026-12-17-stage2-localization-design.md](file:///Users/lozovskyi/study/diploma/dev/front/docs/superpowers/specs/2026-12-17-stage2-localization-design.md)

## Global Constraints

- Модуль `:core:domain` не залежить від Android SDK (`Context` / `R.string`).
- `@Preview`-функції не змінюються.
- У кожному модулі з ресурсами ключі в `values/strings.xml` (EN) і `values-uk/strings.xml` (UK) мають співпадати на 100%.
- Не ламати існуючі контракти тестів (`DomainErrorTest`, `SafeApiCallTest`, `MedicalCategoryTest`, `DateTimeUtilsTest`).

## Review Focus

- У `app/src/main/res/values/strings.xml` усі рядки англійською, а в `app/src/main/res/values-uk/strings.xml` — українською (зараз у `app/values/strings.xml` помилково лежить українська).
- `DateTimeUtils` використовує `Locale.getDefault()` у момент виклику (не кешує `Locale` у `val` при ініціалізації об'єкта), тому зміна мови в системі одразу оновлює формат дат.
- У `core:data` та `core:domain` не лишається жодного захардкодженого кириличного рядка в `src/main`.
- `MedicalCategory` зберігає сумісність `Child.getMedicalItems` / `withMedicalItems` і `MedicalCategoryTest` лишається зеленим.
- Автоматична перевірка паритету ключів `values/` ↔ `values-uk/` у всіх модулях проходить з 0 розбіжностями, а пошук кириличних рядків у `src/main` (поза `@Preview`) повертає 0 збігів.

---

### Task 1: Локалізація модуля `app` (`values/` EN + `values-uk/` UK)

**Files:**
- Modify: `front/app/src/main/res/values/strings.xml`
- Create: `front/app/src/main/res/values-uk/strings.xml`
- Modify: `front/app/src/main/java/com/misterio/curakid/NavDestination.kt:87-96`
- Modify: `front/app/src/main/java/com/misterio/curakid/AppScaffoldBars.kt:101-106,340-353`
- Modify: `front/app/src/main/java/com/misterio/curakid/notification/CurakidFirebaseMessagingService.kt:116-123`

- [ ] **Step 1: Update `app/src/main/res/values/strings.xml` (EN) and create `values-uk/strings.xml` (UK)**

Додати ключі: `app_name`, `profile`, `offline_mode`, `offline_mode_desc`, `syncing_with_server`, `nav_home`, `nav_calendar`, `nav_growth`, `nav_profile`, `fcm_channel_name`, `fcm_channel_description`.
У `values/strings.xml` — англійські значення; у `values-uk/strings.xml` — українські.

- [ ] **Step 2: Replace hardcoded strings in `NavDestination.kt`, `AppScaffoldBars.kt`, `CurakidFirebaseMessagingService.kt`**

1. `BottomTab` у `NavDestination.kt`: замінити `val label: String` на `@StringRes val labelRes: Int` (`R.string.nav_home`, `R.string.nav_calendar`, `R.string.nav_growth`, `R.string.nav_profile`).
2. `AppScaffoldBars.kt`: у `OfflineBanner` замінити `"Синхронізація даних з сервером..."` на `stringResource(R.string.syncing_with_server)`; у `BottomNavItem` замінити `tab.label` на `stringResource(tab.labelRes)`.
3. `CurakidFirebaseMessagingService.kt`: замінити `"CuraKid Notifications"` і `"Сповіщення про вакцинацію, огляди та аналізи CuraKid"` на `getString(R.string.fcm_channel_name)` і `getString(R.string.fcm_channel_description)`.

- [ ] **Step 3: Build/test `:app:testDebugUnitTest`**

Run (from `front/`): `./gradlew :app:testDebugUnitTest --no-daemon`
Expected: PASS.

- [ ] **Step 4: Commit**

```bash
git -C front add app/src/main/res/values/strings.xml app/src/main/res/values-uk/strings.xml app/src/main/java/com/misterio/curakid/NavDestination.kt app/src/main/java/com/misterio/curakid/AppScaffoldBars.kt app/src/main/java/com/misterio/curakid/notification/CurakidFirebaseMessagingService.kt
git -C front commit -m "feat(i18n): localize app module navigation, sync banner, and FCM channel"
```

---

### Task 2: Динамічна локаль у `DateTimeUtils` (`core:ui`)

**Files:**
- Modify: `front/core/ui/src/main/java/com/misterio/core/ui/DateTimeUtils.kt:9-75`
- Modify: `front/core/ui/src/main/res/values/strings.xml`
- Modify: `front/core/ui/src/main/res/values-uk/strings.xml`
- Modify: `front/core/ui/src/test/java/com/misterio/core/ui/DateTimeUtilsTest.kt`

- [ ] **Step 1: Write failing test in `DateTimeUtilsTest.kt` for dynamic `Locale.getDefault()` (EN & UK)**

Додати тести з перемиканням `Locale.setDefault(Locale.ENGLISH)` vs `Locale.forLanguageTag("uk")` (з відновленням дефолтної локалі в `@After`), перевіряючи `toDayMonth()` та `toMonthYear()` для обох мов, і передачу одиниць у `formatAgeDetailed`.

- [ ] **Step 2: Run `:core:ui:testDebugUnitTest` to verify RED**

Run (from `front/`): `./gradlew :core:ui:testDebugUnitTest --tests "com.misterio.core.ui.DateTimeUtilsTest" --no-daemon`
Expected: FAIL (бо `DateTimeUtils` жорстко використовує `UKRAINIAN_LOCALE`).

- [ ] **Step 3: Update `DateTimeUtils.kt` and `core:ui` `strings.xml`**

1. У `DateTimeUtils.kt`: прибрати `UKRAINIAN_LOCALE`; створювати `DateTimeFormatter.ofPattern(..., Locale.getDefault())` динамічно у функціях форматування (`formatDateTime`, `formatCompactDateTime`, `formatDate`, `formatMediumDate`, `formatDayMonth`, `formatShortDate`, `formatMonthYear`), і використовувати `Locale.getDefault()` у `titlecase(...)`.
2. Додати `unit_months_short` (`mo` / `міс`) і `unit_days_short` (`d` / `дн`) у `core:ui` `values/strings.xml` та `values-uk/strings.xml`.
3. У `DateTimeUtils.formatAgeDetailed(months, days, monthsUnit = "міс", daysUnit = "дн")` додати параметри з дефолтами або `@Composable fun formatAgeDetailed(months: Int, days: Int): String`, що підтягує `stringResource(R.string.unit_months_short)` і `stringResource(R.string.unit_days_short)`.

- [ ] **Step 4: Run `:core:ui:testDebugUnitTest` to verify GREEN**

Run (from `front/`): `./gradlew :core:ui:testDebugUnitTest --no-daemon`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git -C front add core/ui/src/main/java/com/misterio/core/ui/DateTimeUtils.kt core/ui/src/main/res/values/strings.xml core/ui/src/main/res/values-uk/strings.xml core/ui/src/test/java/com/misterio/core/ui/DateTimeUtilsTest.kt
git -C front commit -m "feat(i18n): use dynamic Locale.getDefault() in DateTimeUtils"
```

---

### Task 3: Прибрати хардкод із `core:data` та `core:domain`

**Files:**
- Create: `front/core/data/src/main/res/values/strings.xml`
- Create: `front/core/data/src/main/res/values-uk/strings.xml`
- Modify: `front/core/data/src/main/java/com/misterio/core/data/receiver/EventAlarmReceiver.kt:26,48,51`
- Modify: `front/core/data/src/main/java/com/misterio/core/data/worker/EventNotificationWorker.kt:31,45`
- Modify: `front/core/data/src/main/java/com/misterio/core/data/util/SafeApiCall.kt:29,61-68`
- Modify: `front/core/data/src/main/java/com/misterio/core/data/repository/ChatRepositoryImpl.kt:126,166-172`
- Modify: `front/core/data/src/main/java/com/misterio/core/data/repository/AiRepositoryImpl.kt:60`
- Modify: `front/core/domain/src/main/java/com/misterio/core/domain/UiState.kt:15`
- Modify: `front/core/domain/src/main/java/com/misterio/core/domain/model/Chat.kt:20`
- Modify: `front/core/domain/src/main/java/com/misterio/core/domain/usecase/RegisterUseCase.kt:14,17`

- [ ] **Step 1: Create `core/data` `values/strings.xml` (EN) and `values-uk/strings.xml` (UK)**

Додати ключі `event_default_title`, `event_reminder_channel_name`, `event_reminder_channel_description` і використати `context.getString(...)` / `applicationContext.getString(...)` в `EventAlarmReceiver.kt` і `EventNotificationWorker.kt`.

- [ ] **Step 2: Replace hardcoded Ukrainian messages in `core:data` & `core:domain` with neutral English defaults / `DomainError`**

1. `SafeApiCall.kt`: замінити українські дефолти (`"Час очікування..."`, `"Некоректний запит"`, тощо) на стандартні англійські дефолти `DomainError` (або `DomainError.*(extractedMessage ?: ...)` без кирилиці — UI все одно рендерить `DomainError.toMessageRes()`).
2. `ChatRepositoryImpl.kt`:
   - Line 126: `metaObj.optString("statusMessage", "")` (порожній рядок — UI покаже локалізований дефолт).
   - Lines 166-172: нейтральні англійські повідомлення у `DomainError.*`.
3. `AiRepositoryImpl.kt`: `"Report $reportId timed out"` замість кирилиці.
4. `UiState.kt`: `error.message ?: "An error occurred"`.
5. `Chat.kt`: `val statusMessage: String = ""`.
6. `RegisterUseCase.kt`: `"Terms of service must be accepted"` та `"Invalid email format"` (або `DomainError.BadRequestError(...)`).

- [ ] **Step 3: Run `:core:domain:test` and `:core:data:testDebugUnitTest`**

Run (from `front/`): `./gradlew :core:domain:test :core:data:testDebugUnitTest --no-daemon`
Expected: PASS.

- [ ] **Step 4: Commit**

```bash
git -C front add core/data/src/main/res core/data/src/main/java core/domain/src/main/java
git -C front commit -m "feat(i18n): localize core:data notifications and remove hardcoded Ukrainian in core:data/core:domain"
```

---

### Task 4: Локалізація `feature:chat`, `feature:development` та `feature:sign-up`

**Files:**
- Modify: `front/feature/chat/src/main/res/values/strings.xml` & `values-uk/strings.xml`
- Modify: `front/feature/chat/src/main/java/com/misterio/curakid/feature/chat/ChatMessageList.kt:132,165,184,236`
- Modify: `front/feature/development/src/main/res/values/strings.xml` & `values-uk/strings.xml`
- Modify: `front/feature/development/src/main/java/com/misterio/curakid/feature/development/MeasurementDetailsCard.kt:56,65,66,70`
- Modify: `front/feature/sign-up/src/main/java/com/misterio/curakid/feature/signup/ForgotPasswordViewModel.kt:42,57`

- [ ] **Step 1: Localize `feature:chat` (`ChatMessageList.kt`)**

Додати в `feature/chat` `values/` + `values-uk/` ключі: `chat_suggested_prompts_title`, `chat_urgency_emergency_alert`, `chat_urgency_red_flag_alert`, `chat_clinical_sources_title` і замінити в `ChatMessageList.kt` через `stringResource(...)`.

- [ ] **Step 2: Localize `feature:development` (`MeasurementDetailsCard.kt`) & `feature:sign-up` (`ForgotPasswordViewModel.kt`)**

1. У `feature/development` `values/` + `values-uk/` додати `unit_kg` (`kg` / `кг`) і `unit_cm` (`cm` / `см`) та використати `stringResource(...)` у `MeasurementDetailsCard.kt` (і викликати локалізований `DateTimeUtils.formatAgeDetailed` з одиницями з `core:ui`).
2. У `ForgotPasswordViewModel.kt:42,57`: замінити кириличні fallback-повідомлення на нейтральні англійські (`"Failed to request password reset"`, `"Failed to reset password"`), оскільки UI відображає `DomainError.toMessageRes()`.

- [ ] **Step 3: Run tests for `feature:chat`, `feature:development`, `feature:sign-up`**

Run (from `front/`): `./gradlew :feature:chat:testDebugUnitTest :feature:development:testDebugUnitTest :feature:sign-up:testDebugUnitTest --no-daemon`
Expected: PASS.

- [ ] **Step 4: Commit**

```bash
git -C front add feature/chat/src/main feature/development/src/main feature/sign-up/src/main
git -C front commit -m "feat(i18n): localize feature:chat, feature:development units, and sign-up fallbacks"
```

---

### Task 5: Локалізація `feature:profile` та фінальна перевірка паритету й тестів

**Files:**
- Modify: `front/feature/profile/src/main/res/values/strings.xml` & `values-uk/strings.xml`
- Modify: `front/feature/profile/src/main/java/com/misterio/curakid/feature/profile/MedicalCategory.kt:14-71`
- Modify: `front/feature/profile/src/main/java/com/misterio/curakid/feature/profile/MedicalSection.kt:93`
- Modify: `front/feature/profile/src/main/java/com/misterio/curakid/feature/profile/MedicalPickerModal.kt:101,122,172,239`
- Modify: `front/feature/profile/src/main/java/com/misterio/curakid/feature/profile/BiometricHelper.kt:30-32`
- Modify: `front/feature/profile/src/main/java/com/misterio/curakid/feature/profile/PasscodeScreen.kt:73-76`
- Modify: `front/feature/profile/src/main/java/com/misterio/curakid/feature/profile/AddChildScreen.kt:182,217,259`

- [ ] **Step 1: Add strings and `<string-array>` resources to `feature:profile` (`values/` EN and `values-uk/` UK)**

Додати:
- Назви 4 категорій (`medical_category_allergies`, `medical_category_chronic`, `medical_category_past`, `medical_category_features`) + 4 `<string-array>` зі списками підказок (`medical_suggestions_allergies`, `medical_suggestions_chronic`, `medical_suggestions_past`, `medical_suggestions_features`).
- `medical_picker_placeholder` (`Enter name...` / `Введіть назву...`).
- Біометрія: `biometric_prompt_title`, `biometric_prompt_subtitle`, `biometric_prompt_negative`.
- `AddChildScreen`: `add_child_select_birth_date`, `gender_male`, `gender_female`, `add_child_gestational_weeks_error`.

- [ ] **Step 2: Update `MedicalCategory`, `MedicalSection`, `MedicalPickerModal`, `BiometricHelper`/`PasscodeScreen`, `AddChildScreen`**

1. `MedicalCategory`: `@StringRes val titleRes: Int`, `@ArrayRes val suggestionsArrayRes: Int`; у `MedicalSection` та `MedicalPickerModal` використовувати `stringResource(category.titleRes)` та `stringArrayResource(category.suggestionsArrayRes).toList()`.
2. `BiometricHelper.showBiometricPrompt`: прибрати українські дефолти, передавати `stringResource(...)` з `PasscodeScreen.kt`.
3. `AddChildScreen.kt`: замінити `"Оберіть дату народження"`, `"Хлопчик"`/`"Дівчинка"`, `"Введіть коректний тиждень (20-37)"` на `stringResource(...)`.

- [ ] **Step 3: Verify key parity, zero Cyrillic in `src/main` (outside `@Preview`), and run tests**

Run:
1. Python key-parity check across all `values/` ↔ `values-uk/` `strings.xml`.
2. Grep for Cyrillic strings in `src/main` (excluding `@Preview` blocks).
3. `./gradlew :app:testDebugUnitTest :core:ui:testDebugUnitTest :core:domain:test :core:data:testDebugUnitTest :feature:chat:testDebugUnitTest :feature:development:testDebugUnitTest :feature:profile:testDebugUnitTest :feature:sign-up:testDebugUnitTest --no-daemon`
Expected: 0 key mismatches, 0 non-Preview Cyrillic strings, all tests PASS.

- [ ] **Step 4: Commit**

```bash
git -C front add feature/profile/src/main
git -C front commit -m "feat(i18n): localize feature:profile medical categories, biometrics, and child form"
```
