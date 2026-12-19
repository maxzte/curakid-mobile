# План розвитку CuraKid Android (`front/`)

> Поточний стан (після Stage 15, коміт `e6b49b5`):
> - **INSTRUCTION:** `67.45%` (`74,648 / 110,664`, missed: `36,016`)
> - **LINE:** `74.04%` (`9,667 / 13,057`)
> - **BRANCH:** `44.03%` (`2,418 / 5,492`)
> - **JaCoCo floor:** `0.65` (`jacocoRootVerification`)
> - **Якість/безпека:** `detekt`, `lint`, `assembleRelease` зелені; `FLAG_SECURE`, `allowBackup="false"`, `CertificatePinnerFactory`, `SecurityManager` KeyStore recovery налаштовані.

---

## Stage 16 — Покриття тестами до 90% (`INSTRUCTION`)

Щоб підняти покриття з **67.45%** до **90.00%**, потрібно покрити ще ~**24,950 інструкцій** (до ~`99,598 / 110,664`). Поріг `jacocoRootVerification` піднімається поступово на кожному етапі: `0.65 → 0.72 → 0.80 → 0.85 → 0.90`.

### Етап 16.1 (ціль: ~72–75%)
- Добити непокриті гілки існуючих stateless Compose-компонентів:
  - `feature/development`: `ChildDetailsScreenKt`, `GrowthChartCardKt` (режим з нормами та всіма `GrowthChartType`), `PeriodTimelineKt`, `QuizCardKt`, `TransitionDialogsKt`.
  - `feature/home`: `HomeSectionsKt`, `VaccinationDetailScreenKt`, `UpcomingEventsScreenKt`.
  - `feature/profile`: `AddChildScreenKt`, `ProfileScreenKt`, `PasscodeScreenKt`, `SettingsScreenKt`.
  - `feature/sign-up`: `SignUpScreenKt`, `LoginScreenKt`, `ForgotPasswordScreenKt`.
  - `core/ui`: `RulerSliderKt` (drag/gesture гілки, edge cases).
- Покрити решту репозиторіїв, маперів і мережевих/DI-хелперів без зміни production-коду.

### Етап 16.2 (ціль: ~75–82%)
- Unit-тести для ViewModel і state-holders (помилки мережі, retry, порожні стани, offline-first гілки, скасування корутин):
  - `feature/home`, `feature/development`, `feature/calendar`, `feature/profile`, `feature/sign-up`, `feature/chat`.
- Розширити інтеграційні тести Room + `MockWebServer` / SSE на непокриті сценарії конфліктів та часткових відповідей сервера.

### Етап 16.3 (ціль: ~82–90%)
- Декомпозувати Hilt-залежні екрани, виділивши чисті stateless `*Content` composable-функції (мінімальний рефакторинг без зміни поведінки):
  - `CalendarScreenKt`, `EventDetailsSheetKt`
  - `DevelopmentScreenKt`, `HomeScreenKt`, `AiReportScreenKt`, `LegalDocumentScreenKt`
- Покрити тестами навігацію та кореневий каркас `:app`:
  - `AuthNavigationKt`, `EntriesKt`
  - Винесення логіки ініціалізації/станів із `MainActivityKt` для прямого тестування.
- Переглянути `jacoco` exclusions лише для чисто згенерованого/недосяжного коду (не виключати бізнес-логіку чи UI).
- **Критерій завершення:**
  - `./front/gradlew -p front detekt jacocoRootVerification lint assembleRelease --no-daemon` проходить стабільно.
  - `INSTRUCTION >= 90%`, `minimum = "0.90".toBigDecimal()`.

---

## Stage 17 — Шифрування локальної БД Room (`SQLCipher`)

Мета: захистити медичні дані дитини та PII у локальній `AppDatabase` (state at rest) без втрати даних користувача під час оновлення.

### 17.1 Залежності та сумісність
- Отримати явне погодження на додавання production-залежності `net.zetetic:sqlcipher-android` (та сумісного `androidx.sqlite`) у `gradle/libs.versions.toml`.
- Перевірити сумісність версії SQLCipher із поточними Room `2.8.5`, AGP, NDK/16KB page size та `minSdk`.

### 17.2 Управління ключем шифрування
- Генерувати криптографічно стійкий випадковий 32-байтний ключ для БД на першому запуску.
- Зберігати його зашифрованим через `SecurityManager` (Android Keystore AES-GCM).
- Жодних hardcoded ключів, секретів у `BuildConfig` чи логів із passphrase.
- Обробити сценарій пошкодження/втрати Keystore-ключа (безпечне відновлення з ресинхронізацією).

### 17.3 Міграція існуючої незашифрованої БД
- Реалізувати безпечний одноразовий шлях переходу з незашифрованої `AppDatabase` v4 на SQLCipher (`sqlcipher_export` або контрольований re-create із попередньою синхронізацією невідправлених даних).
- Не втрачати `isSynced = false` записи при оновленні.
- Залишити чіткий fallback і телеметрію помилок (без PII).

### 17.4 R8 / ProGuard та релізна конфігурація
- Додати необхідні keep-правила для JNI/нативних класів SQLCipher.
- Перевірити розмір release APK/AAB і стабільність `minifyEnabled = true`.

### 17.5 Тестування та критерій завершення
- Перевірити відкриття БД із правильним/неправильним ключем, CRUD, міграцію зі старої незашифрованої БД.
- Пройти перевірку на емуляторі або фізичному пристрої:
  1. Чисте встановлення + створення зашифрованої БД (переконатися, що файл не читається як звичайний SQLite).
  2. Оновлення поверх незашифрованої версії з наявними локальними даними.
  3. Перезапуск у режимі offline.
- Пройти фінальний гейт: `detekt jacocoRootVerification lint assembleRelease`.
