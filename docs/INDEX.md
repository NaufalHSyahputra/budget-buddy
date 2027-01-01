# BudgetBuddy documentation

The BudgetBuddy [v2.1.1 release candidate (build 20)](../composeApp/src/commonMain/kotlin/app/financialgps/AppInfo.kt) uses SQLite schema version 17. See [database migrations](#database-migrations) for the upgrade history.

## Start here

- **Run, build, or deploy the app** using the [local setup](../Readme.MD#run-locally) and [release build instructions](../Readme.MD#build-and-deploy-releases).
- **Follow your first KMP change** from saving an expense in Compose through SQLite and back to the UI. [Contributor guide](contributing/first-kmp-change.md)
- **Work on a screen** using the shared tokens, layout breakpoints, typography, and icon guidance. [Design system](design_system.md)
- **Work on storage or sync** using the current table names, write boundaries, and Turso mappings. [Database and sync guide](architecture/database_schema_and_sync.md)
- **Check a platform integration** before changing receipt import, voice, notifications, or backups. [Platform matrix](architecture/platform_matrix.md)

## How to read the specs

The core specs describe the original behavior. Release specs record what each version set out to change. Use the later spec when requirements overlap. The architecture guides and source links document the shipped schema and platform behavior.

For v2.0.0, start with the [automation overview](specs/releases/automation_v2_0_master_index_architecture_overview.md) and follow its links to Inbox rules, URI entry, local AI, platform capture, and voice.

## Core specs

| Spec | Later changes |
| --- | --- |
| [Onboarding](specs/v1_0_core/onboarding.md) | Includes the v1.3.1 three-step flow. |
| [Wallets and accounts](specs/v1_0_core/wallets_accounts.md) | [Credit and PayLater consolidation](specs/releases/v1_7_1_grouped_more_hub.md) and [account details and safe deletion](specs/releases/v1_7_3_account_details_smart_receipt.md). |
| [Transactions](specs/v1_0_core/transactions.md) | [Transfer fees](specs/releases/v1_1_transfer_admin_fee.md), [smart receipts](specs/releases/v1_7_3_account_details_smart_receipt.md), and [automation](specs/releases/automation_v2_0_master_index_architecture_overview.md). |
| [Categories](specs/v1_0_core/categories.md) | [Smart rules](specs/releases/v1_8_1_smart_rules_and_fixes.md). |
| [Budgets](specs/v1_0_core/budgets.md) | [Added-only budgets and Daily Safe-to-Spend](specs/releases/v1_9_0_added_only_budgets_installments_safe_to_spend.md). |
| [Dashboard and Home](specs/v1_0_core/dashboard_home.md) | [Dashboard widgets](specs/releases/v1_5_1_modular_dashboard_widgets.md) and [adaptive workspaces](specs/releases/v1_7_0_desktop_web_keyboard.md). |
| [Settings and navigation](specs/v1_0_core/settings_navigation.md) | [Grouped More hub and unified settings](specs/releases/v1_7_1_grouped_more_hub.md). |
| [Theme and appearance](specs/v1_0_core/theme_appearance.md) | [Accent palettes](specs/releases/v1_5_2_expressive_pastel_ui.md) and the [current design system](design_system.md). |

## Release specs

The [v2.1.6 Smart Card specification](specs/releases/v2.1.6/README.md), [implementation report](reviews/v2.1.6-implementation.md) and [release draft](releases/v2.1.6-release-materials.md) describe the local development candidate and its open gates.

| Release | Specification | Schema migrations |
| --- | --- | --- |
| v2.1.0 | [Financial Intelligence](specs/releases/v2_1_feature_specification_document.md) | `16.sqm` |
| v2.0.0 | [Automation Inbox, URI entry, local AI, and voice](specs/releases/automation_v2_0_master_index_architecture_overview.md) | `13.sqm`, `14.sqm`, `15.sqm` |
| v1.9.0 | [Added-only budgets, installment plans, and Daily Safe-to-Spend](specs/releases/v1_9_0_added_only_budgets_installments_safe_to_spend.md) | `12.sqm` |
| v1.8.1 | [Smart transaction rules, learned rule backfill, and More accents](specs/releases/v1_8_1_smart_rules_and_fixes.md) | `11.sqm` |
| v1.8.0 | [Turso BYOD sync and device pairing](specs/releases/v1_8_0_turso_byod_sync.md) | `10.sqm` |
| v1.7.3 | [Account details, safe deletion, smart receipts, and icons](specs/releases/v1_7_3_account_details_smart_receipt.md) | `9.sqm` |
| v1.7.2 | [Reactive mascot and empty states](specs/releases/v1_7_2_reactive_mascot.md) | — |
| v1.7.1 | [Grouped More hub and settings](specs/releases/v1_7_1_grouped_more_hub.md) | — |
| v1.7.0 | [Desktop and Web workspace](specs/releases/v1_7_0_desktop_web_keyboard.md) | `8.sqm` |
| v1.6.0 | [Recurring transactions and pattern detection](specs/releases/v1_6_0_recurring_transactions.md) | `7.sqm` |
| v1.5.2 | [Pastel appearance and accent palettes](specs/releases/v1_5_2_expressive_pastel_ui.md) | `5.sqm` |
| v1.5.1 | [Configurable dashboard widgets](specs/releases/v1_5_1_modular_dashboard_widgets.md) | `4.sqm` |
| v1.5.0 | [Optional feature flags](specs/releases/v1_5_0_modular_feature_flags.md) | `3.sqm` |
| v1.5.0 | [Savings and investments](specs/releases/v1_5_0_savings_investments.md) | `3.sqm`, `9.sqm` |
| v1.4.0 | [Reports and analytics](specs/releases/v1_4_0_reports_analytics.md) | — |
| v1.3 | [Categorization rules and learning](specs/releases/v1_3_smart_categorization.md) | `2.sqm`, `8.sqm` |
| v1.2 | [Quick actions, widgets, and shortcuts](specs/releases/v1_2_quick_actions_widgets.md) | — |
| v1.2 | [Receipt and payment proof OCR](specs/releases/v1_2_receipt_ocr_parsing.md) | — |
| v1.1 | [Borrow and lend](specs/releases/v1_1_borrow_lend.md) | `1.sqm` |
| v1.1 | [Credit and PayLater bill reminders](specs/releases/v1_1_credit_paylater_reminders.md) | `1.sqm`, `6.sqm` |
| v1.1 | [Daily evening reminder](specs/releases/v1_1_evening_reminder.md) | `1.sqm` |
| v1.1 | [Transfer admin fee](specs/releases/v1_1_transfer_admin_fee.md) | `1.sqm` |

For v2.1.0, see the [changelog](releases/v2.1.0-changelog.md) and [verification report](releases/v2.1.0-verification.md).

For the v2.1.1 candidate, see the [verification report](releases/post-v2.1-hardening-verification.md) and [release materials](releases/v2.1.1-release-materials.md). The [hardening audit](reviews/post-v2.1-hardening-audit.md) records the original findings, synthetic fixtures, and performance measurements.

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
| [`12.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/12.sqm) | 12 → 13 | v1.9.0. Adds budget modes, transaction links, and installment terms to existing tables. |
| [`13.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/13.sqm) | 13 → 14 | v2.0.0. Adds device-local staging, notification settings, and synced merchant memory. |
| [`14.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/14.sqm) | 14 → 15 | v2.0.0. Preserves asset opening principal, adds cost-basis deltas and statement fingerprints, and clears legacy automation keys from SQLite. |
| [`15.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/15.sqm) | 15 → 16 | v2.0.0. Stores display names for monitored apps and a device-local notification capture switch. |
| [`16.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/16.sqm) | 16 → 17 | v2.1.0. Adds local intelligence preferences, decisions, merchant aliases, action usage, and briefing delivery state. |
| [`18.sqm`](../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/18.sqm) | 18 → 19 | v2.1.6 development candidate. Retains one manually observed card balance per wallet locally. |
