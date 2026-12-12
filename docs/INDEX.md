# BudgetBuddy documentation

BudgetBuddy is at [v2.0.0 with `VERSION_CODE = 18`](../composeApp/src/commonMain/kotlin/app/financialgps/AppInfo.kt). SQLDelight migrations run through `14.sqm`. The current database reports `PRAGMA user_version = 15`.

- [Start here for Kotlin Multiplatform](contributing/first-kmp-change.md)
- [Design system](design_system.md)
- [Database schema and sync](architecture/database_schema_and_sync.md)
- [Platform matrix](architecture/platform_matrix.md)

Use the core specs for the original rules. Where a later release changes a rule or layout, follow the release spec and check the architecture guides for implementation details.

## Core specs

| Version | Feature / Domain | Spec File | DB Migration | Status |
| --- | --- | --- | --- | --- |
| v1.0 | Onboarding | [Onboarding](specs/v1_0_core/onboarding.md) | Base schema | Current spec includes the v1.3.1 onboarding flow |
| v1.0 | Wallets and accounts | [Wallets & accounts](specs/v1_0_core/wallets_accounts.md) | Base schema | Extended by later releases |
| v1.0 | Transactions | [Transactions](specs/v1_0_core/transactions.md) | Base schema | Extended by later releases |
| v1.0 | Categories | [Categories](specs/v1_0_core/categories.md) | Base schema | Implemented |
| v1.0 | Budgets | [Budgets](specs/v1_0_core/budgets.md) | Base schema | Implemented |
| v1.0 | Dashboard and Home | [Dashboard & Home](specs/v1_0_core/dashboard_home.md) | Base schema | Partially superseded |
| v1.0 | Settings and navigation | [Settings & navigation](specs/v1_0_core/settings_navigation.md) | Base schema | Partially superseded |
| v1.0 | Theme and appearance | [Theme & appearance](specs/v1_0_core/theme_appearance.md) | Base schema | Extended by v1.5.2 |

## Release specs

| Version | Feature / Domain | Spec File | DB Migration | Status |
| --- | --- | --- | --- | --- |
| v1.1 | Borrow and lend | [Borrow & Lend](specs/releases/v1_1_borrow_lend.md) | [`1.sqm`](#database-migrations) | Implemented |
| v1.1 | Credit and PayLater bill reminders | [Credit & PayLater reminders](specs/releases/v1_1_credit_paylater_reminders.md) | [`1.sqm`, `6.sqm`](#database-migrations) | Implemented with platform limits |
| v1.1 | Daily evening reminder | [Evening reminder](specs/releases/v1_1_evening_reminder.md) | [`1.sqm`](#database-migrations) | Implemented with platform limits |
| v1.1 | Transfer admin fee | [Transfer admin fee](specs/releases/v1_1_transfer_admin_fee.md) | [`1.sqm`](#database-migrations) | Implemented |
| v1.2 | Quick actions, widgets, and shortcuts | [Quick actions & widgets](specs/releases/v1_2_quick_actions_widgets.md) | None | Implemented with platform limits |
| v1.2 | Receipt and payment proof OCR | [Receipt OCR](specs/releases/v1_2_receipt_ocr_parsing.md) | None | Extended by v1.3 and v1.7.3 |
| v1.3 | Categorization rules and learning | [Smart categorization](specs/releases/v1_3_smart_categorization.md) | [`2.sqm`, `8.sqm`](#database-migrations) | Extended by v1.7.0 |
| v1.4.0 | Reports and analytics | [Reports & analytics](specs/releases/v1_4_0_reports_analytics.md) | None | Implemented |
| v1.5.0 | Optional feature flags | [Modular feature flags](specs/releases/v1_5_0_modular_feature_flags.md) | [`3.sqm`](#database-migrations) | Implemented |
| v1.5.0 | Savings and investments | [Savings & investments](specs/releases/v1_5_0_savings_investments.md) | [`3.sqm`, `9.sqm`](#database-migrations) | Wallet linkage extended by v1.7.3 |
| v1.5.1 | Configurable dashboard widgets | [Modular dashboard widgets](specs/releases/v1_5_1_modular_dashboard_widgets.md) | [`4.sqm`](#database-migrations) | Implemented |
| v1.5.2 | Pastel appearance and accent palettes | [Expressive Pastel UI](specs/releases/v1_5_2_expressive_pastel_ui.md) | [`5.sqm`](#database-migrations) | Implemented |
| v1.6.0 | Recurring transactions and pattern detection | [Recurring transactions](specs/releases/v1_6_0_recurring_transactions.md) | [`7.sqm`](#database-migrations) | Implemented |
| v1.7.0 | Desktop and Web workspace | [Desktop & Web workspace](specs/releases/v1_7_0_desktop_web_keyboard.md) | [`8.sqm`](#database-migrations) | Implemented |
| v1.7.1 | Grouped More hub and settings | [Grouped More hub & unified settings](specs/releases/v1_7_1_grouped_more_hub.md) | None | Implemented |
| v1.7.2 | Reactive mascot and empty states | [Reactive mascot](specs/releases/v1_7_2_reactive_mascot.md) | None | Implemented |
| v1.7.3 | Account details, safe deletion, smart receipts, and icons | [Account details & smart receipts](specs/releases/v1_7_3_account_details_smart_receipt.md) | [`9.sqm`](#database-migrations) | Implemented |
| v1.8.0 | Turso BYOD sync and device pairing | [Turso BYOD sync](specs/releases/v1_8_0_turso_byod_sync.md) | [`10.sqm`](#database-migrations) | Implemented on Android, Desktop, and Web |
| v1.8.1 | Smart transaction rules, learned rule backfill, and More accents | [Smart rules & fixes](specs/releases/v1_8_1_smart_rules_and_fixes.md) | [`11.sqm`](#database-migrations) | Implemented |
| v1.9.0 | Added-only budgets, installment plans, and Daily Safe-to-Spend | [Release spec](specs/releases/v1_9_0_added_only_budgets_installments_safe_to_spend.md) | [`12.sqm`](#database-migrations) | Implemented |
| v2.0.0 | Automation Inbox, URI entry, local AI, and voice | [Automation specs](specs/releases/automation_v2_0_master_index_architecture_overview.md) | [`13.sqm`](#database-migrations) | Implemented with platform limits |

## Database migrations

| Migration | Schema upgrade | Feature release and changes |
| --- | --- | --- |
| [`1.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/1.sqm) | 1 → 2 | v1.1. Adds debt records and repayments, credit and daily reminders, and transfer fee links. |
| [`2.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/2.sqm) | 2 → 3 | v1.3. Adds the raw merchant field and categorization rules, candidates, and exclusions from learning. |
| [`3.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/3.sqm) | 3 → 4 | v1.5.0. Adds optional feature flags, asset accounts and ledger, and gold prices and fetch history. |
| [`4.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/4.sqm) | 4 → 5 | v1.5.1. Adds widget order and visibility, dashboard settings, and transaction review state. |
| [`5.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/5.sqm) | 5 → 6 | v1.5.2. Adds accent palette, wallet card style, and spending tags. |
| [`6.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/6.sqm) | 6 → 7 | Follow-up to v1.1 credit support. Adds separate Credit Card and PayLater types within the shared credit group. |
| [`7.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/7.sqm) | 7 → 8 | v1.6.0. Adds recurring series and occurrences. |
| [`8.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/8.sqm) | 8 → 9 | v1.7.0. Adds transaction titles and UUID identities, and copies user category rules into a table with a priority column. |
| [`9.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/9.sqm) | 9 → 10 | v1.7.3. Adds account details, archive and deletion fields, savings wallet links, and receipt recipient memory. |
| [`10.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/10.sqm) | 10 → 11 | v1.8.0. Adds row sync metadata, sync state, change capture, and tombstones. |
| [`11.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/11.sqm) | 11 → 12 | v1.8.1. Adds rule names, conditions, actions, stop processing, and transaction budget exclusion. |
| [`12.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/12.sqm) | 12 → 13 | Adds budget modes, transaction links, and installment terms to existing tables. |
| [`13.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/13.sqm) | 13 → 14 | Adds device-local staging, notification settings, and synced merchant memory. |
| [`14.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/14.sqm) | 14 → 15 | Preserves asset opening principal, adds cost-basis deltas and statement fingerprints, and clears legacy automation keys from SQLite. |
