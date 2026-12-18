# Stage 5: Code Hygiene & Detekt Hardening Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Eliminate concrete correctness bugs (`FLAG_SECURE` startup gap, fragile `.toString()` route matching, hardcoded `"1.0.0"` app version, dead `LaunchedEffect`, swallowed `CancellationException`/exceptions) and harden `config/detekt/detekt.yml` with hygiene rules passing at zero warnings across `front/`.

**Architecture:** Extract pure, unit-testable navigation/security helpers in `:app`, pass `BuildConfig.VERSION_NAME` from `:app` into `:feature:profile` without adding reverse module dependencies, tighten exception handling in coroutine and parser paths, and incrementally enable Detekt 2.0 hygiene rules verified by Gradle and unit tests.

**Tech Stack:** Kotlin 2.4.21, Jetpack Compose, Navigation 3 (`1.2.0`), Hilt, Detekt (`2.0.0-alpha.8`), JUnit 4, MockK, Coroutines Test, JaCoCo.

**Spec:** `docs/superpowers/specs/2026-12-18-stage5-code-hygiene-detekt-design.md`

## Global Constraints

- Preserve existing module boundaries (`:app`, `:core:*`, `:feature:*`) — `:feature:profile` must not depend on `:app`.
- Keep Detekt at version `2.0.0-alpha.8` from `gradle/libs.versions.toml`.
- Use `AppLogger` from `:core:common` for all logging (`android.util.Log` is forbidden by Detekt `ForbiddenImport`).
- Do not create a Detekt baseline file or use blanket `@Suppress(...)` to hide warnings.
- Do not change visible UI behavior except fixing `FLAG_SECURE` and displaying `BuildConfig.VERSION_NAME` in `SettingsScreen`.
- Final verification must keep `./gradlew detekt testDebugUnitTest jacocoRootVerification assembleDebug` green.

## Review Focus

- `startDestination == null` during splash/auth loading: `isSensitiveDestination(null, Route.HomeRoot)` must return `true` (fail-closed) so `FLAG_SECURE` set in `MainActivity.onCreate` is not prematurely cleared before `Route.Passcode` resolves. (Pinned in Task 1)
- Parameterized `Route.CalendarRoot(eventId = UUID.randomUUID())` in `NavDisplay.transitionSpec`: `toBottomTabOrNull()` must still map it to `BottomTab.CALENDAR` instead of falling back to `null` as `.toString()` comparison would. (Pinned in Task 1)
- `BootCompletedReceiver` coroutine cancellation: when `eventDao.getAllActiveEvents().first()` throws `CancellationException`, it must rethrow `CancellationException` and still call `pendingResult.finish()` in `finally`. (Pinned in Task 3)
- `SettingsScreen` version display with custom `versionName` (e.g. `"1.0"` or `"2.1.3-beta"`): `SettingsScreen` must render the passed `appVersion` parameter instead of any hardcoded `"1.0.0"`. (Pinned in Task 2)
- Detekt `ImplicitDefaultLocale` fixes: formatting used for API/technical strings must use `Locale.US`, while user-facing UI strings must use `Locale.getDefault()` so Ukrainian/English locale formatting does not break. (Verified in Task 4)

---

### Task 1: Fix `FLAG_SECURE` and type-safe `BottomTab` route matching in `:app`

**Files:**
- Modify: `app/src/main/java/com/misterio/curakid/NavDestination.kt`
- Modify: `app/src/main/java/com/misterio/curakid/MainActivity.kt:198-211,336-353`
- Create: `app/src/test/java/com/misterio/curakid/MainNavigationSecurityAndTabsTest.kt`

**Interfaces:**
- Consumes: `Route`, `BottomTab` (`app/src/main/java/com/misterio/curakid/NavDestination.kt`), `androidx.navigation3.runtime.NavKey`
- Produces:
  - `internal fun isSensitiveDestination(startDestination: Route?, currentEntry: NavKey?): Boolean` in `com.misterio.curakid`
  - `internal fun NavKey?.toBottomTabOrNull(): BottomTab?` in `com.misterio.curakid`

- [ ] **Step 1: Write the failing unit tests**

Create `app/src/test/java/com/misterio/curakid/MainNavigationSecurityAndTabsTest.kt`:

```kotlin
package com.misterio.curakid

import com.misterio.curakid.core.common.PasscodeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class MainNavigationSecurityAndTabsTest {

    @Test
    fun `isSensitiveDestination returns true when startDestination is null (fail-closed)`() {
        assertTrue(isSensitiveDestination(startDestination = null, currentEntry = Route.HomeRoot))
        assertTrue(isSensitiveDestination(startDestination = null, currentEntry = null))
    }

    @Test
    fun `isSensitiveDestination returns true when startDestination is Passcode`() {
        assertTrue(
            isSensitiveDestination(
                startDestination = Route.Passcode(PasscodeMode.UNLOCK),
                currentEntry = Route.HomeRoot
            )
        )
    }

    @Test
    fun `isSensitiveDestination returns false for Login and RegisterChild`() {
        assertFalse(isSensitiveDestination(startDestination = Route.Login, currentEntry = Route.HomeRoot))
        assertFalse(isSensitiveDestination(startDestination = Route.RegisterChild, currentEntry = Route.HomeRoot))
    }

    @Test
    fun `isSensitiveDestination checks currentEntry when startDestination is HomeRoot`() {
        assertTrue(isSensitiveDestination(Route.HomeRoot, Route.Passcode(PasscodeMode.SETUP)))
        assertTrue(isSensitiveDestination(Route.HomeRoot, Route.AiReport(UUID.randomUUID())))
        assertTrue(isSensitiveDestination(Route.HomeRoot, Route.Chat))
        assertFalse(isSensitiveDestination(Route.HomeRoot, Route.HomeRoot))
        assertFalse(isSensitiveDestination(Route.HomeRoot, Route.CalendarRoot.DEFAULT))
        assertFalse(isSensitiveDestination(Route.HomeRoot, Route.Settings))
    }

    @Test
    fun `toBottomTabOrNull maps root routes including parameterized CalendarRoot`() {
        assertEquals(BottomTab.HOME, Route.HomeRoot.toBottomTabOrNull())
        assertEquals(BottomTab.CALENDAR, Route.CalendarRoot.DEFAULT.toBottomTabOrNull())
        assertEquals(BottomTab.CALENDAR, Route.CalendarRoot(eventId = UUID.randomUUID()).toBottomTabOrNull())
        assertEquals(BottomTab.GROWTH, Route.GrowthRoot.toBottomTabOrNull())
        assertEquals(BottomTab.PROFILE, Route.ProfileRoot.toBottomTabOrNull())
        assertNull(Route.Settings.toBottomTabOrNull())
        assertNull(Route.Chat.toBottomTabOrNull())
        assertNull((null as androidx.navigation3.runtime.NavKey?).toBottomTabOrNull())
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd /Users/lozovskyi/study/diploma/dev/front && ./gradlew :app:testDebugUnitTest --tests "com.misterio.curakid.MainNavigationSecurityAndTabsTest"`
Expected: FAIL with unresolved reference `isSensitiveDestination` and `toBottomTabOrNull`.

- [ ] **Step 3: Implement `isSensitiveDestination` and `toBottomTabOrNull` and wire them in `MainActivity.kt`**

- Add `internal fun NavKey?.toBottomTabOrNull(): BottomTab?` in `app/src/main/java/com/misterio/curakid/NavDestination.kt` using a `when (this)` matching `Route.HomeRoot`, `is Route.CalendarRoot`, `Route.GrowthRoot`, `Route.ProfileRoot`, `else -> null`.
- Add `internal fun isSensitiveDestination(startDestination: Route?, currentEntry: NavKey?): Boolean` in `app/src/main/java/com/misterio/curakid/MainActivity.kt` implementing the exact spec contract.
- Update `LaunchedEffect(startDestination, currentEntry)` in `MainActivity.kt` to compute `val isSensitiveScreen = isSensitiveDestination(startDestination, currentEntry)`.
- Update `NavDisplay.transitionSpec` in `MainActivity.kt` to use `(initialState.key as? NavKey).toBottomTabOrNull()` and `(targetState.key as? NavKey).toBottomTabOrNull()` (checking the exact runtime type of `initialState.key` in Navigation 3 `1.2.0` — if `initialState.key` is `NavKey` directly, call `.toBottomTabOrNull()` without cast; if it is `Any`, safe-cast `as? NavKey`).

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd /Users/lozovskyi/study/diploma/dev/front && ./gradlew :app:testDebugUnitTest --tests "com.misterio.curakid.MainNavigationSecurityAndTabsTest"`
Expected: PASS (all 5 tests green).

- [ ] **Step 5: Commit**

```bash
git -C /Users/lozovskyi/study/diploma/dev/front add app/src/main/java/com/misterio/curakid/NavDestination.kt app/src/main/java/com/misterio/curakid/MainActivity.kt app/src/test/java/com/misterio/curakid/MainNavigationSecurityAndTabsTest.kt
git -C /Users/lozovskyi/study/diploma/dev/front commit -m "fix(app): secure startup passcode with FLAG_SECURE and type-safe tab transitions"
```

---

### Task 2: Pass `BuildConfig.VERSION_NAME` to `SettingsScreen` & clean `Theme.kt`

**Files:**
- Modify: `feature/profile/src/main/java/com/misterio/curakid/feature/profile/SettingsScreen.kt:41-80,199-227`
- Modify: `app/src/main/java/com/misterio/curakid/navigation/Entries.kt:67-90`
- Modify: `core/ui/src/main/java/com/misterio/core/ui/theme/Theme.kt:15,163-166`

**Interfaces:**
- Consumes: `BuildConfig.VERSION_NAME` in `:app`
- Produces:
  - `fun SettingsScreen(appVersion: String, onBack: () -> Unit, onNavigateToPasscode: (PasscodeMode) -> Unit, viewModel: SettingsViewModel = hiltViewModel())`
  - `fun SettingsContent(..., appVersion: String, ...)`

- [ ] **Step 1: Update `SettingsScreen` and `SettingsContent` signatures**

- In `feature/profile/src/main/java/com/misterio/curakid/feature/profile/SettingsScreen.kt`:
  - Add `appVersion: String` parameter to `SettingsScreen` and `SettingsContent`.
  - Replace `stringResource(R.string.app_version, "1.0.0")` with `stringResource(R.string.app_version, appVersion)`.
  - Pass `appVersion = "1.0.0"` in `SettingsScreenPreview`.

- [ ] **Step 2: Wire `BuildConfig.VERSION_NAME` from `:app` in `Entries.kt`**

- In `app/src/main/java/com/misterio/curakid/navigation/Entries.kt`:
  - Import `com.misterio.curakid.BuildConfig`.
  - Pass `appVersion = BuildConfig.VERSION_NAME` into `SettingsScreen(...)` inside `profileEntry`.

- [ ] **Step 3: Remove dead `LaunchedEffect` in `Theme.kt`**

- In `core/ui/src/main/java/com/misterio/core/ui/theme/Theme.kt`:
  - Remove lines 163–165 (`LaunchedEffect(Unit) { // Window.setNavigationBarContrastEnforced() }`) and the unused `LaunchedEffect` import (plus any unused `RectangleShape` / `Shape` imports if present).

- [ ] **Step 4: Verify compilation and unit tests across `:app`, `:feature:profile`, `:core:ui`**

Run: `cd /Users/lozovskyi/study/diploma/dev/front && ./gradlew :app:testDebugUnitTest :feature:profile:testDebugUnitTest :core:ui:testDebugUnitTest :app:compileDebugKotlin`
Expected: PASS with 0 errors and no hardcoded `"1.0.0"` in `SettingsScreen.kt` outside `@Preview`.

- [ ] **Step 5: Commit**

```bash
git -C /Users/lozovskyi/study/diploma/dev/front add feature/profile/src/main/java/com/misterio/curakid/feature/profile/SettingsScreen.kt app/src/main/java/com/misterio/curakid/navigation/Entries.kt core/ui/src/main/java/com/misterio/core/ui/theme/Theme.kt
git -C /Users/lozovskyi/study/diploma/dev/front commit -m "refactor(ui,profile): wire BuildConfig.VERSION_NAME to SettingsScreen and remove dead LaunchedEffect"
```

---

### Task 3: Audit and fix broad exception catches and `CancellationException` handling

**Files:**
- Modify: `core/data/src/main/java/com/misterio/core/data/receiver/BootCompletedReceiver.kt`
- Modify: `app/src/main/java/com/misterio/curakid/notification/CurakidFirebaseMessagingService.kt`
- Modify: `core/data/src/main/java/com/misterio/core/data/repository/ChatRepositoryImpl.kt`
- Modify: `core/data/src/main/java/com/misterio/core/data/mapper/AssessmentMapper.kt`
- Modify: `core/data/src/main/java/com/misterio/core/data/util/SafeApiCall.kt`
- Modify: `core/common/src/main/java/com/misterio/curakid/core/common/TokenManager.kt`
- Modify: `core/common/src/main/java/com/misterio/curakid/core/common/SecurityManager.kt`
- Modify: `core/network/src/main/java/com/misterio/core/network/AuthInterceptor.kt`
- Modify: `core/network/src/main/java/com/misterio/core/network/TokenAuthenticator.kt`
- Modify: `app/src/main/java/com/misterio/curakid/MainViewModel.kt`
- Modify: `core/ui/src/main/java/com/misterio/core/ui/components/RulerSlider.kt`
- Create: `core/data/src/test/java/com/misterio/core/data/receiver/BootCompletedReceiverTest.kt`

**Interfaces:**
- Consumes: `AppLogger` (`:core:common`)
- Produces:
  - `internal suspend fun rescheduleActiveFutureEvents(eventDao: EventDao, notificationScheduler: NotificationScheduler)` (or internal helper on `BootCompletedReceiver`) so cancellation and error logging are directly unit-testable without Robolectric.

- [ ] **Step 1: Write failing unit tests for `BootCompletedReceiver` rescheduling logic**

Create `core/data/src/test/java/com/misterio/core/data/receiver/BootCompletedReceiverTest.kt` testing:
1. `rescheduleActiveFutureEvents` rethrows `CancellationException` when `eventDao.getAllActiveEvents()` throws `CancellationException`.
2. `rescheduleActiveFutureEvents` logs non-cancellation `IllegalStateException` via `AppLogger` (verified with a fake `LogSink` installed via `AppLogger.install(...)` and cleaned up in `@After` with `AppLogger.reset()`) and does not crash.

- [ ] **Step 2: Run test to verify it fails**

Run: `cd /Users/lozovskyi/study/diploma/dev/front && ./gradlew :core:data:testDebugUnitTest --tests "com.misterio.core.data.receiver.BootCompletedReceiverTest"`
Expected: FAIL with unresolved reference `rescheduleActiveFutureEvents`.

- [ ] **Step 3: Fix `BootCompletedReceiver.kt` and audit/harden all remaining broad `catch` sites**

- In `BootCompletedReceiver.kt`: extract `internal suspend fun rescheduleActiveFutureEvents(eventDao: EventDao, notificationScheduler: NotificationScheduler)` that rethrows `CancellationException` and logs other exceptions via `AppLogger.e(TAG, "Failed to reschedule events on boot", e)`. Call it inside `onReceive` with `finally { pendingResult.finish() }`.
- In `CurakidFirebaseMessagingService.kt:99`: catch `CancellationException` -> rethrow, log other `Exception` via `AppLogger.w(TAG, "Failed to cancel local reminder for $eventId", e)`.
- In `TokenManager.kt:73` and `ChatRepositoryImpl.kt:148`: ensure `CancellationException` is never swallowed (rethrow before `catch (e: Exception)` or narrow `ChatRepositoryImpl` metadata parsing to `JsonSyntaxException`/`IllegalStateException` + log debug via `AppLogger.d`).
- In `AssessmentMapper.kt:27,49,55`: narrow `catch (e: Exception)` to `catch (_: DateTimeParseException)`.
- In `MainViewModel.kt:51,65`: narrow `UUID.fromString(...)` catch to `IllegalArgumentException` (keeping `AppLogger.e`).
- In `SafeApiCall.kt:42,52`: narrow to `IOException` / `JsonSyntaxException` (or log/document expected fallback cleanly so Detekt `SwallowedException` passes).
- In `AuthInterceptor.kt`, `TokenAuthenticator.kt`, `SecurityManager.kt`, `RulerSlider.kt`: verify `CancellationException` is rethrown in suspend/coroutine paths (already done in `RulerSlider.kt:93`, verify `TokenAuthenticator.kt:79,116`) and ensure no exception is silently swallowed without logging or narrowing.

- [ ] **Step 4: Run unit tests across all affected modules**

Run: `cd /Users/lozovskyi/study/diploma/dev/front && ./gradlew :core:data:testDebugUnitTest :core:common:testDebugUnitTest :core:network:testDebugUnitTest :app:testDebugUnitTest`
Expected: PASS (all tests green).

- [ ] **Step 5: Commit**

```bash
git -C /Users/lozovskyi/study/diploma/dev/front add -A
git -C /Users/lozovskyi/study/diploma/dev/front commit -m "fix(coroutines,errors): preserve CancellationException and narrow broad exception catches"
```

---

### Task 4: Enable Detekt hygiene rules and clean all findings across `front/`

**Files:**
- Modify: `config/detekt/detekt.yml`
- Modify: any `src/main` Kotlin files across `:app`, `:core:*`, `:feature:*` flagged by `./gradlew detekt`

**Interfaces:**
- Consumes: Detekt `2.0.0-alpha.8` configured in `build.gradle.kts`
- Produces: Hardened `config/detekt/detekt.yml` enforced in CI via `./gradlew detekt`

- [ ] **Step 1: Enable hygiene rules in `config/detekt/detekt.yml`**

Set `active: true` for:
- `style.UnusedImport`
- `style.UnusedParameter`
- `style.UnusedPrivateProperty`
- `style.UnusedVariable`
- `style.WildcardImport`
- `exceptions.SwallowedException`
- `potential-bugs.ImplicitDefaultLocale`

(If Detekt `2.0.0-alpha.8` reports any renamed rule or config key, update to the exact Detekt 2.0 rule name rather than disabling it.)

- [ ] **Step 2: Run `./gradlew detekt` to list all violations**

Run: `cd /Users/lozovskyi/study/diploma/dev/front && ./gradlew detekt --no-daemon`
Expected: Lists concrete violations in `src/main` across modules (or passes if 0).

- [ ] **Step 3: Fix all reported Detekt violations cleanly**

- Remove unused imports, unused parameters (or rename callback/override params cleanly), unused private properties, and unused local variables.
- Expand wildcard imports to explicit imports.
- Resolve any remaining `SwallowedException` findings by narrowing exception types or logging via `AppLogger`.
- Resolve `ImplicitDefaultLocale` findings by passing `Locale.US` for technical/API formatting or `Locale.getDefault()` for user-facing UI formatting.
- Do not add a baseline file or blanket `@Suppress`.

- [ ] **Step 4: Run full Stage 5 verification suite**

Run: `cd /Users/lozovskyi/study/diploma/dev/front && ./gradlew detekt testDebugUnitTest jacocoRootVerification assembleDebug --no-daemon`
Expected: `BUILD SUCCESSFUL` with 0 Detekt warnings, all unit tests passing, JaCoCo threshold satisfied, and debug APK assembled.

- [ ] **Step 5: Commit**

```bash
git -C /Users/lozovskyi/study/diploma/dev/front add config/detekt/detekt.yml app core feature
git -C /Users/lozovskyi/study/diploma/dev/front commit -m "chore(detekt): enable hygiene rules and clean findings across front"
```
