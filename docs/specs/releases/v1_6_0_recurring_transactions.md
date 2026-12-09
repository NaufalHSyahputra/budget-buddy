# Feature Specification: Recurring Transactions & Smart Pattern Detection (v1.6.0)

**Module:** Recurring Series Engine, Dual Execution Mode (`Manual 1-Tap Confirm` vs. `Auto-Record`), Automatic Pattern Detector, Occurrence Lifecycle & Projected Transactions UI

**Version:** 1.6.0

**Depends On:** [design system](../../design_system.md) (v1.5.2/v1.5.3), [v1.5.1 Modular Dashboard Widgets](v1_5_1_modular_dashboard_widgets.md), [v1.5.0 Savings & Investments](v1_5_0_savings_investments.md)

**Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`) — *Do not modify or add `iosMain`*

**Architecture:** 100% Offline Local-First SQLite Engine (`commonMain`), Deterministic Pattern Detection, Zero Cloud Telemetry

## 1. Overview & Design Philosophy

**BudgetBuddy v1.6.0** introduces a comprehensive **Recurring Transactions** engine inspired by Sure's pattern-detection and occurrence-lifecycle model, adapted specifically for Indonesian personal finance habits and BudgetBuddy's **v1.5.3** visual language (*Catppuccin Latte Warm & Mocha*, `PastelIconBubble`, `TactileWalletCard`, and `tabular-nums` IDR formatting).

### Core Architectural Pillars

1. **User-Selectable Dual Execution Mode per Series:**

   * **`MANUAL_CONFIRM` (1-Tap Confirm — Default):** Ideal for Indonesian variable utility bills (*listrik PLN, air PDAM, kuota internet*) and manual QRIS/Virtual Account payments (*kos, cicilan PayLater*). Notifies the user on H-1 / due date and presents a 1-tap **`Confirm & Pay`** action (allowing quick amount adjustment before posting) or **`Skip`**.

   * **`AUTO_RECORD` (Automatic Wallet Posting):** Ideal for fixed auto-debit subscriptions (*Netflix, Spotify, iCloud, Google One, YouTube Premium*), recurring monthly salary (`INCOME`), or automated wallet-to-wallet transfers (`TRANSFER`). Automatically creates the real transaction, updates the linked `Wallet` balance on the due date, sends a confirmation notification, and provides an instant **`Undo`** safeguard.

2. **100% Local Automatic Pattern Detection + Manual Creation:**

   * Automatically scans local SQLite transaction history using circular date clustering (`±5 days` across month boundaries), normalized merchant grouping, and 6-month amount variance tracking, while letting users create or convert any transaction via **`Make Recurring`**.

3. **Streamlined Single-Amount Series & 2-Option Mid-Schedule Price Adjustment:**

   * Keep `AddEditRecurringSheet` simple with **one base amount (`amount_idr`)** per series (no complex multi-tier schedules). Whenever a user edits an occurrence's amount—either during **`Confirm`** or by tapping an upcoming **`Projected`** occurrence—present a simple 2-option scope selector: **`This occurrence only`** vs. **`This & future occurrences`**, while keeping past `PAID` transactions locked.

4. **Exclusion of Savings & Investments Transfers:**

   * Following Sure's investment-account exclusion principle and BudgetBuddy's v1.5.0 architecture, `ASSET_TRANSFER` movements into **Savings Pockets** or **Investments** (Deposito/Gold) are excluded from automatic bill/income detection so routine wealth-building allocations are never misclassified as expenses or payroll.

## 2. Database Schema (`commonMain` SQLite)

Add non-destructive migrations preserving all v1.0–v1.5.3 tables:

### 2.1 `recurring_series` Table

| Column | Type | Description | 
| ----- | ----- | ----- | 
| `id` | `TEXT PRIMARY KEY` | UUID | 
| `title` | `TEXT NOT NULL` | User-facing series name (e.g., `"Spotify Premium"`, `"Listrik PLN"`, `"Gaji Bulanan"`) | 
| `matched_raw_name` | `TEXT NULL` | Merchant or title normalized for matching | 
| `type` | `TEXT NOT NULL` | `EXPENSE`, `INCOME`, or `TRANSFER` | 
| `execution_mode` | `TEXT NOT NULL` | `MANUAL_CONFIRM` (default) or `AUTO_RECORD` | 
| `amount_idr` | `INTEGER NOT NULL` | Base expected/average amount in `Long` IDR | 
| `is_variable_amount` | `INTEGER NOT NULL` | `0` fixed amount, `1` variable bill (e.g., electricity/water) | 
| `amount_min_idr` | `INTEGER NULL` | Trailing 6-month minimum observed amount (`Long` IDR) | 
| `amount_max_idr` | `INTEGER NULL` | Trailing 6-month maximum observed amount (`Long` IDR) | 
| `wallet_id` | `TEXT NOT NULL` | Source `Wallet` (`EXPENSE` / `TRANSFER`) or destination `Wallet` (`INCOME`) | 
| `destination_wallet_id` | `TEXT NULL` | Target `Wallet` ID when `type == TRANSFER` | 
| `category_id` | `TEXT NULL` | Linked category ID (`NULL` for `TRANSFER`) | 
| `cadence` | `TEXT NOT NULL` | `WEEKLY`, `BIWEEKLY`, `MONTHLY`, `QUARTERLY`, or `YEARLY` | 
| `day_of_month` | `INTEGER NULL` | `1..31` for `MONTHLY` / `QUARTERLY` / `YEARLY` (clamped to month end, e.g., `31` $\rightarrow$ `28`/`29` in Feb) | 
| `day_of_week` | `INTEGER NULL` | `1..7` (ISO Monday–Sunday) for `WEEKLY` / `BIWEEKLY` | 
| `weekend_adjustment` | `TEXT NOT NULL` | `NONE`, `PREVIOUS_FRIDAY`, or `NEXT_MONDAY` | 
| `next_due_date_epoch` | `INTEGER NOT NULL` | Next scheduled calendar date stored as UTC midnight epoch millis | 
| `last_paid_date_epoch` | `INTEGER NULL` | Most recent settled occurrence date | 
| `end_date_epoch` | `INTEGER NULL` | Optional end date (`NULL` = indefinite) | 
| `status` | `TEXT NOT NULL` | `SUGGESTED`, `ACTIVE`, `PAUSED`, or `INACTIVE` | 
| `source` | `TEXT NOT NULL` | `AUTO_DETECTED` or `MANUAL` | 
| `reminder_days_before` | `INTEGER NOT NULL` | Default `1` (H-1 notification; `0` = due day only, `-1` = disabled) | 
| `notes` | `TEXT NULL` | Optional user note | 
| `created_at` | `INTEGER NOT NULL` | Epoch millis | 
| `updated_at` | `INTEGER NOT NULL` | Epoch millis | 

The nominal schedule cursor preserves dates across weekend shifts. Calendar dates use UTC keys so changing time zones preserves the scheduled day. Posted transactions use the local scheduled date.

### 2.2 `recurring_occurrences` Table

| Column | Type | Description | 
| ----- | ----- | ----- | 
| `id` | `TEXT PRIMARY KEY` | UUID | 
| `series_id` | `TEXT NOT NULL` | Foreign key to `recurring_series.id` | 
| `scheduled_date_epoch` | `INTEGER NOT NULL` | Expected due date for this cycle | 
| `expected_amount_idr` | `INTEGER NOT NULL` | Projected `Long` IDR amount | 
| `actual_amount_idr` | `INTEGER NULL` | Actual paid/recorded `Long` IDR amount (supports variable bills) | 
| `status` | `TEXT NOT NULL` | `UPCOMING`, `DUE_TODAY`, `OVERDUE`, `PAID`, `SKIPPED`, or `MISSED` | 
| `linked_transaction_id` | `TEXT NULL` | Foreign key to created/matched `transactions.id` when `PAID` | 
| `resolved_at_epoch` | `INTEGER NULL` | Timestamp when confirmed, auto-recorded, or skipped | 

## 3. Dual Execution Engine & Amount Change Handling (`RecurringExecutionEngine`)

Evaluated deterministically on app launch/foreground, after new transactions are saved, and via the local Android alarm or the running Desktop and Web app:

### 3.1 `MANUAL_CONFIRM` Flow (1-Tap User Confirmation)

1. **Horizon Generation:** Materializes upcoming occurrences for at least the next **30 days** as `UPCOMING` (`Projected`).

2. **Due Transition:** When `today == scheduled_date_epoch`, transitions status to `DUE_TODAY`; when `today > scheduled_date_epoch`, transitions to `OVERDUE`.

3. **1-Tap Confirmation (`ConfirmOccurrenceSheet`):**

   * Pre-fills `actual_amount_idr = expected_amount_idr`, `wallet_id`, `category_id`, and `date = today` (all editable in 1 tap).

   * Confirming creates the real transaction in `transactions`, updates the `Wallet` balance, links `linked_transaction_id`, marks the occurrence `PAID`, recalculates trailing 6-month `amount_min_idr` / `amount_max_idr` if `is_variable_amount == true`, and advances `next_due_date_epoch`.

4. **Skip Occurrence (`Skip`):**

   * Marks the current occurrence `SKIPPED` without modifying any wallet balance and advances `next_due_date_epoch` to the next cycle.

### 3.2 `AUTO_RECORD` Flow (Automatic Wallet Posting)

1. **On-Time Execution:** Whenever an `ACTIVE` series with `execution_mode == AUTO_RECORD` has `scheduled_date_epoch <= today`:

   * Automatically inserts the transaction (`EXPENSE`, `INCOME`, or `TRANSFER`) dated on `scheduled_date_epoch` into `transactions` and updates the source/destination `Wallet` balance(s).

   * Marks the occurrence `PAID` with `linked_transaction_id` and advances `next_due_date_epoch`.

   * Fires a local notification (`"Auto-recorded: <Title> · Rp <Amount>"`) and surfaces an in-app **`Undo`** banner/snackbar for 10 seconds (or via occurrence history) that reverses the wallet balance and converts the occurrence to `SKIPPED` if tapped.

2. **Offline Catch-Up Safety Guard:**

   * If the app was not opened for multiple months, `AUTO_RECORD` processes **at most 1 overdue cycle** (the most recent scheduled occurrence) and marks older unrecorded gaps as `MISSED`, preventing sudden multi-month balance shocks.

### 3.3 Streamlined Handling of Next-Month / Mid-Schedule Amount Changes

To keep recurring schedules simple without multi-tier tables while supporting price hikes or fluctuating bills:

1. **Single Base Amount on Form:** `AddEditRecurringSheet` stores a single base `amount_idr` on `recurring_series`.

2. **2-Option Scope Selector When Editing an Amount:**

   * Whenever a user edits the amount on an upcoming **`Projected`** item (applicable to both `MANUAL_CONFIRM` and `AUTO_RECORD` before its due date) or inside **`ConfirmOccurrenceSheet`** (`MANUAL_CONFIRM`), display a compact 2-choice selector when `editedAmount != expected_amount_idr`:

     * **`This occurrence only` (Default when `is_variable_amount == true`):** Updates only the current occurrence (`expected_amount_idr` if still `UPCOMING`, or `actual_amount_idr` when confirming `PAID`), leaving `recurring_series.amount_idr` and subsequent cycles unchanged.

     * **`This & future occurrences` (Default when `is_variable_amount == false`):** Updates `recurring_series.amount_idr = editedAmount`, updates the current occurrence (`expected_amount_idr` / `actual_amount_idr`), and recalculates all future `UPCOMING` projected occurrences to `editedAmount`.

3. **Historical Ledger Lock:**

   * All previously settled occurrences (`status == PAID`) remain strictly locked at their recorded `actual_amount_idr` and linked `transactions` row—never retroactively altered by future series edits.

### 3.4 Auto-Matching Manual Logs to Projected Occurrences

* If a user manually logs a transaction (e.g., via Quick Template or `+` button) matching an active `MANUAL_CONFIRM` series' normalized merchant/category within `±5 days` of `scheduled_date_epoch`, automatically link `linked_transaction_id`, mark the occurrence `PAID`, and advance `next_due_date_epoch` so the user is never prompted to pay twice.

## 4. Automatic Pattern Detection & Stale Cleanup (`RecurringPatternDetector`)

### 4.1 5-Criteria Detection Algorithm

Runs locally against `transactions` (excluding `ASSET_TRANSFER` savings/investment entries and transactions already linked to an active series):

1. **Merchant / Title Normalization:** Lowercases title, strips trailing dates, invoice numbers, and store branch codes, and groups matching descriptions.

2. **Consistent or Bounded-Variance Amount:** Detects fixed amounts ($\pm 5\%$ tolerance) as well as bounded variable utility bills (up to $\pm 35\%$ variance over the trailing 6 months, flagging `is_variable_amount = true`).

3. **Circular Date Clustering (`±5 Days`):** Computes circular day-of-month distance so end-of-month / start-of-month dates (`28, 29, 30, 31, 1, 2`) cluster into a single monthly cadence:

   $$
   \Delta_{\text{circular}}(d_1, d_2) = \min\left(\vert{}d_1 - d_2\vert{},\; 30 - \vert{}d_1 - d_2\vert{}\right) \le 5
   $$

4. **Minimum Frequency:** At least **3 occurrences within the trailing 90 days**.

5. **Recent Activity:** Most recent occurrence occurred within the **trailing 45 days**.

* **Suggestion Lifecycle:** Qualifying patterns are inserted with `status = SUGGESTED` (defaulting to `MANUAL_CONFIRM`) and surfaced in **`More -> Recurring`** with 1-tap **`Activate`** (allowing mode choice between *1-Tap Confirm* and *Auto-Record*) or **`Dismiss`**.

### 4.2 Stale Series Cleanup (`Clean Up Stale`)

* Automatically transitions `ACTIVE` series with **2 consecutive missed cycles** (`>= 60 days` past `next_due_date_epoch` for auto-detected series; `>= 180 days` for manual series) to `INACTIVE`, removing them from future projections while preserving historical records.

## 5. Cross-Screen UI & Navigation Integration (v1.5.3 Design Parity)

All screens use **Catppuccin Latte Warm & Mocha** tokens, `PastelIconBubble`, `TactileWalletCard` mini-chips, `Plus Jakarta Sans` headers, and `tabular-nums` IDR typography:

1. **`More -> Recurring` (`RecurringScreen`):**

   * **Detected Patterns Banner:** Highlights `SUGGESTED` recurring patterns discovered from history with 1-tap **`Confirm`** / **`Dismiss`** buttons.

   * **Segmented Filter Tabs:** `Bills & Subscriptions` (`EXPENSE`), `Recurring Income` (`INCOME`), `Transfers` (`TRANSFER`), and `Inactive`.

   * **Series Cards (`18.dp` radius):** Displays `PastelIconBubble`, series title, cadence & next due date (`"Monthly · Due 15 Dec"`), execution-mode pill (`"1-Tap Confirm"` vs. `"Auto-Record"`), `tabular-nums` amount (or range `"~Rp 340.000"` for variable bills), and quick pause/edit actions.

   * **Header Actions:** **`+ Add`** button and overflow menu for **`Scan History`** and **`Clean Up Stale`**.

2. **`AddEditRecurringSheet` (Create / Edit Form):**

   * Type selector (`Expense` | `Income` | `Transfer`), Title, single Base Amount (`amount_idr`) + **`Variable bill amount`** toggle, **`Execution Mode`** segmented selector (**`1-Tap Confirm`** vs. **`Auto-Record`** with clear helper text), `Wallet` picker (plus destination `Wallet` for transfers), `Category` picker (`PastelIconBubble`), `Cadence` chips (`Weekly`, `Biweekly`, `Monthly`, `Quarterly`, `Yearly`), due day selector, `Weekend Adjustment` (`None` | `Friday before` | `Monday after`), and `Reminder` (`H-1` | `Due day` | `Off`).

   * When editing `amount_idr` on an existing `ACTIVE` series, automatically updates future `UPCOMING` occurrences while leaving past `PAID` occurrences untouched.

3. **Transaction Details -> `Make Recurring` + Duplicate Guard:**

   * Adds a **`Make Recurring`** action button on transaction detail sheets that pre-fills `AddEditRecurringSheet`.

   * **Duplicate Prevention Check:** If a series already covers that merchant/category within `±5 days`, displays an inline warning banner (*"Already covered by ''"*) with **`View Existing`** or **`Create Separate Anyway`**.

4. **`Transaction` Tab — `Projected` Section:**

   * In the default unfiltered `Transaction` ledger, displays a collapsible/pinned **`Projected (Next 14 Days)`** card at the top listing upcoming occurrences with a **`Projected`** pastel badge, `PastelIconBubble`, `tabular-nums` amount, and inline **`Confirm`** / **`Skip`** buttons. Tapping a `Projected` row lets the user adjust its amount with the 2-option scope selector (`This occurrence only` vs. `This & future occurrences`) before its due date.

5. **`Home` Dashboard Integration (`Upcoming in 30 Days` & Hero Committed Bills):**

   * **`Upcoming in 30 Days` Widget (v1.5.1):** Automatically includes `UPCOMING`, `DUE_TODAY`, and `OVERDUE` `EXPENSE` recurring occurrences alongside Credit/PayLater, Borrow & Lend, and Time Deposit maturities.

   * **Hero Safe-to-Spend Awareness:** When unpaid `EXPENSE` recurring occurrences remain in the current payday cycle, displays a subtle tonal footnote (`"Includes Rp <CommittedBills> upcoming recurring bills this cycle"`).

## 6. Automated Verification (`commonTest` & Multi-Platform Build)

1. **Dual Execution Mode Tests:** Verify `MANUAL_CONFIRM` transitions `UPCOMING` $\rightarrow$ `DUE_TODAY` $\rightarrow$ `OVERDUE` without altering wallet balances until confirmed, and verify `AUTO_RECORD` posts transactions automatically on due date, supports `Undo`, and caps offline catch-up at 1 cycle.

2. **Amount Change Scope & Historical Lock Tests:** Verify editing an occurrence amount with `This occurrence only` leaves `recurring_series.amount_idr` and next-month projections unchanged, while `This & future occurrences` updates `recurring_series.amount_idr` and all future `UPCOMING` occurrences without altering past `PAID` transactions.

3. **Auto-Matching & Variable Bill Tests:** Verify manual transaction logs within `±5 days` auto-link to `MANUAL_CONFIRM` occurrences, and verify variable bill confirmation updates trailing 6-month min/max estimates.

4. **Circular Date Pattern Detection & Exclusion Tests:** Verify circular clustering across month boundaries (`30th` $\rightarrow$ `1st` $\rightarrow$ `31st` = distance $\le 2$ days), 3-occurrence / 45-day recency rules, exclusion of Savings/Investments `ASSET_TRANSFER` entries, and stale series cleanup after 2 missed cycles.

5. **Multi-Platform Build & Regression Check:** Verify `AppInfo.VERSION_NAME == "1.6.0"`, compile `commonMain`, `androidMain`, `jvmMain`, and `wasmJsMain`/`jsMain`, and run `./gradlew testDebugUnitTest` / `jvmTest`.
