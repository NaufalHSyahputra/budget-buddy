# Budgets (v1)

[Docs index](../../INDEX.md) · [Core specs](../../INDEX.md#core-specs)

> This baseline covers category budgets. For added-only budgets, installment commitments, and Daily Safe-to-Spend, see [v1.9.0](../releases/v1_9_0_added_only_budgets_installments_safe_to_spend.md).

## 1. Overview & Design Principles

The **Budgets** module provides flexible, opt-in spending guardrails across **BudgetBuddy**. Designed to accommodate both Indonesian payday-driven spending habits and flexible multi-duration budgeting without heavy zero-based envelope accounting overhead, every budget operates independently and tracks real-time category expenses.

* **Opt-In & Independent:** Users create budgets only for the specific expense categories they want to control; unbudgeted categories remain completely unrestricted.
* **Strict 1-to-1 Category Binding:** Each budget monitors a single visible **Expense** category, and each category may have at most one active budget at any time to prevent overlapping tracking.
* **Two Distinct Budget Models:** Supports **One-Time Budgets** for fixed-duration events or trips, and **Repeated Budgets** for ongoing daily, weekly, monthly, payday, or custom N-day cycles.
* **Positive-Only Rollover:** Repeated budgets offer an optional rollover toggle that carries forward unspent positive balances while resetting overspent deficits to zero at the start of each new period.
* **Non-Destructive Ledger Observer:** Budgets read transaction data dynamically without generating ledger entries; editing or deleting a budget never alters historical transactions.

---

## 2. Budget Data Structure

### 2.1 Core Attributes

* **Budget ID:** A unique identifier generated automatically upon creation.
* **Category ID:** Foreign key referencing a single visible **Expense** category (including `Admin Fee`, while excluding hidden system categories `Initial Balance` and `Balance Correction`).
* **Budget Type:** Defines the lifecycle of the budget: **One-Time** or **Repeated**.
* **Base Limit:** Target spending cap in whole Indonesian Rupiah (IDR), which must be greater than zero.
* **Start Date:** Local calendar start date (`YYYY-MM-DD`) anchoring the budget's first period.
* **Period Configuration:**
  * For **One-Time Budgets:** Duration preset (**1 Day**, **1 Week**, **1 Month**, or **Custom N Days**) plus `duration_days` (`N >= 1`).
  * For **Repeated Budgets:** Recurrence interval (**Daily**, **Weekly**, **Monthly**, **Payday**, or **Custom N Days**), `payday_day` (`1–31`, applicable when interval is **Payday**), and `interval_days` (`N >= 1`, applicable when interval is **Custom N Days**).
* **Enable Rollover:** Boolean flag (applicable only to **Repeated Budgets**; defaults to `false`).
* **Scheduled Next-Period Changes:** Optional pending adjustments (`next_base_limit`, `next_rollover_enabled`) queued to take effect automatically when the next recurrence cycle starts.
* **System Timestamps:** Automatic **Created At** and **Last Updated At** timestamps stored in **UTC**.

---

## 3. Core Capabilities & Business Rules

### 3.1 One-Time Budgets

* **Purpose:** Tracks spending for temporary goals, trips, or seasonal events without automatic renewal.
* **Duration Options:** Anchored to the user-selected **Start Date**, users choose:
  * **1 Day:** Covers the single local calendar date (`00:00:00` to `23:59:59`).
  * **1 Week:** Covers 7 consecutive local calendar days starting on `Start Date`.
  * **1 Month:** Covers one calendar month from `Start Date` to the day before the same date next month (clamped to the last day of shorter months).
  * **Custom N Days:** Covers `N` consecutive local calendar days starting on `Start Date`.
* **Lifecycle & Rollover:** Once the end date passes, the budget transitions to **Expired** status and stops accumulating new transactions. Rollover is not available for One-Time Budgets.

### 3.2 Repeated Budgets

* **Purpose:** Automatically resets and tracks recurring spending limits across continuous cycles.
* **Recurrence Options:**
  * **Daily:** Resets every local calendar day (`00:00:00` to `23:59:59`).
  * **Weekly:** Repeats every 7 local calendar days starting from the weekday of `Start Date`.
  * **Monthly:** Runs from the `1st` to the last day (`28/29/30/31`) of each local calendar month.
  * **Payday:** Runs monthly from the user's configured `payday_day` (e.g., the `25th`) through the day before the next payday (e.g., the `24th` of the following month), automatically clamping to the final day of shorter months such as February.
  * **Custom N Days:** Repeats continuously in fixed blocks of `N` local calendar days measured from `Start Date` (e.g., a 14-day cycle starting on the 1st runs Days 1–14, Days 15–28, etc.).

### 3.3 Positive-Only Rollover Rule

* **Disabled (Default):** Every new cycle begins cleanly with $\text{Effective Limit} = \text{Base Limit}$.
* **Enabled (Repeated Budgets Only):** At the start of a new period, the system calculates the unspent balance from the immediately preceding period ($\text{Previous Effective Limit} - \text{Previous Spent}$):
  * **Positive Surplus ($\text{Surplus} > 0$):** Added to the new period's limit:
    $$\text{Effective Limit} = \text{Base Limit} + \text{Previous Surplus}$$
  * **Zero or Overspent ($\text{Surplus} \le 0$):** Carry-over is clamped to `0` so negative deficits never penalize the new period:
    $$\text{Effective Limit} = \text{Base Limit}$$

### 3.4 Mid-Period Edit Behavior

* **Repeated Budgets:** Modifying `Base Limit` or `Enable Rollover` while a cycle is actively underway **does not** alter historical periods or the currently running period. Instead, changes are queued and applied automatically at `00:00:00` on the first day of the **next recurrence cycle**.
* **One-Time Budgets:** Because no subsequent period exists, editing `Base Limit` updates the active budget immediately.

### 3.5 Transaction Matching & Time Zone Alignment

* **Eligible Transactions:** Sums all **Expense** transactions matching the budget's `Category ID` whose local transaction timestamp falls within the active period's local start-of-day (`00:00:00`) and end-of-day (`23:59:59`) boundaries (translated to UTC ranges for querying).
* **Credit Card Inclusion:** Expenses paid via **Credit Card** accounts count immediately toward budget usage at the time of purchase, while credit card bill payments (**Transfer** transactions) are ignored.
* **Deletion Independence:** Deleting any active or expired budget removes only the budget configuration without modifying or deleting underlying transactions.

---

## 4. User Experience & Screens

### 4.1 Budgets Overview Screen

* **Active Budgets List:** Displays each active budget card containing:
  * Category icon, category name, and period badge (e.g., *Payday • 25th*, *Weekly*, *One-Time • 10 Days*).
  * Monetary summary showing **Spent** versus **Effective Limit** (plus a small badge indicating any rolled-over bonus amount when active).
  * **Linear Progress Bar:** Scales from `0%` to `100%`, where **100% represents $\text{Spent} = \text{Effective Limit}$**. Uses semantic color states (e.g., standard/green under 80%, amber warning at 80%–99%, and red alert at $\ge 100\%$).
* **Expired One-Time Budgets Section:** Collapsible section displaying completed One-Time Budgets for historical reference or one-tap deletion.

### 4.2 Create / Edit Budget Sheet

* **Category Picker:** Lists eligible **Expense** categories, disabling or hiding categories that already have an active budget.
* **Budget Type Toggle:** Switches between **Repeated** and **One-Time**, dynamically revealing the corresponding duration/recurrence controls and the **Enable Rollover** checkbox (for Repeated Budgets).
* **Pending Change Notice:** When editing an active Repeated Budget, displays a clear notice explaining that updated limits or rollover settings will take effect starting on the next cycle's start date.

### 4.3 Budget Detail Screen

* **Progress & Period Breakdown:** Shows the large progress bar, remaining balance (or over-budget amount), active date range, and any queued next-cycle changes.
* **Scoped Transaction Feed:** Lists all expense transactions contributing to the budget within the current period, alongside a **Delete Budget** action.

---

## 5. Validation & Edge Cases

* **One Active Budget per Category:** Prevents creating a second active budget for a category that already has one; users must delete the existing budget or wait for an active One-Time Budget to expire first.
* **Positive Values Only:** Enforces `Base Limit > 0` and custom day counts `N >= 1`.
* **Category Reassignment & Deletion:** If a budgeted category is deleted via the **Categories** module's *Reassign & Delete* flow, the user is warned that the associated budget rule will also be removed (or must be deleted first), while reassigned transactions remain intact.
