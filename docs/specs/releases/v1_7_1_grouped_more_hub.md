# Grouped `More` Hub, Unified `Wallets` (with Credit & PayLater), & Unified Settings Sub-Screens (v1.7.1)

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Module:** Grouped `More` Navigation Hub (`Compact` `< 600.dp`), Consolidated `Wallets` Screen (`Cash & Accounts` + `Credit & PayLater`), & Unified Settings Sub-Screens (`Compact`, `Medium`, & `Expanded`)
- **Version:** `1.7.1`
- **Depends On:** [v1.7.0 Desktop & Web Workspace](v1_7_0_desktop_web_keyboard.md), [v1.6.0 Recurring Transactions](v1_6_0_recurring_transactions.md), [design system](../../design_system.md)
- **Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`) — *Do not modify or add `iosMain`*
- **Architecture:** 100% Offline-First Local SQLite (`commonMain`), Adaptive Compose Multiplatform (`Compact` `< 600.dp` vs. `Medium`/`Expanded` `>= 600.dp`)

---

## 1. Problem Statement & Release Goals (`v1.7.1`)

In `v1.7.0`, `MoreScreen` renders ~24 stacked inline rows and controls across 7 sections (9 feature navigation items plus 15+ inline settings toggles, theme segmented buttons, 5 accent color swatches + wallet preview, cycle controls, reminder switches, and backup actions). Additionally, having separate `Wallets` and `Credit & PayLater` top-level entries creates redundant navigation because users conceptually treat credit cards and PayLater facilities as payment accounts alongside banks and e-wallets.

### Goals for `v1.7.1`

1. **Compress `MoreScreen` into 4 Scannable Groups:** Fit comfortably within ~1.2–1.5 mobile screen heights while preserving **100% of existing features, toggles, pickers, and backup/export actions**.
2. **Consolidate `Credit & PayLater` into `Wallets`:** Remove the redundant `Credit & PayLater` entry from `MoreScreen` and manage credit/PayLater accounts directly inside `WalletsScreen` under a dedicated `Credit & PayLater` section.
3. **Surface Live Dynamic Status Summaries:** Display real-time trailing state summaries directly on the `More` hub (e.g., `"28th · Exact Date"`, `"System · Warm Peach"`, `"Daily 20:30"`) so users do not have to open sub-screens just to verify current settings.
4. **Single Source of Truth Across Mobile & Desktop/Web:** Reuse the exact same 4 settings sub-screens between Mobile (`More -> Settings Sub-Screen`) and Desktop/Web (`Sidebar -> Settings`).

---

## 2. Application Version Bump (`1.7.1`) — Standing Release Rule

Synchronize the version string and build numbers across every module and manifest:
1. **`commonMain`:** Update `AppInfo.VERSION_NAME = "1.7.1"` and increment `AppInfo.VERSION_CODE` (`+1`). Ensure the `About` card renders `"Version ${AppInfo.VERSION_NAME}"` (`Version 1.7.1`).
2. **Gradle (`gradle/libs.versions.toml` / `composeApp/build.gradle.kts`):** Update Android `versionName = "1.7.1"`, increment `versionCode` (`+1`), and update Desktop `nativeDistributions { packageVersion = "1.7.1" }`.
3. **Web PWA (`wasmJsMain` / `jsMain`):** Update `"version": "1.7.1"` in `manifest.json` (and `package.json` if present).

---

## 3. Reorganized `MoreScreen` Structure (`commonMain`)

Replace the long single-column inline list on `MoreScreen` with **4 clearly grouped sections**:

### Group 1: `Finance & Plans`

* **2×2 Quick-Access Grid** (2 equal-width cards per row, `10.dp` horizontal & vertical gap, `14.dp` corner radius, `1.dp` hairline `outlineVariant` border, `PastelIconBubble`, title, and live count badge):
  1. **`Wallets`** — live total active accounts count badge (combining Cash/Bank/E-Wallet + Credit & PayLater accounts).
  2. **`Budgets`** — live active cycle budgets count badge (e.g., `0`).
  3. **`Recurring`** — active `RecurringSeries` count badge (displayed when `> 0`, hidden when `0`).
  4. **`Savings`** — active savings/investment count badge (hidden if disabled in `Optional Features`).
* **Single Personal Debt Row** directly below the 2×2 grid (`14.dp` corner radius, `1.dp` hairline `outlineVariant` border):
  1. **`Borrow & Lend`** — trailing badge `"<N> open"` + chevron `>`. *(Dedicated exclusively to peer-to-peer personal money lent/borrowed; institutional Credit & PayLater facilities now live inside `Wallets`.)*

### Group 2: `Automation & Master Data`

Single grouped card containing 3 navigation rows (`1.dp` hairline dividers):
1. **`Categories`** — trailing total categories count badge (e.g., `13`) + chevron `>`.
2. **`Pinned Templates`** — trailing count badge (e.g., `0`) + chevron `>`.
3. **`Auto-Categorize Rules`** — trailing active rules count badge (displayed when `> 0`) + chevron `>`.

### Group 3: `Preferences & System` (4 Navigation Entry Rows)

Replace all 15+ inline settings controls on `MoreScreen` with **4 grouped navigation rows**, each showing a live trailing status summary and navigating to its dedicated sub-screen:

| Row Title | Trailing Live Summary Format | Destination Route & Included Controls |
| :--- | :--- | :--- |
| **`Cycle & Home Layout`** | `"${paydayOrdinal} · ${weekendRuleShort}"` *(e.g., `"28th · Exact Date"`)* | **`CycleAndHomeSettingsScreen`**:<br>• **Financial Cycle:** `Payday date` picker, `Weekend rule` picker, and live `Active Cycle` date-range preview card.<br>• **Home Configuration:** `Customize Home` and `Optional Features`. |
| **`Appearance & Privacy`** | `"${themeModeLabel} · ${accentTheme.displayName}"` *(e.g., `"System · Warm Peach"`)* | **`AppearanceSettingsScreen`**:<br>• **Theme Mode:** Segmented selector (`System` / `Light` / `Dark`).<br>• **Accent Color:** 5-swatch picker (`Rose`, `Lilac`, `Warm`, `Matcha`, `Classic`) + live **`Wallet balance preview`** pill.<br>• **Privacy:** `Hide amounts by default` toggle. |
| **`Reminders & Notifications`** | `"Daily ${reminderTime}"` when enabled *(e.g., `"Daily 20:30"`)*; `"Off"` when disabled | **`RemindersSettingsScreen`**:<br>• `Daily logging reminder` toggle.<br>• `Reminder time` picker.<br>• `Skip if you already logged today` toggle.<br>• `Credit & PayLater Alerts` navigation row (manages H-3 / H-1 due date reminders for credit/PayLater accounts in `Wallets`).<br>• `Allow Exact Reminder Times` button (Android exact alarm permission). |
| **`Backup & Data`** | `"SQLite & CSV"` | **`BackupAndDataSettingsScreen`**:<br>• `Back up data (.db)`<br>• `Restore from backup`<br>• `Export Transactions (CSV)`<br>• Destructive `Reset All Data` (with confirmation dialog). |

### Group 4: `About`

Keep the compact bottom card featuring the BudgetBuddy mascot illustration, **`BudgetBuddy`**, **`Version 1.7.1`**, and subtitle `"Your offline money companion. Your data stays on this device."`.

---

## 4. Consolidated `Wallets` Screen (`Cash & Accounts` + `Credit & PayLater`)

Merge `Credit & PayLater` management into `WalletsScreen` so users have one unified destination for all payment methods and accounts:

1. **Section 1 — `Cash & Accounts`:**
   * Displays the **Total Cash Balance** summary card (summing positive asset wallets with `Include in Total = ON`, never inflated by credit limits).
   * Lists `Cash`, `Bank`, and `E-Wallet` cards with current balance, wallet icon, and quick actions (`Edit`, `Adjust Balance`, `Transfer`).
2. **Section 2 — `Credit & PayLater`:**
   * Rendered directly below `Cash & Accounts` when at least one `Credit & PayLater` account exists (plus accessible anytime via **`+ Add Account`**).
   * Each `Credit & PayLater` card displays:
     * **Used Balance / Current Bill** vs. **Credit Limit** (`tabular-nums`) and remaining available limit.
     * Linear utilization progress bar (shifting to warning/danger semantic tokens above 75% / 90% utilization).
     * **Statement Date** & next **Due Date** badge.
     * Primary **`Pay Bill`** action button that opens a pre-filled `Transfer` from a selected Cash/Bank/E-Wallet account to the Credit/PayLater account so bill repayment never double-counts expenses.
3. **Adaptive `+ Add Account / Wallet` Form:**
   * Account Type selector includes `Cash`, `Bank`, `E-Wallet`, and `Credit & PayLater`.
   * Selecting **`Credit & PayLater`** dynamically reveals `Credit Limit`, `Statement Date` (`1..31`), and `Due Date` (`1..31`) fields while keeping them hidden for standard cash/bank/e-wallet accounts.
4. **Backward-Compatible Deep Link / Alert Route:**
   * Tapping `Credit & PayLater Alerts` in `RemindersSettingsScreen` or tapping a due-date notification navigates cleanly to `WalletsScreen` (auto-scrolling to the `Credit & PayLater` section) or opens the credit alert configuration sheet without broken routes.

---

## 5. Desktop & Web `Settings` Alignment (`>= 600.dp`)

1. **Unified Settings Hub (`SettingsScreen` on `Medium` / `Expanded`):**
   * Render the exact same **4 settings groups** (`Cycle & Home Layout`, `Appearance & Privacy`, `Reminders & Notifications`, `Backup & Data`) inside a structured `maxWidth = 960.dp` container (either as a 2-column card grid or a master-detail settings pane) plus the `About` card.
   * Both Mobile (`More -> Settings Sub-Screen`) and Desktop/Web (`Sidebar -> Settings`) observe and mutate the exact same ViewModel / preferences state—zero duplicated settings UI or state logic.
2. **Navigation & Keyboard Support:**
   * Top-bar back button, system back gesture, and `Esc` key return cleanly from any settings sub-screen to `MoreScreen` (on `Compact`) or `Settings` (on `Medium`/`Expanded`).

---

## 6. Verification (`commonTest` & Multi-Platform Build)

1. **Unit Tests (`commonTest`):**
   * Assert `AppInfo.VERSION_NAME == "1.7.1"`.
   * Verify `MoreScreen` Group 1 renders the 2×2 grid (`Wallets`, `Budgets`, `Recurring`, `Savings`) and only `Borrow & Lend` below it (confirming `Credit & PayLater` is consolidated into `Wallets`).
   * Verify `Wallets` balance aggregation excludes `Credit & PayLater` limits from `Total Cash Balance` and computes credit utilization + remaining limit accurately.
   * Verify trailing live summary formatters for `Cycle & Home Layout` (`"28th · Exact Date"`), `Appearance & Privacy` (`"System · Warm Peach"`), and `Reminders & Notifications` (`"Daily 20:30"` vs. `"Off"`).
   * Verify navigation route resolution for all 4 settings sub-screens (`CycleAndHomeSettings`, `AppearanceSettings`, `RemindersSettings`, `BackupAndDataSettings`).
2. **Multi-Platform Build & Regression Check:**
   * Compile `commonMain`, `androidMain`, `jvmMain`, and `wasmJsMain`/`jsMain` and run `./gradlew testDebugUnitTest` / `jvmTest` to confirm zero build or test regressions.
