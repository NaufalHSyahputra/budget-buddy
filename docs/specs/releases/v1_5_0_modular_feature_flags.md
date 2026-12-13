# Modular Feature Flags & Optional Capabilities

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Module:** Feature Flag Registry, Persistence & Settings UI
**Introduced In:** v1.5.0 (Extensible for Future Releases)  
- **Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`) — *Do not modify or add `iosMain`*
- **Architecture:** 100% Offline Local-First SQLite Key-Value Registry (`commonMain`), Reactive `StateFlow` Observation

---

## 1. Purpose & Design Philosophy

To keep **BudgetBuddy** clean, fast, and free from visual clutter for users who only want simple payday expense tracking, advanced or specialized capabilities are built as **Optional Modules** controlled through a centralized **Feature Flag System**.

### Core Principles

1. **Core vs. Optional Separation:** Core capabilities (*Wallets, Payday Cycle, Safe-to-Spend, Savings Pockets, Borrow & Lend, Reports*) are always active and cannot be turned off. Specialized capabilities (starting with **`Investments`** in v1.5.0, and extensible to future modules like *Multi-Currency, Recurring Subscriptions, Family Sharing, or Receipt OCR*) are registered as toggleable `FeatureFlag` entries.
2. **Non-Destructive Toggling (`ON` → `OFF`):** Disabling a feature flag **never deletes** underlying user data from SQLite. It cleanly hides entry points in navigation (`More`), suppresses background tasks/reminders/network syncs belonging to that module, and excludes the module's balances from aggregate dashboards (`Net Balance`) until re-enabled.
3. **Single Source of Truth (`FeatureFlagManager`):** UI screens, ViewModels, background workers, and analytics calculators must observe reactive `StateFlow<Boolean>` flags from a single registry rather than reading raw preference strings ad-hoc.

---

## 2. Feature Flag Registry & Data Model (`commonMain`)

### 2.1 `FeatureFlag` Enum Definition
```kotlin
enum class FeatureFlag(
    val key: String,
    val defaultEnabled: Boolean,
    val title: String,
    val description: String,
    val iconKey: String
) {
    INVESTMENTS(
        key = "feature_investments_enabled",
        defaultEnabled = false,
        title = "Investments",
        description = "Track time deposits (Deposito Blu/Jago), gold, and unit-based assets.",
        iconKey = "ph-trend-up"
    )
    // Future optional modules register here (e.g., RECURRING_BILLS, MULTI_CURRENCY, RECEIPT_OCR)
}
```

### 2.2 SQLite Persistence (`feature_flags` Table)

- Flags are persisted in the `feature_flags` key-value table using `FeatureFlag.key` (e.g., `feature_investments_enabled` = `1` or `0`).
- **Backward / Default Resolution:** If a flag's key does not exist yet in `feature_flags` (e.g., fresh install or app upgrade), `FeatureFlagManager` resolves to `flag.defaultEnabled` without requiring destructive schema migrations.

### 2.3 Reactive `FeatureFlagManager` Interface (`commonMain`)
```kotlin
interface FeatureFlagManager {
    /** Observe all registered flags and their current states reactively. */
    val flagsState: StateFlow<Map<FeatureFlag, Boolean>>

    /** Observe a single feature flag reactively for Compose UI & calculators. */
    fun observe(flag: FeatureFlag): StateFlow<Boolean>

    /** Synchronous check for background schedulers and non-UI business logic. */
    fun isEnabled(flag: FeatureFlag): Boolean

    /** Persist toggle state and notify all reactive collectors immediately. */
    suspend fun setEnabled(flag: FeatureFlag, enabled: Boolean)
}
```

---

## 3. Centralized Settings UI (`More -> Settings -> Optional Features`)

Provide a dedicated, standardized section in `SettingsScreen` so users have one predictable place to customize their BudgetBuddy experience:

### 3.1 Layout & Interaction

- **Section Header:** `"Optional Features"` (`#6C6F85`, `13.sp` SemiBold) with plain-English helper subtitle: `"Turn on extra tools only when you need them. Turning a feature off hides it without deleting your saved data."`
- **Card Container:** Single `18.dp` white card (`#FFFFFF`, `1.dp` `#DCE0E8` border; Mocha `#1E1E2E` / `#313244` in dark mode) rendering a vertical list of all registered `FeatureFlag` items separated by subtle hairlines.
- **Flag Row Anatomy (`minHeight = 64.dp`):**
  - Left: Soft tinted icon badge (`36.dp`, `10.dp` radius) displaying `flag.iconKey` (e.g., `ph-trend-up`).
  - Middle (`Modifier.weight(1f)`):
    - `flag.title` (`15.sp` SemiBold, `maxLines = 1`, `overflow = TextOverflow.Ellipsis`)
    - `flag.description` (`12.sp` Regular, `#6C6F85`, `maxLines = 2`, `overflow = TextOverflow.Ellipsis`)
  - Right: Accessible Material 3 `Switch` (`48.dp` minimum touch target, `#4F63D8` active track).

### 3.2 Data-Aware Disable Confirmation Guard

When a user toggles a flag from **`ON` → `OFF`**:
- `FeatureFlagManager` queries an optional `FeatureDisableGuard` hook registered by that module (`hasActiveData(): Boolean` and `disableWarningMessage(): String`).
- If `hasActiveData() == false`, the flag turns off immediately with a brief snackbar (`"<Title> hidden"`).
- If `hasActiveData() == true` (e.g., user has active deposits or gold holdings in `Investments`), show a clean confirmation dialog before persisting `false`:
  - **Title:** `"Hide <Title>?"`
  - **Body:** Module-specific warning (e.g., *"Your saved deposits and gold records stay safely stored offline, but they will be hidden from More and excluded from your Net Balance until you turn Investments back on."*)
  - **Actions:** `"Cancel"` (secondary) and `"Hide Feature"` (primary).

---

## 4. Integration Contract for Feature Modules

Every optional module governed by `FeatureFlag` must obey four integration rules:
1. **Navigation (`MoreScreen`):** Render the module's menu row only when `featureFlagManager.observe(flag)` is `true`. Optionally display a single dismissible discovery card at the bottom of `MoreScreen` when no optional modules are enabled yet (`"Customize BudgetBuddy — Enable optional tools like Investments in Settings"`).
2. **Aggregate Calculators (`NetBalanceCalculator`, `ReportsAnalyticsEngine`):** Inject `FeatureFlagManager` (or pass resolved boolean flags) so disabled modules are excluded from totals while re-enabling immediately restores them.
3. **Background Jobs & Network Sync:** Background workers (e.g., `GoldPriceSyncService`, `DepositMaturityReminderScheduler`) must check `featureFlagManager.isEnabled(flag)` at execution time and abort immediately as a no-op if `false`.
4. **Deep Links (`AppDeepLinkRouter`):** If a user opens a deep link targeting a disabled module (e.g., `budgetbuddy://investments`), route to `Settings -> Optional Features` with that flag highlighted rather than crashing or showing a blank screen.

---

## 5. Automated Verification (`commonTest`)

1. **Default & Persistence Test:** Verify every `FeatureFlag` resolves to `defaultEnabled` on a fresh database, persists updates across repository re-instantiation, and emits updates on `observe(flag)`.
2. **Non-Destructive Disable Guard Test:** Verify disabling a flag preserves all underlying module SQLite rows while immediately removing the module's contribution from dependent calculators and UI state.
