# AGENTS.md — BudgetBuddy (Kotlin Multiplatform)

## 1. Project overview and source of truth

BudgetBuddy (`app.financialgps`) is a local-first personal finance app built with Kotlin Multiplatform and Compose Multiplatform for Android, Desktop (JVM), Web (WasmJS), and iOS. The ledger works offline. On Android, Desktop, and Web, users can sync to their own Turso database and enable end-to-end encryption for sensitive fields.

Start at the [documentation index](docs/INDEX.md). The [feature specifications](docs/specs) define business rules, validation, edge cases, and UI behavior. Follow later release specs where they supersede a core rule or layout. Use the [design system](docs/design_system.md) for visual tokens and the [architecture guides](docs/architecture) for schema, sync, and platform behavior. Stay within the documented feature scope and preserve the specified edge cases.

## 2. KMP stack and layout

- Shared Compose UI lives in `commonMain`. Use the 390 dp baseline for compact screens with bottom navigation and thumb-zone bottom sheets. At 600 dp and wider, the workspace uses a navigation rail and adapts its panes. Desktop and Web provide keyboard shortcuts and a command palette.
- SQLDelight uses bundled SQLite on Android, Desktop, and iOS. Web runs SQLite through sql.js and persists its database to browser storage. All targets support portable `.db` backup, schema-validated restore, and atomic reset. The current migration is [`16.sqm`](composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/16.sqm), which advances the database to `PRAGMA user_version = 17`.
- Shared domain code holds finance rules. `FinanceStore` owns database transactions and exposes state through Kotlin coroutines and `StateFlow`. The Compose shell owns navigation and UI state.
- The `app.financialgps.sync` package handles optional Turso BYOD sync over Ktor Hrana HTTP. Local SQLite remains the source of truth.
- Use `kotlinx-datetime` for deterministic payday cycle calculations.
- Use the fonts in `composeResources/font/` (Plus Jakarta Sans for headings, Inter for body text and labels, and Source Code Pro for monospaced text). Apply `fontFeatureSettings = "tnum"` to currency numbers. Use the bundled Phosphor vector icons.

## 3. Critical Engineering Invariants
1. **Exact Integer Currency (IDR):** Represent all monetary values as `Long` (never `Double` or `Float`). Format as `Rp 14.850.000` (dot thousand separators, no decimals).
2. **Atomic Transactions:** Every financial mutation (creating/editing/deleting transactions, transfers, initial balances, balance adjustments, category reassignment, onboarding completion) MUST run inside a single SQLite database transaction.
3. **Hidden System Categories:** `Initial Balance` and `Balance Correction` (`is_system = true`) must NEVER appear in user category pickers, category lists, or monthly Income/Expense totals.
4. **1-to-1 Budget-to-Category Binding:** An expense category can have at most one active budget at a time.
5. **Theme Support:** Full support for `System`, `Light` (Catppuccin Latte), and `Dark` (Catppuccin Mocha), persisted in SQLite `app_settings` and switchable during Onboarding and in Settings.

## 4. Versioned Releases
The latest published release is v2.1.0 (build 19). This branch prepares v2.1.1 with `VERSION_CODE = 20`.

For each versioned release, update `AppInfo.VERSION_NAME` and increment `VERSION_CODE`. Android and Desktop read these constants through Gradle, and Settings reads them at runtime. Sync the Web manifest and offline cache version, plus any platform version metadata in the release scope.
