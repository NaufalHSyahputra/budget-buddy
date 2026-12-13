# Database schema and sync

[Docs index](../INDEX.md)

The BudgetBuddy v2.1.1 release candidate (`VERSION_CODE = 20`) stores its ledger in SQLite. SQLDelight defines the current schema and queries in [`Finance.sq`](../../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/Finance.sq) and applies [`1.sqm` through `16.sqm`](../INDEX.md#database-migrations) to older files. `16.sqm` migrates version 16 to 17. Fresh and migrated databases report `PRAGMA user_version = 17`.

[`FinanceSchema`](../../composeApp/src/commonMain/kotlin/app/financialgps/data/FinanceSchema.kt) opens databases with foreign keys enabled and validates SQLite integrity and foreign keys during restore. [`SQLitePortabilityService`](../../composeApp/src/commonMain/kotlin/app/financialgps/data/SQLitePortabilityService.kt) stages and migrates an older supported backup before replacing the active file. Keep all related financial writes in one SQLite transaction. IDR amounts use SQLite integers and Kotlin `Long`. System categories for initial balances and balance corrections stay out of category pickers and income and expense totals. An expense category can have at most one active budget.

## Core ledger

| Table | Purpose |
| --- | --- |
| `app_settings` | Single row for onboarding, payday and weekend rules, theme, privacy, and daily reminders. |
| `accounts` | Wallet names, types, balances, display settings, credit terms, and archive or deletion state. |
| `categories` | Income, expense, and hidden system categories. |
| `transactions` | Income, expenses, transfers, links to fee and debt entries, added-only budgets, installment plans and payment ranges, and a budget exclusion flag. |
| `transaction_identities` | Maps transaction UUIDs to local integer IDs, preserving existing references in restored backups. |
| `budgets` | One-time and repeated category limits, plus added-only budgets with optional date bounds. |
| `budget_revisions` | Effective dates and limit or rollover changes that preserve historical cycles. |
| `transaction_templates` | Pinned transaction defaults, including optional amounts and transfer fees. |

## Debts and reminders

| Table | Purpose |
| --- | --- |
| `debt_records` | Borrowing, lending, and split-bill balances with counterparties, due dates, and settlement status. |
| `debt_repayments` | Individual payments with wallet and optional transaction links. |

Daily reminder preferences live in `app_settings` and bill reminder settings live in `accounts`. Delivery depends on the [platform reminder implementation](platform_matrix.md).

## Smart rules and receipt learning

| Table | Purpose |
| --- | --- |
| `user_category_rules` | User rules with an ordered condition group and action list, optional name, priority, and stop processing. |
| `learned_category_rules` | Confirmed keyword-to-category matches learned from manual or OCR-assisted entry. |
| `learned_rule_candidates` | Keyword and category hit counts used to promote candidates. |
| `suppressed_learned_keywords` | Keywords the user has excluded from learning. |
| `reviewed_transactions` | Dashboard review state keyed by transaction ID. |
| `receipt_recipients` | Last confirmed title and category keyed by normalized recipient account number. |

Migration 11 preserves the legacy rule columns. Rules with no condition JSON still use their keyword, category, wallet, and amount bounds. Advanced rules keep wallet and category IDs in their JSON. Sync translates those references to stable IDs before encryption and back to local IDs after decryption. Rules without a category action use a protected category as their legacy placeholder. Budget exclusion affects budget totals and spending pace while leaving wallet balances and cash-flow reports intact.

## Automation

| Table | Purpose |
| --- | --- |
| `staging_transactions` | Device-local drafts, replay hashes, and the result of posting or dismissal. |
| `statement_import_rows` | Device-local fingerprints used to skip repeat statement imports, notification deliveries, and authenticated automation requests, including after draft retention. |
| `automation_monitored_apps` | Device-local Android notification allowlist, app names, and default wallet mappings. |
| `merchant_category_memory` | Confirmed merchant, category, and default wallet mappings. Turso syncs these in Wave 2 and encrypts merchant names when end-to-end encryption is enabled. |

Automation preferences live in `app_settings`. Android, Desktop, and Web store the URI key separately in their platform credential vault. The key is bound to the local database identity and rotates when a backup replaces that database. Statement fingerprints use the wallet, statement date, signed amount, normalized description, and daily occurrence index. Imports report staged, skipped, and ambiguous rows. Confirming or auto-posting a draft writes its result and the corresponding ledger changes in one SQLite transaction. Ledger entries use the existing wallet balance and sync paths.

The financial assistant keeps its timeline and proposals in memory. Read tools use deterministic ledger calculations. Confirmed proposals use the same atomic write transactions as regular entry. Android notification capture has a separate device-local switch.

## Optional modules and dashboard

| Table | Purpose |
| --- | --- |
| `feature_flags` | Optional feature preferences, including Investments. |
| `asset_preferences` | Settings for the savings and investment module, including gold price preferences. |
| `savings_investment_accounts` | Savings pockets and investment holdings, with wallet linkage where applicable. |
| `asset_ledger_entries` | Changes to holdings and links to related wallet and profit transactions. |
| `gold_price_cache` | Last accepted gold prices and source dates. |
| `gold_sync_attempts` | Request timestamps for gold price fetch limits. |
| `dashboard_widget_prefs` | Widget visibility and order. |
| `dashboard_settings` | Controls whether the dashboard hero displays the savings rate. |

## Recurring engine

| Table | Purpose |
| --- | --- |
| `recurring_series` | Recurring schedules and installment plans, including principal, tenor, progress, and the original purchase link. |
| `recurring_occurrences` | Dated instances with status, actual amount, and optional link to a posted transaction. |

Migration [`12.sqm`](../../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/12.sqm) adds columns and indexes to existing tables. It keeps the legacy `budgets.budget_type` cadence and `category_id NOT NULL` constraint. `budget_mode` distinguishes category budgets from added-only budgets. Added-only rows use the protected Initial Balance category as a storage placeholder and expose a null category in the domain. An installment's paid count determines whether it is Completed. Completed rows keep the legacy SQL status `INACTIVE`.

An installment purchase debits the credit wallet once. Payments transfer principal from a cash, bank, or e-wallet account and record any monthly fee separately under the same transfer. Payment ordinals and stable transaction IDs allow sync to resolve duplicate payments and overlapping early settlements before recalculating balances. Budget titles use the existing encrypted `title` field when E2EE is on. The added-budget rule action and transaction links translate local IDs to sync IDs.

## Sync ledger and metadata

Sync merges recompute active asset principal from ledger movements and debt repayment totals from active repayments. A separately stored opening principal preserves legacy savings pockets that lack an opening event. Reconciliation runs with change capture disabled and leaves the parent HLC intact. Regular recurring payments share one deterministic transaction identity per schedule occurrence.

[`10.sqm`](../../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/10.sqm) adds the four local sync tables. Synced domain tables carry a stable `sync_id`, a hybrid logical clock (HLC) in `updated_hlc`, a nullable `deleted_at_epoch`, and the last writer's `origin_device_id`. Migration 10 reuses the soft-delete column where migration 9 already added it.

| Table | Purpose |
| --- | --- |
| `sync_local_state` | Holds the local device ID, database ID, clock value, and change capture switch. |
| `sync_dirty` | Tracks inserted and changed row IDs until the ledger assigns their sync metadata. |
| `sync_deleted` | Captures the sync ID and row ID when a tracked local row is physically deleted. |
| `sync_tombstones` | Retains deletion markers with their sync IDs, clock values, timestamps, and origins. |

[`SyncTables`](../../composeApp/src/commonMain/kotlin/app/financialgps/sync/SyncTables.kt) defines which columns and rows replicate. Local IDs stay in SQLite, and remote references use sync IDs. Accounts map to `wallets`, and the savings and investment account table maps to `savings_pockets` and `investments`. Categories, ledger transactions, budgets and revisions, pinned templates, debt records and repayments, user rules, recurring series and occurrences, and asset ledger entries also sync. App settings, dashboard preferences and review state, learned rules, receipt recipient memory, feature flags, staging drafts, statement fingerprints, the notification allowlist, and gold fetch data stay local. Merchant category memory syncs separately from learned rules.

## How Turso sync works

The user connects a Turso database and a database token. [`TursoHranaClient`](../../composeApp/src/commonMain/kotlin/app/financialgps/sync/TursoHranaClient.kt) uses Ktor and the HTTPS `/v2/pipeline` endpoint. [`AdditiveSchemaGuard`](../../composeApp/src/commonMain/kotlin/app/financialgps/sync/AdditiveSchemaGuard.kt) creates missing remote tables, indexes, and triggers. It checks `PRAGMA table_info` before adding missing columns. Remote `_sync_meta` stores the encryption mode, salt, and key verifier. Remote `_sync_changes` assigns sequence numbers to changed records.

[`FinanceStore`](../../composeApp/src/commonMain/kotlin/app/financialgps/data/FinanceStore.kt) stamps changes through [`LocalSyncLedger`](../../composeApp/src/commonMain/kotlin/app/financialgps/sync/LocalSyncLedger.kt) inside the local write transaction. [`SyncEngine`](../../composeApp/src/commonMain/kotlin/app/financialgps/sync/SyncEngine.kt) pushes changes after the last pushed HLC and pulls changes after the last remote sequence. The sequence also catches a late remote commit whose HLC is older than one already pulled. Merges compare HLCs and generally preserve deletions over stale edits. Budget revisions, recurring occurrences, and generated transfer fee rows use newer-HLC replacement rules. The store applies incoming changes and repairs dependent history, fee entries, and wallet balances in one transaction. App startup, returning to the foreground, local edits, and manual sync can trigger a sync pass. Ledger entry still works offline.

Optional encryption uses PBKDF2 with SHA-256 to derive a 256-bit key from a passphrase, then AES-256-GCM to encrypt selected text fields before upload. The encrypted fields include names, titles, notes, account numbers, keywords, rule names, and rule conditions and actions. IDs, foreign keys, dates, amounts, and other structural fields remain readable in Turso. A [pairing bundle](../../composeApp/src/commonMain/kotlin/app/financialgps/sync/PairingBundle.kt) carries the Turso endpoint, token, and encryption metadata as a connection key or QR code. It is a credential. Enter the passphrase separately on the receiving device when encryption is enabled.

## Financial intelligence

`IntelligenceService` reads a consistent local ledger snapshot. The summary cache holds one revision, as-of date, selected period, and time zone. Ledger writes, sync merges, and restore invalidate that summary through the store revision. The overview recomputes from a bounded query. Spending follows the Reports inclusion rules. Budgets use their own period and rollover rules. Current net worth uses active wallets, recorded liabilities, and visible asset values. Reports retains its all-wallet historical reconstruction.

`16.sqm` adds six device-local tables. Preferences, dismissed insight evidence IDs, confirmed aliases, action counts, and the last successful briefing claim travel in SQLite backups. Each restore uses the existing schema validator. Raw capture text, model prompts, and secrets are outside the new data. Existing synchronized merchant memory and remote schema are untouched. An older application cannot open a schema 17 backup.

Aliases resolve from explicit user links. A shared alias routes captured transactions to review. The local alias category can prefill a draft after confirmation history and grants no authority to post automatically. Subscription candidates use three posted observations for an active wallet. Confirmation checks the current amount, cadence, evidence and billing day, then creates a manual-confirm plan linked to the observed merchant name. Consecutive monthly dates within a four-day band can qualify after a billing shift. Three month-end payments keep a month-end schedule. Rejected suggestions remain suppressed until the typical amount changes by more than 10% for that merchant, cadence, wallet and category.

Dismissals suppress an anomaly group for its local comparison week. Anomalies recompute from current posted evidence and equivalent weekdays. The evidence dialog closes when the ledger revision, reporting period, or timezone changes.
