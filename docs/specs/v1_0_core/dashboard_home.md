# Dashboard / Home Overview (v1)

[Docs index](../../INDEX.md) · [Core specs](../../INDEX.md#core-specs)

> **Status:** Partially superseded by [v1.5.1 Modular Dashboard Widgets](../releases/v1_5_1_modular_dashboard_widgets.md), [v1.5.2 Expressive Pastel UI](../releases/v1_5_2_expressive_pastel_ui.md), [v1.7.0 Desktop & Web Workspace](../releases/v1_7_0_desktop_web_keyboard.md), [v1.7.2 Reactive Mascot](../releases/v1_7_2_reactive_mascot.md), and [v2.0.0 Automation Inbox](../releases/feature_spec_v2_0_staging_inbox_deterministic_rule_engine.md).

## 1. Overview & Design Principles

The **Dashboard / Home Overview** is the primary landing screen of **BudgetBuddy**. Designed strictly as a **read-only presentation and navigation hub**, it surfaces real-time liquid balances, payday-aligned cashflow, top-utilized budgets, credit card due alerts, and recent ledger activity without exposing inline data-mutation or configuration controls on the home screen.

* **Strictly Read-Only Surface:** The Dashboard never modifies financial records or global preferences directly; all data mutations occur within dedicated module screens or modals, and global payday rules live inside **Settings**.
* **Payday-Anchored Cashflow:** Cashflow summaries automatically follow the user's global payday cycle—including weekend shift adjustments—rather than forcing a rigid calendar month.
* **Public-Space Privacy:** Includes a one-tap **Privacy Mask** toggle to obscure all monetary figures (`Rp ••••••`) when checking balances in public.
* **Clutter-Free Quick Entry:** Provides a clean primary `+` button to launch the transaction entry sheet (keeping pinned templates inside the entry sheet itself to keep the home layout clean).

---

## 2. Global Payday Cycle Engine (Configured in Settings)

While configured inside the **Settings** module, the **Dashboard** consumes the global payday cycle rules to compute the active cashflow window:

### 2.1 Configuration Parameters (Stored in Settings)

* **Global Payday Day:** Integer day of the month (`1–31`, defaulting to `1`).
* **Weekend Adjustment Rule:** Determines how a payday is shifted when the nominal date falls on a Saturday or Sunday:
  1. **Exact Date (Default):** No shift; the cycle starts on the exact calendar date regardless of weekday.
  2. **Previous Friday:** If the payday falls on Saturday (`-1 day`) or Sunday (`-2 days`), the effective start date shifts backward to the preceding Friday.
  3. **Next Monday:** If the payday falls on Saturday (`+2 days`) or Sunday (`+1 day`), the effective start date shifts forward to the following Monday.

### 2.2 Active Cycle Boundary Calculation

1. **Month-End Clamping:** For any given month, the nominal payday is first clamped to the final day of that month (e.g., `31` becomes `28` or `29` in February).
2. **Weekend Shift Application:** The configured **Weekend Adjustment Rule** is applied to the clamped date to yield the **Effective Payday**.
3. **Active Range Selection:** Comparing today's local date against adjacent Effective Paydays, the active cycle runs from the most recent Effective Payday ($\le \text{Today}$) at `00:00:00` local time through the day immediately preceding the next Effective Payday at `23:59:59` local time (translated to UTC boundaries for querying).
4. **Cross-Module Inheritance:** This global payday date also serves as the default value when creating a new **Payday** repeated budget in the **Budgets** module.

---

## 3. Screen Layout & Component Specifications (Top to Bottom)

### 3.1 Hero Card: Net Liquid Balance & Privacy Mask

* **Total Balance Calculation:** Sums `Current Balance` across all accounts where **Exclude from Total Balance** is disabled (`false`). Accounts in the **Credit Card** group and user-excluded savings accounts are automatically omitted.
* **Privacy Mask Toggle:** An eye icon button next to the Total Balance toggles global masking on the Dashboard, replacing all Rupiah amounts across every Dashboard widget with `Rp ••••••`.

### 3.2 Horizontal Wallet Strip

* **Complete Account Visibility:** Renders a horizontally scrollable row of compact account cards ordered by each account's **Display Order**.
* **Included Accounts:** Displays **all** user accounts—including **Credit Card** accounts and accounts marked **Exclude from Total Balance**—so users can check every wallet at a glance without switching tabs.
* **Card Contents & Badges:** Each card shows the account icon, account name, and `Current Balance` (or available credit indicator for Credit Cards), along with a subtle visual badge (e.g., *Excluded* or *Credit Card*) for non-liquid accounts.
* **Navigation Action:** Tapping any wallet card opens its corresponding **Account Detail** screen.

### 3.3 Payday Cashflow Summary Card

* **Active Period Header:** Displays the formatted local date range of the current global payday cycle (e.g., *25 Nov – 24 Dec*).
* **Three Core Metrics:**
  * **Income (Green):** Sum of all **Income** transactions within the active payday cycle, excluding hidden system categories (**Initial Balance** and **Balance Correction**).
  * **Expense (Red):** Sum of all **Expense** transactions within the active payday cycle, excluding hidden system categories (**Initial Balance** and **Balance Correction**).
  * **Net Cashflow:** Calculated as $\text{Income} - \text{Expense}$ for the active cycle.
* **Transfer Exclusion:** Inter-wallet **Transfer** transactions are excluded from both Income and Expense totals.

### 3.4 Top Active Budgets Snapshot

* **Selection & Ranking:** Queries all currently active budgets (both **One-Time** and **Repeated**) and ranks them in descending order by utilization percentage ($\frac{\text{Spent}}{\text{Effective Limit}} \times 100\%$).
* **Display Cap:** Renders a maximum of **3 to 4 budget cards** with the highest utilization percentages so near-limit categories receive immediate attention.
* **Card Contents:** Displays the category icon, category name, period badge, **Spent vs. Effective Limit** text, and the standard linear progress bar (where `100%` equals $\text{Spent} = \text{Effective Limit}$).
* **Navigation Actions:** Tapping a budget card opens its **Budget Detail** screen; a **See All** link in the section header navigates to the full **Budgets Overview** screen (and an empty-state prompt appears if no active budgets exist).

### 3.5 Credit Card Due Alert Banner (Conditional)

* **Visibility Trigger:** Appears only when one or more **Credit Card** accounts have an unpaid `Statement Balance > 0` whose upcoming `Due Date` is within the alert window (e.g., within 7 days) or overdue.
* **Banner Contents & Action:** Displays the card name, statement balance due, days remaining (or overdue status), and a **Pay Bill** shortcut button that navigates directly to the **Transfer** entry sheet pre-filled with the credit card as Destination Wallet and the Statement Balance as the amount.

### 3.6 Recent Transactions & Clean Quick-Entry Trigger

* **Recent Transactions List:** Displays the **5 most recent transactions** ordered reverse-chronologically by transaction timestamp (`Created At` as tie-breaker), showing category/transfer icon, description (or category/wallet label), wallet name, local date/time, and semantically colored amount (**Green** for Income, **Red** for Expense, **Blue** for Transfer, **Gray** for hidden system categories).
* **Navigation Actions:** Tapping a transaction row opens its detail/edit view; a **See All** link navigates to the full **Transactions History** screen.
* **Primary `+` Action Button:** A clean floating/bottom `+` button launches the **Quick-Entry Transaction Sheet** (where **Pinned Templates** remain housed to preserve a clean Dashboard layout).

---

## 4. Cross-Module Notes & Settings Alignment

* **Settings Module Dependency:** Introduces two global settings under **Settings → Payday Cycle**: `global_payday_day` (`1–31`, default `1`) and `payday_weekend_rule` (`exact`, `previous_friday`, `next_monday`, default `exact`).
* **Zero Direct Mutations:** Confirming the architectural boundary, no balance edits, budget adjustments, or payday changes are performed inline on the Dashboard; all updates flow back automatically when underlying module records change.
