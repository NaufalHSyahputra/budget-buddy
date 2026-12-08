# AGENTS.md — BudgetBuddy (Kotlin Multiplatform)

## 1. Project Overview & Source of Truth
You are building **BudgetBuddy**, a 100% offline, local-first, mobile-first personal finance application using **Kotlin Multiplatform (KMP)** and **Compose Multiplatform**.
- **Functional Specifications (Single Source of Truth):** `docs/feature_specification_*.md`
- **Design System & Color Tokens:** `docs/financial_gps_design_system.md` & `docs/feature_specification_theme_appearance_system_v1.md`
- **Visual & Layout References:** `docs/design/*.html` (32 HTML prototypes)

Every business rule, edge case, validation, and UI layout in `docs/` is mandatory. Do not invent features outside v1 specs, and do not skip edge-case rules.

## 2. Recommended KMP Tech Stack
- **UI Framework:** Compose Multiplatform (`commonMain` targeting Android & iOS, 390dp mobile-first baseline, thumb-zone bottom sheets).
- **Database:** SQLDelight (or Room KMP with `BundledSQLiteDriver`) backed by a single portable `.db` SQLite file on disk so `.db` backup, schema-validated restore, and atomic reset work natively.
- **Architecture:** Clean Architecture / MVI-MVVM (`data` -> `domain` -> `presentation`), Kotlin Coroutines & `StateFlow`, Koin for DI, Jetpack Navigation Compose Multiplatform (or Voyager).
- **Date/Time:** `kotlinx-datetime` (`LocalDate`, `LocalDateTime`) for deterministic payday cycle calculations.
- **Typography & Icons:** Bundle `Plus Jakarta Sans` (headings/display) and `Inter` (body/labels) in `composeResources/font/` with `fontFeatureSettings = "tnum"` for all currency numbers. Use Phosphor Icons matching the `ph-*` icon names in `docs/design/*.html`.

## 3. Critical Engineering Invariants
1. **Exact Integer Currency (IDR):** Represent all monetary values as `Long` (never `Double` or `Float`). Format as `Rp 14.850.000` (dot thousand separators, no decimals).
2. **Atomic Transactions:** Every financial mutation (creating/editing/deleting transactions, transfers, initial balances, balance adjustments, category reassignment, onboarding completion) MUST run inside a single SQLite database transaction.
3. **Hidden System Categories:** `Initial Balance` and `Balance Correction` (`is_system = true`) must NEVER appear in user category pickers, category lists, or monthly Income/Expense totals.
4. **1-to-1 Budget-to-Category Binding:** An expense category can have at most one active budget at a time.
5. **Theme Support:** Full support for `System`, `Light` (Catppuccin Latte), and `Dark` (Catppuccin Mocha), persisted in SQLite `app_settings` and switchable during Onboarding and in Settings.

## 4. Versioned Releases
For each versioned release, update `AppInfo.VERSION_NAME` and increment `VERSION_CODE`. Android and Desktop read these constants through Gradle, and Settings reads them at runtime. Sync the Web manifest and offline cache version, plus any platform version metadata in the release scope.
