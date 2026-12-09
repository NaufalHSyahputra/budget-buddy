# Feature Specification: BudgetBuddy v1.9.0 — Added-Only Budgets (Cashew-Style), Unified Recurring & Installment Tracker & Daily Safe-to-Spend

**Version:** `1.9.0` (`VERSION_CODE = 17`)

**Migration:** [`12.sqm`](../../../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/12.sqm) (12 → 13)

> The schema examples below use logical names. The [database guide](../../architecture/database_schema_and_sync.md#recurring-engine) explains how the migration represents a category-free budget and a completed installment under the existing SQLite constraints.

**Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`) — *Do not modify or add `iosMain`*

**Tech Stack:** Kotlin Multiplatform (KMP), Compose Multiplatform, SQLDelight (SQLite), `kotlinx-datetime`, `kotlinx-serialization`

**Depends On:** `feature_specification_v1_7_3.md` (Consolidated `wallets` with `credit_limit_idr`, `statement_day`, `due_day`, `is_archived`), `feature_specification_turso_sync_v1_8_0.md` (Turso BYOD Sync, `HybridLogicalClock`, Client-Side E2EE `SyncCryptoProvider`), `feature_specification_smart_rules_v1_8_1.md` (Smart Transaction Rules Engine & `exclude_from_budget`)

**Architecture:** 100% Offline-First Local SQLite (`commonMain`), Additive-Only Schema Evolution, Single Atomic Write Gate & Credit Limit / Balance Integrity

## 1. Executive Summary & Release Goals (`v1.9.0`)

**BudgetBuddy v1.9.0** delivers three high-impact personal finance upgrades tailored to Indonesian spending and credit habits while preserving strict backward compatibility with **v1.8.0 Turso Sync + E2EE** and **v1.8.1 Smart Transaction Rules**:

1. **Added-Only Budgets (`ADDED_ONLY`, Cashew-Style):**

   * Enables users to create dedicated, multi-category curated budgets (e.g., *Mudik Lebaran*, *Liburan Bandung*, *Renovasi Rumah*) with custom start/end dates and explicit transaction linking—**without violating the strict 1-Category = 1-Active-Budget invariant** (`category_id` remains `NULL` for `ADDED_ONLY` budgets).

   * Includes an optional **"Exclude linked transactions from regular category budgets"** toggle so event/trip expenses do not distort routine monthly category pacing or Daily Safe-to-Spend metrics.

   * Adds an `AssignToBudget(budgetId)` action to the **v1.8.1 Smart Transaction Rules Engine**.

2. **Unified Recurring & Installment Tracker (`schedule_type = 'REGULAR' | 'INSTALLMENT'`):**

   * Unifies standard recurring commitments (`REGULAR`, e.g., internet, subscriptions, salary) and fixed-tenor installments (`INSTALLMENT`, e.g., *Cicilan Laptop 4/12 months*, SPayLater, GoPayLater, Kredivo, 0% Credit Card installments) into the existing **`recurring_transactions`** table and **`Recurring`** screen—avoiding extra synced tables or duplicate navigation menus.

   * Preserves strict accounting separation under the hood:

     * **Immediate Full Principal Hold:** Creating an `INSTALLMENT` schedule on a `CREDIT_CARD` or `PAYLATER` wallet immediately locks the **full principal amount** (`principal_amount_idr`) against `credit_limit_idr` (linked to `origin_transaction_id` so the purchase is never double-counted) and restores available credit incrementally as each monthly installment is paid.

     * **Zero Double-Counting in `Budgets` & `Reports`:** The original purchase is recorded once at checkout; subsequent monthly installment payments are flagged `exclude_from_budget = 1` (repayment of held credit principal) so category budgets are never deducted twice.

     * **Tenor Progress & Auto-Completion:** Tracks `paid_installments / total_installments`, remaining principal (`Sisa Pokok`), early payoff (`Pelunasan Dipercepat`), and automatically marks `status = 'COMPLETED'` once the final installment is settled.

3. **Daily "Safe-to-Spend" (`Payday Cycle` + Unified `Recurring & Installments` Aware):**

   * Calculates a single actionable daily spending allowance up to the user's next **Payday Cycle** date based on remaining active `CATEGORY_AUTO` budgets minus unpaid upcoming `REGULAR` bills and `INSTALLMENT` dues falling before payday.

   * Surfaces cleanly on the **Budgets** summary header and **Home** dashboard summary without double-counting `ADDED_ONLY` budgets.

## 2. Application Version Bump (`1.9.0`) — Standing Release Rule

Synchronize the version string and build numbers across every module and manifest:

1. **`commonMain`:** Update `AppInfo.VERSION_NAME = "1.9.0"` and increment `AppInfo.VERSION_CODE` (`+1`). Ensure `About` displays `"Version ${AppInfo.VERSION_NAME}"` (`Version 1.9.0`).

2. **Gradle (`gradle/libs.versions.toml` / `composeApp/build.gradle.kts`):** Update Android `versionName = "1.9.0"`, increment `versionCode` (`+1`), and update Desktop `nativeDistributions { packageVersion = "1.9.0" }`.

3. **Web PWA (`wasmJsMain` / `jsMain`):** Update `"version": "1.9.0"` in `manifest.json` (and `package.json` if present).

## 3. Additive-Only Database Schema Extensions (`v1.8.1 -> v1.9.0`)

All schema changes strictly use idempotent `PRAGMA table_info(<table>)` migrations and require **zero new synced tables**, keeping v1.8.0 Turso Delta Sync (`Wave 1 -> Wave 2 -> Wave 3`) topology intact.

### 3.1 `budgets` & `transactions` Extensions for Added-Only Budgets

```
-- Extend budgets to support CATEGORY_AUTO (default) and ADDED_ONLY (Cashew-style)
ALTER TABLE budgets ADD COLUMN budget_type TEXT NOT NULL DEFAULT 'CATEGORY_AUTO';
ALTER TABLE budgets ADD COLUMN title TEXT NULL;
ALTER TABLE budgets ADD COLUMN start_epoch INTEGER NULL;
ALTER TABLE budgets ADD COLUMN end_epoch INTEGER NULL;
ALTER TABLE budgets ADD COLUMN exclude_from_category_budgets INTEGER NOT NULL DEFAULT 1;
ALTER TABLE budgets ADD COLUMN is_archived INTEGER NOT NULL DEFAULT 0;

-- Link transactions explicitly to an ADDED_ONLY budget and/or unified installment schedule
ALTER TABLE transactions ADD COLUMN added_budget_id TEXT NULL;
ALTER TABLE transactions ADD COLUMN recurring_id TEXT NULL;
CREATE INDEX IF NOT EXISTS idx_transactions_added_budget_id ON transactions(added_budget_id);
CREATE INDEX IF NOT EXISTS idx_transactions_recurring_id ON transactions(recurring_id);


```

* **Budget Invariant Enforcement:**

  * For `budget_type = 'CATEGORY_AUTO'`: `category_id` MUST be non-null, and at most **1 active (`deleted_at_epoch IS NULL AND is_archived = 0`) `CATEGORY_AUTO` budget per `category_id`** is allowed.

  * For `budget_type = 'ADDED_ONLY'`: `category_id` MUST be `NULL`, `title` MUST be non-blank, and multiple active `ADDED_ONLY` budgets may coexist simultaneously across overlapping date ranges.

### 3.2 `recurring_transactions` Extensions for Unified Installment Tenor Tracking

```
-- Unify REGULAR recurring bills and fixed-tenor INSTALLMENT schedules in recurring_transactions
ALTER TABLE recurring_transactions ADD COLUMN schedule_type TEXT NOT NULL DEFAULT 'REGULAR'; -- 'REGULAR' | 'INSTALLMENT'
ALTER TABLE recurring_transactions ADD COLUMN principal_amount_idr INTEGER NULL;
ALTER TABLE recurring_transactions ADD COLUMN total_installments INTEGER NULL;
ALTER TABLE recurring_transactions ADD COLUMN paid_installments INTEGER NOT NULL DEFAULT 0;
ALTER TABLE recurring_transactions ADD COLUMN origin_transaction_id TEXT NULL;
ALTER TABLE recurring_transactions ADD COLUMN status TEXT NOT NULL DEFAULT 'ACTIVE'; -- 'ACTIVE' | 'PAUSED' | 'COMPLETED'


```

### 3.3 `v1.8.0` Turso Sync & Client-Side E2EE (`SyncCryptoProvider`) Updates

1. **Sync Topology (`SyncEngine`):**

   * Both `budgets` and `recurring_transactions` remain in **Wave 2** (after `categories` and `wallets`, before `transactions`), with `AdditiveSchemaGuard` automatically adding the new columns on remote Turso databases when encountered.

2. **Client-Side E2EE Encryption Coverage (`SyncCryptoProvider`):**

   * Add `budgets.title` to the encrypted descriptive field list in `SyncCryptoProvider` (alongside existing `recurring_transactions.title` and `note`) via AES-256-GCM (`enc:v1:...`) when E2EE is enabled, while keeping structural ledger fields (`budget_type`, `schedule_type`, `principal_amount_idr`, `total_installments`, `paid_installments`, `status`, `added_budget_id`, `recurring_id`) in cleartext for deterministic queries and credit limit reconciliation.

## 4. Feature 1: Added-Only Budgets (`ADDED_ONLY`, Cashew-Style)

### 4.1 Spend Calculation & Non-Double-Counting Rules

1. **`CATEGORY_AUTO` Budget Spend:**

   * Sums `EXPENSE` transactions matching `category_id` within the active Payday Cycle (`deleted_at_epoch IS NULL AND exclude_from_budget = 0`), **excluding** any transaction linked to an `ADDED_ONLY` budget (`added_budget_id IS NOT NULL`) whose `exclude_from_category_budgets == 1`.

2. **`ADDED_ONLY` Budget Spend:**

   * Sums all `EXPENSE` transactions where `added_budget_id = budget.id AND deleted_at_epoch IS NULL` (bounded by `start_epoch..end_epoch` if configured, or across the budget's entire active lifetime when dates are open-ended), regardless of each transaction's `category_id`.

3. **Total Monthly Budget & Safe-to-Spend Isolation:**

   * Aggregate monthly budget totals and Daily Safe-to-Spend metrics include **only** `CATEGORY_AUTO` budgets so trip/event funds never distort everyday spending limits.

### 4.2 Linking & Unlinking Transactions

Users can add or remove transactions from an `ADDED_ONLY` budget through 4 workflows (all stamping `updated_hlc` & `origin_device_id`):

1. **Manual Transaction Entry / Edit (`AddTransactionViewModel`):** Optional **"Add to Budget"** chip selector listing active `ADDED_ONLY` budgets (e.g., *"Liburan Bandung"*).

2. **Batch Pick from Transaction History (`AddedBudgetDetailScreen`):** Tap **"Add Existing Transactions"** to multi-select past expenses (with search & date filters) and assign them in one atomic batch update.

3. **v1.8.1 Smart Transaction Rules (`AssignToBudgetAction`):**

   * Extend `RuleAction` in `commonMain` with `AssignToBudget(budgetId: String)` so rules (e.g., a weekend schedule rule or merchant keyword rule) can automatically tag matching expenses into an `ADDED_ONLY` budget.

4. **1-Tap Unlink:** Swiping or tapping remove on a transaction inside `AddedBudgetDetailScreen` sets `added_budget_id = NULL` without deleting the underlying ledger transaction.

### 4.3 `BudgetsScreen` UI Layout

* **Section 1 — Monthly Category Budgets (`CATEGORY_AUTO`):** Existing Payday Cycle progress header, Daily Safe-to-Spend pill, and per-category budget cards (preserving the 1-category = 1-budget picker constraint).

* **Section 2 — Event & Added-Only Budgets (`ADDED_ONLY`):** Dedicated section below category budgets showing active curated budgets with custom date badge (e.g., `10–14 Dec 2026`), `"Added-Only"` chip, spent vs. target progress bar, and transaction count. Tapping opens `AddedBudgetDetailScreen`.

## 5. Feature 2: Unified Recurring & Installment Tenor Tracker (`REGULAR` & `INSTALLMENT`)

### 5.1 Creation Flows (Two Seamless Entry Points)

Users can create an `INSTALLMENT` schedule from either:

1. **New Transaction (`AddTransactionViewModel` — Primary Flow):**

   * When recording an `EXPENSE` on a wallet with `type in {CREDIT_CARD, PAYLATER}` (`is_archived = 0 AND deleted_at_epoch IS NULL`), display a **"Convert to Installment (Cicilan)"** toggle.

   * When toggled ON, reveal inline tenor inputs:

     * **Total Principal (`principal_amount_idr`):** Pre-filled from the transaction's `amountIdr` (e.g., `Rp 12.000.000`).

     * **Tenor (`total_installments`):** Quick chips (`3`, `6`, `12`, `24` months) + custom input (`2..60`).

     * **Monthly Installment (`amount_idr`):** Defaults to `ceil(principal_amount_idr / total_installments)`, editable to include monthly installment fees/interest if applicable.

     * **First Due Date:** Defaults to the wallet's next `due_day` / `statement_day` if configured.

2. **Add / Edit Recurring Screen (`AddEditRecurringScreen`):**

   * Segmented selector at top: **`Regular Bill / Income` (`REGULAR`)** vs. **`Installment Plan` (`INSTALLMENT`)**, sharing the exact same tenor inputs and optionally creating the initial purchase record (`origin_transaction_id`).

### 5.2 Credit Limit Hold, Amortization & Anti-Double-Counting Mechanics

1. **Immediate Full Principal Hold (`CreateInstallmentScheduleUseCase`):**

   * Atomically creates the `origin_transaction` (`EXPENSE`, `amount_idr = principal_amount_idr`, `exclude_from_budget = 0` so the purchase is counted once in `Budgets` and `Reports`) AND the linked `recurring_transactions` row (`schedule_type = 'INSTALLMENT'`, `origin_transaction_id = originTx.id`, `paid_installments = 0`, `status = 'ACTIVE'`).

   * Because `origin_transaction` records the full `principal_amount_idr` on the `CREDIT_CARD` / `PAYLATER` wallet immediately, `available_credit_idr = credit_limit_idr - outstanding_debt_idr` immediately reflects the **full locked installment principal** without double-counting.

2. **Recording a Monthly Installment Payment (`RecordInstallmentPaymentUseCase`):**

   * Triggered from the Installment card (**"Pay Installment 4/12"**), from a due reminder notification, or via **v2.0.0 Staging Inbox** auto-reconciliation:

     * Posts the monthly installment payment transaction (`recurring_id = schedule.id`, `exclude_from_budget = 1` so category budgets are **not** deducted a second time) through the single atomic repository write gate.

     * Increments `paid_installments += 1` and advances `next_due_epoch` by 1 month.

     * Restores the paid principal portion (`min(principal_per_month, remaining_principal_idr)`) back into `available_credit_idr`.

     * When `paid_installments >= total_installments`, automatically transitions `status = 'COMPLETED'` (Lunas).

3. **Early Payoff (`Pelunasan Dipercepat`):**

   * Tapping **"Pay Off Remaining Balance"** on an active `INSTALLMENT` schedule calculates `remaining_principal_idr = max(0, principal_amount_idr - (paid_installments * principal_per_month))`, records the final settlement (`exclude_from_budget = 1`), sets `paid_installments = total_installments` and `status = 'COMPLETED'`, and releases all remaining credit hold.

### 5.3 Unified `Recurring` Screen & `WalletDetailScreen` UI

* **Unified `RecurringScreen`:**

  * Top filter chips: **`All`**, **`Regular Bills`**, and **`Installments (Cicilan)`**.

  * Cards with `schedule_type == 'INSTALLMENT'` display:

    * Tenor badge (`4 / 12 mo`) + linear progress bar.

    * Monthly due amount (`Rp 1.000.000/mo`) + remaining principal caption (`Remaining principal: Rp 8.000.000`).

    * Quick actions: **`Pay Next (4/12)`**, **`Pay Off Early`**, **`Edit`**, **`Delete`**.

  * Completed installments (`status == 'COMPLETED'`) move cleanly to a collapsible **"Completed Installments"** section at the bottom.

* **`WalletDetailScreen` (`CREDIT_CARD` & `PAYLATER`):**

  * Displays active `INSTALLMENT` schedules linked to that wallet alongside the credit limit bar (`Total Limit`, `Used [Regular + Remaining Cicilan]`, `Available Limit`).

## 6. Feature 3: Daily "Safe-to-Spend" (`Payday Cycle` + Unified `Recurring & Installments` Aware)

### 6.1 Deterministic Calculation (`SafeToSpendCalculator`)

Computed in `commonMain` using the active **Payday Cycle** (`paydayDay`, weekend/holiday adjustment rule) and local current date (`Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date`):

1. **`remainingCategoryBudgetIdr`:**

   $$
   \max\left(0,\ \sum_{b \in \text{ActiveCategoryAutoBudgets}} \left(b.\text{limit\_idr} - b.\text{spent\_idr}\right)\right)
   $$

2. **`upcomingCommitmentsIdr`:**

   * Sum of active (`status == 'ACTIVE'`, `deleted_at_epoch IS NULL`) unpaid `EXPENSE` entries in `recurring_transactions`—covering **both** `schedule_type = 'REGULAR'` bills AND `schedule_type = 'INSTALLMENT'` monthly dues—whose `next_due_epoch` falls between `today` (inclusive) and `nextPaydayDate` (exclusive).

3. **`daysRemainingInCycle`:**

   * Number of calendar days from `today` through `nextPaydayDate - 1 day` (`max(1, daysBetween(today, nextPaydayDate))`).

4. **`dailySafeToSpendIdr`:**

   $$
   \text{dailySafeToSpendIdr} = \left\lfloor \frac{\max(0,\ \text{remainingCategoryBudgetIdr} - \text{upcomingCommitmentsIdr})}{\text{daysRemainingInCycle}} \right\rfloor
   $$

* **Zero-Budget Fallback:** When the user has not configured any `CATEGORY_AUTO` budgets (`ActiveCategoryAutoBudgets.isEmpty()`), `SafeToSpendCalculator` returns `null` and displays a subtle `"Set a category budget to unlock Daily Safe-to-Spend"` prompt instead of `Rp 0`.

### 6.2 UI Placement (`BudgetsScreen` & `HomeScreen`)

* **`BudgetsScreen` Header Card:** Displays `Daily Safe-to-Spend` prominently (e.g., **`Rp 145.000 / day`**) with a transparent breakdown caption (`"Rp 2.450.000 budget left · Rp 420.000 upcoming bills & installments · 14 days to payday"`).

* **`HomeScreen` Budget Summary Widget:** Shows the `Rp 145.000 / day` pill alongside the monthly budget progress bar, styled strictly with Catppuccin `MaterialTheme.colorScheme` tokens.

## 7. Verification (`commonTest` & Multi-Platform Build)

1. **Unit Tests (`commonTest`):**

   * Assert `AppInfo.VERSION_NAME == "1.9.0"`.

   * **Added-Only Budgets:**

     * Verify `CATEGORY_AUTO` still enforces 1 active budget per `category_id`, while multiple `ADDED_ONLY` budgets (`category_id = null`) coexist freely.

     * Verify `exclude_from_category_budgets = 1` prevents trip expenses linked to an `ADDED_ONLY` budget from inflating `CATEGORY_AUTO` spend or reducing `Daily Safe-to-Spend`, while `exclude_from_category_budgets = 0` includes them in both.

     * Verify `AssignToBudgetAction` in v1.8.1 Smart Rules links matching transactions automatically.

   * **Unified Recurring & Installment Tracker:**

     * Verify creating a `12,000,000 IDR` / `12-month` `INSTALLMENT` schedule holds the full `12,000,000 IDR` against `credit_limit_idr` immediately without double-counting, sets `exclude_from_budget = 1` on monthly installment payments so category budgets are not deducted twice, restores `1,000,000 IDR` available credit per monthly payment, and marks `status = 'COMPLETED'` upon payment `12/12` (or early payoff).

   * **Daily Safe-to-Spend:**

     * Verify exact integer division across payday boundaries, subtraction of unpaid upcoming `REGULAR` bills + `INSTALLMENT` dues before payday, `Rp 0` floor when overspent, and `null` state when no `CATEGORY_AUTO` budgets exist.

   * **v1.8.0 Sync & E2EE:**

     * Verify new `budgets`, `recurring_transactions`, and `transactions` columns round-trip through `SyncCryptoProvider` (E2EE on/off) and `SyncEngine` Wave 2/3 HLC merge without losing credit hold accuracy.

2. **Multi-Platform Build Check:**

   * Compile `commonMain`, `androidMain`, `jvmMain`, and `wasmJsMain`/`jsMain` and run `./gradlew testDebugUnitTest` / `jvmTest` to confirm zero build or test regressions.