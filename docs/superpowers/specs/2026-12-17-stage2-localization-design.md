# Етап 2: Прибирання хардкоду ресурсів та повна локалізація (`uk` / `en`) — Дизайн

**Дата:** 2026-12-17  
**Розмір:** проєкт (Етап 2 із 4-етапного плану закриття технічних прогалин Android-клієнта `front/`)

---

## Мета та навіщо це потрібно

Забезпечити коректну двомовну підтримку (`en` за замовчуванням у `values/`, `uk` у `values-uk/`) в усіх шарах додатку CuraKid (`app`, `core:ui`, `core:data`, `core:domain`, `feature:*`) без витоку захардкоджених українських рядків в англійській локалі.

## Цілі, не-цілі та анти-цілі

**Цілі:**
1. **`app`:** перевести `values/strings.xml` на англійську, додати `values-uk/strings.xml`; винести хардкод із `BottomTab` (`NavDestination.kt`), `AppScaffoldBars.kt` та `CurakidFirebaseMessagingService.kt` у `strings.xml`.
2. **`core:ui`:** перевести `DateTimeUtils` з жорстко зашитої `Locale.forLanguageTag("uk")` на динамічну `Locale.getDefault()` (через функції, щоб зміна локалі підхоплювалась без перезапуску); винести одиниці виміру та відсутні UI-рядки.
3. **`core:data`:** додати `values/strings.xml` (EN) та `values-uk/strings.xml` (UK) для каналів сповіщень і fallback-заголовків (`EventAlarmReceiver`, `EventNotificationWorker`); прибрати захардкоджені українські повідомлення з `SafeApiCall`, `ChatRepositoryImpl` та `AiRepositoryImpl`, використовуючи типізовані `DomainError` або нейтральні/ресурсні повідомлення.
4. **`core:domain`:** прибрати хардкод українських рядків із `RegisterUseCase`, `UiState.errorMessage` та `ChatMessage` (дефолтний статус), щоб UI рендерив локалізовані ресурси (`R.string.*` / `DomainError.toMessageRes()`).
5. **`feature:*`:** винести всі продакшн-рядки з `ChatMessageList.kt`, `MedicalCategory.kt`, `MedicalPickerModal.kt`, `BiometricHelper.kt`, `AddChildScreen.kt`, `MeasurementDetailsCard.kt` та `ForgotPasswordViewModel.kt` у відповідні `values/strings.xml` + `values-uk/strings.xml` (з 100% паритетом ключів).

**Не-цілі:**
- `@Preview`-функції (`CalendarScreen`, `ChatScreen`, `LoginScreen`, `SignUpScreen`) не локалізуються, оскільки не потрапляють у продакшн-код.
- Переклад медичних довідників, що приходять динамічно з бекенду (вони локалізуються на стороні сервера).

**Анти-цілі:**
- Не змінювати існуючі значення `MedicalCategory` у базі/API, якщо сервер очікує конкретні ключі/рядки — потрібно перевірити, що саме зберігається у `Child.allergies` / `chronicDiseases` / `pastDiseases` / `specialFeatures` перед заміною на `@StringRes`.
- Не залишати розсинхронізованих ключів між `values/strings.xml` і `values-uk/strings.xml`.

## Обмеження

- Модуль `:core:domain` — чистий Kotlin/JVM без залежності на Android `Context`/`R.string`.
- Усі існуючі юніт-тести (`DateTimeUtilsTest`, `DomainErrorTest`, `SafeApiCallTest`, `ProfileViewModelTest` тощо) мають залишатися зеленими.

## Розглянуті підходи

### Підхід 1: Тільки UI-модулі (`app`, `core:ui`, `feature:*`)
- Локалізувати лише навігацію, екрани та `DateTimeUtils`, залишивши `core:data` та `core:domain` без змін.
- **Трейдоф:** в англійській локалі системні сповіщення та fallback-помилки мережі/реєстрації залишаться українською.

### Підхід 2: Повна локалізація всього додатку *(обрано)*
- Локалізувати всі 5 шарів (`app`, `core:ui`, `core:data`, `core:domain`, `feature:*`).
- Для `SafeApiCall` / `ChatRepositoryImpl` / `RegisterUseCase`: помилки повертають `DomainError` із нейтральним технічним fallback-текстом (або `extractedMessage` від сервера), а UI відображає `DomainError.toMessageRes()` / `UiText.StringResource`.
- Для `core:data` (`EventAlarmReceiver`, `EventNotificationWorker`): використовувати `context.getString(R.string.*)` із нового `core/data/src/main/res/values*/strings.xml`.
- **Чому обрано:** гарантує повну англомовну та україномовну версію без змішаних мов у жодному сценарії.

## Що залишається на етап планування

- Перевірити формат даних `MedicalCategory` (чи передаються локалізовані рядки на бекенд як текст, чи потрібні стабільні коди/ключі + `@StringRes` для UI).
- Розбити реалізацію на незалежні завдання по модулях (`app`, `core:ui`, `core:data` + `core:domain`, `feature:chat` + `feature:development` + `feature:sign-up`, `feature:profile`) із перевіркою паритету ключів `values/` ↔ `values-uk/` та прогоном тестів.
