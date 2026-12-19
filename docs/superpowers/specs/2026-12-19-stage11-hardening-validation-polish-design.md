# Stage 11: Security Follow-Ups, Domain Validation & Test Polish — Design Spec

**Date:** 2026-12-19
**Module Scope:** `front/` (`:core:network`, `:core:common`, `:core:domain`, `:core:data`, `:feature:profile`, `:feature:sign-up`)

## Intent & Why

Stage 10 hardened core security boundaries, tightened Detekt, caught a P0 `EventApi.deleteEvent` bug, and raised JaCoCo instruction coverage to **33.41%** (floor `0.32`). Its final whole-branch review and Task 6 audit surfaced a tight set of non-blocking hardening items, domain validation bugs, and small test/UI polish gaps worth closing cleanly as Stage 11 before moving on to feature work.

## Goals

1. **Security follow-ups (`:core:network`, `:core:common`):**
   - `CertificatePinnerFactory.create`: fail fast with `IllegalArgumentException` (`require`) when `pinsCsv` contains any non-blank entry with an unrecognized prefix (e.g., `sha257/...`, `pin-sha256/...`) or empty hash (e.g., `sha256/`), so typos can never silently disable TLS pinning. Keep blank/whitespace-only `pinsCsv` and invalid `baseUrl` returning `null`.
   - `core/network/build.gradle.kts`: apply `API_CERT_PINS` to the `release` build type only (`debug` always uses `""`), so local/ngrok debug builds are never accidentally pinned by a global property.
   - `SecurityManager`: serialize key lookup, deletion, and single-retry recovery with a `private val keyLock = Any()` so concurrent `encrypt()` / `decrypt()` calls cannot delete a freshly rotated key.
   - `TokenAuthenticatorTest`: add a unit test confirming `ProviderException` thrown from `tokenManager.save()` is caught and `authenticate()` returns `null`.
2. **Domain validation & sync correctness (`:core:domain`):**
   - `AddMeasurementUseCase`: reject any provided (non-null) measurement `<= 0.0` (while still requiring at least one positive measurement).
   - `RegisterUseCase`: tighten `EMAIL_REGEX` to reject leading, trailing, or consecutive dots in local or domain parts (e.g., `user@..com`, `.user@example.com`, `user@.example.com`, `user@example.com.`).
   - `ScheduleVaccineEventsUseCase`: remove the unused `childBirthDate: LocalDate` parameter (zero production callers; matches `ScheduleDoctorVisitsUseCase(childId: UUID)`).
   - `SyncHomeDataUseCase`: short-circuit and return `childrenResult` immediately when `syncChildrenUseCase(force)` fails (avoiding redundant events/reports sync calls on failure).
3. **Code cleanup & UI polish (`:core:data`, `:feature:profile`):**
   - `EventRepositoryImpl.kt:109`: remove the redundant `.map { Unit }` (fixes `Expression is unused.` compiler warning).
   - `PasscodeScreen.kt`: make `PasscodeContent`'s `Column` vertically scrollable (`rememberScrollState()`) and add top clearance so compact/landscape phones never clip the keypad or Forgot link, and the Back button never overlaps the title in `SETUP`/`DISABLE`.
4. **Test polish (`:core:data`, `:feature:profile`, `:feature:sign-up`):**
   - `OfflineSyncIntegrationTest`: add a same-ID stale remote payload conflict case verifying an unsynced local child edit is not overwritten by server pull.
   - `PasscodeContentUiTest`: replace `assertEquals(false, forgotConfirmed)` with `assertFalse(forgotConfirmed)`, and add a compact-viewport (`w320dp-h470dp-mdpi`) test verifying the Forgot link is reachable via `performScrollTo()`.
   - `LoginContentUiTest`: add a `UiState.Loading` test verifying the submit button is disabled and `onLogin` is not invoked while loading.

## Non-Goals

- Changing `AppDatabase` schema (remains version 4) or backend API contracts.
- Converting `RegisterUseCase` plain `Exception` messages to a new `DomainError` subtype (keep existing contract untouched).
- Adding SQLCipher or new production dependencies.
- Modifying JaCoCo configuration (`isIncludeNoLocationClasses = true` stays; floor `0.32` stays or bumps only if measured coverage cleanly increases).

## Constraints

- Zero new production dependencies.
- `@Config(sdk = [34])` on all Robolectric test classes.
- Must pass full CI gate: `./gradlew detektMain jacocoRootVerification lint assembleRelease --no-daemon`.
