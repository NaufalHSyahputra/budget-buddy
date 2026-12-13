# Borrow & Lend (Hutang & Piutang) (v1.1)

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Module:** Transactions, Wallets & Accounts, Budgets & More
- **Version:** 1.1 (Replaces standalone *Talangan / Split Bill* spec)
- **Architecture:** Local-First SQLite (`Long` integer IDR, atomic transactions)

---

## 1. Overview & Problem Statement

In daily personal finance across Indonesia, lending money to friends or family (*piutang*), taking informal personal loans or office cash advances (*hutang / kasbon*), and covering group bills via QRIS (*talangan / split bill*) are closely related cash movements. Treating these movements as standard **Expense** or **Income** entries distorts monthly cashflow reports and triggers false budget overspending—while failing to track **who** owes **how much**.

The **Borrow & Lend (Hutang & Piutang)** module provides a unified, lightweight ledger for personal debts and receivables that:
1. Tracks outstanding balances per **Person / Counterparty** (`Budi`, `Andi`, `Kantor`, etc.) without requiring invasive phone contact permissions.
2. Separates **Pure Loans** (principal transfers that should not affect spending budgets) from **Expense-Linked Split Bills** (where only the user's personal share counts toward category budgets).
3. Supports partial repayments, full settlements, optional due-date reminders, and **Write-Off (*Ikhlaskan*)** conversion when an uncollectible receivable is absorbed as an expense.

---

## 2. Core Domain Concepts & Accounting Rules

### 2.1 Debt Direction (`direction`)

* **`LEND` (*Piutang* — Money Lent / Owed to You):**
  * Cash leaves the user's selected wallet (`wallet.balance -= amount`).
  * Increases the counterparty's receivable balance (`Owed to You`).
* **`BORROW` (*Hutang* — Money Borrowed / You Owe):**
  * Cash enters the user's selected wallet (`wallet.balance += amount`).
  * Increases the counterparty's payable balance (`You Owe`).

### 2.2 Pure Loan vs. Expense-Linked Split Bill

To preserve accurate **Payday Cashflow** and **Budget** analytics:

| Mode | Creation Trigger | Wallet Balance Impact | Payday Income/Expense & Budget Impact |
| :--- | :--- | :--- | :--- |
| **Pure Lend** | `New Transaction -> Debt/Loan (Lend)` | `wallet -= amount` | **Neutral (`0`)** — Excluded from monthly Income/Expense and category budgets. |
| **Pure Borrow** | `New Transaction -> Debt/Loan (Borrow)` | `wallet += amount` | **Neutral (`0`)** — Excluded from monthly Income/Expense and category budgets. |
| **Split Bill / Talangan** | `New Expense -> Split / Lend Part of This` (`Total = T`, `Lent = L`, `My Share = T - L`) | `wallet -= T` | Only **`My Share` (`T - L`)** is recorded as an `EXPENSE` against the chosen category & budget. **`L`** is recorded as a `LEND` receivable. |

### 2.3 Repayments, Settlements & Write-Offs

1. **Repayment / Settlement (`REPAYMENT`):**
   * **Collecting a Receivable (`LEND` payback):** Increases receiving `wallet.balance += repayAmount` and reduces remaining owed on the debt record. Excluded from monthly **Income** stats.
   * **Paying Back a Debt (`BORROW` payback):** Deducts paying `wallet.balance -= repayAmount` and reduces remaining payable on the debt record. Excluded from monthly **Expense** stats.
   * Supports **partial installments** (`repayAmount < remainingAmount`) as well as **1-tap full settlement** (`repayAmount == remainingAmount`).
2. **Write-Off Receivable (*Ikhlaskan / Hapus Piutang*):**
   * If a borrower never repays a `LEND` balance (or forgives a small rounding difference), the user can trigger **Write Off Remaining**.
   * Marks the debt record as `WRITTEN_OFF` (`remaining = 0`) and atomically inserts an `EXPENSE` transaction for the written-off amount (defaulting to the linked category if created from a split bill, or a user-selected Expense category such as *Gifts / Social* or *Other Expense*) **without** deducting physical wallet cash again (since cash already left the wallet when lent).

---

## 3. Database Schema Design

### 3.1 `debt_records` Table

Stores the master obligation header per loan or split-bill receivable:
* `id` (`TEXT PRIMARY KEY`): UUID string.
* `direction` (`TEXT NOT NULL`): `'LEND'` (*Piutang*) or `'BORROW'` (*Hutang*).
* `counterparty_name` (`TEXT NOT NULL`): Trimmed person/entity name (indexed case-insensitively for grouping and autocomplete).
* `principal_amount` (`INTEGER NOT NULL`): Initial lent or borrowed whole IDR amount (`> 0`).
* `remaining_amount` (`INTEGER NOT NULL`): Current unsettled whole IDR balance (`>= 0`).
* `wallet_id` (`TEXT NOT NULL`, FK -> `accounts.id`): Source wallet (for `LEND`) or destination wallet (for `BORROW`).
* `linked_expense_tx_id` (`TEXT NULL`, FK -> `transactions.id` `ON DELETE SET NULL`): Populated when created via **Split Bill / Talangan** on an Expense transaction.
* `fallback_category_id` (`TEXT NULL`, FK -> `categories.id`): Stores the original Expense category (if split bill) to pre-fill in case of a future Write-Off.
* `note` (`TEXT NULL`): Optional description (e.g., `"Pinjam servis motor"` or `"Split bill makan siang"`).
* `due_date` (`TEXT NULL`): Optional ISO date (`YYYY-MM-DD`) for repayment reminder.
* `status` (`TEXT NOT NULL DEFAULT 'OPEN'`): `'OPEN'`, `'SETTLED'`, or `'WRITTEN_OFF'`.
* `created_at` (`TEXT NOT NULL`): ISO timestamp (`LocalDateTime`).

### 3.2 `transactions` Table Extensions

Connects every cash movement to the unified ledger so wallet balances reconcile 100% deterministically:
* `debt_record_id` (`TEXT NULL`, indexed, `ON DELETE CASCADE`): Links initial loan disbursements/receipts and subsequent repayments to `debt_records.id`.
* `debt_entry_role` (`TEXT NULL`): `'INITIAL_LEND'`, `'INITIAL_BORROW'`, `'COLLECT_LEND'`, `'REPAY_BORROW'`, or `'WRITE_OFF_EXPENSE'`.
* **Cashflow Query Rule:** Transactions with `debt_entry_role IN ('INITIAL_LEND', 'INITIAL_BORROW', 'COLLECT_LEND', 'REPAY_BORROW')` are excluded from monthly **Income** and **Expense** cashflow totals and category budgets, while remaining visible in wallet transaction histories with clear `Piutang` / `Hutang` / `Pelunasan` badges.

---

## 4. UI & UX Specifications

### 4.1 Entry Point A — Direct `Debt / Loan` Mode in Add Transaction Wizard

* **4-Way Segmented Switcher in Step 1:** `Expense` | `Income` | `Transfer` | `Debt` (equal-width centered pill segments).
* **Step 1 (`Debt` Mode):**
  * Sub-pill direction toggle: **`Lend` (Piutangi)** vs. **`Borrow` (Hutangi)**.
  * Standard IDR `Amount` field + `Calc` ON/OFF numeric keypad.
  * `Wallet` selector row (source wallet for `Lend`; receiving wallet for `Borrow`).
* **Step 2 (`Debt` Mode):**
  * **Person / Counterparty Input:** Text input with instant autocomplete chips populated from previously used `counterparty_name` values (no OS Contacts permission required).
  * **Date & Time Picker** row + optional **Due Date** row.
  * **Description / Note** input field + `Save Record` CTA.

### 4.2 Entry Point B — `Split / Lend Part of This` on Expense Step 2

* On **New Transaction (Expense Step 2)**, displays a clean toggle card: **`Split / Lend Part of This`** (*"Track someone's share as Piutang without inflating your budget"*).
* When toggled ON, expands smoothly inline (`AnimatedVisibility`) with two compact fields:
  1. **Person / Counterparty** (with recent name chips).
  2. **Lent Amount (`Bagian Ditalangi`)**: Defaults to full amount (`100%` talangan) or editable to any partial amount (`< Total Paid`), displaying a live caption: *"Your Expense: Rp [Total - Lent] · Piutang: Rp [Lent]"*.
* Saving executes a single atomic SQLite transaction creating the personal `EXPENSE` (`Total - Lent`) and the `LEND` `debt_record` (`Lent`).

### 4.3 Borrow & Lend Overview Hub (`More -> Borrow & Lend` + Summary Card)

* Accessible from **More / Settings** (under **Master Data** with open count badge, e.g., `Borrow & Lend (3 open)`) and via a compact summary card on **Wallets & Accounts**:
  * **Top 2-Column Summary Card:**
    * **Owed to You (`Piutang`):** Sum of `remaining_amount` where `direction = 'LEND'` and `status = 'OPEN'` (Emerald/Sapphire accent).
    * **You Owe (`Hutang`):** Sum of `remaining_amount` where `direction = 'BORROW'` and `status = 'OPEN'` (Amber/Crimson accent).
  * **Filter Tabs:** `All Open` | `Owed to You` | `You Owe` | `Settled`.
  * **Counterparty-Grouped List:** Groups open records by `counterparty_name` (e.g., **Budi — Net Owed to You: Rp 225.000**), expanding to show individual loans/split bills, creation dates, and optional due-date countdown pills.

### 4.4 Debt Detail & Settlement Bottom Sheet

Tapping any open `LEND` or `BORROW` item opens a content-hugging **Debt Detail Bottom Sheet**:
* **Progress & Breakdown Header:** Displays `Principal`, `Paid So Far`, and `Remaining Balance` with a clean progress bar.
* **Repayment History List:** Chronological list of partial installments recorded against this debt.
* **Primary Actions:**
  1. **`Record Payment` (`Catat Pembayaran / Pelunasan`):** Opens a compact settlement sheet pre-filled with `remaining_amount` (editable for partial installments), target `Wallet`, and `Date & Time`.
  2. **`Write Off Remaining` (`Ikhlaskan Sisa` — `LEND` only):** Secondary outlined action with confirmation prompt allowing the user to convert uncollectible remaining receivable into an Expense entry.
  3. **`Delete Record`:** Atomically deletes the debt record and reverts all associated wallet balance changes.

---

## 5. Edge Cases & Validation Rules

* **Validation:** `counterparty_name` must be non-blank; `principal_amount > 0`; in Split Bill mode, `0 < lentAmount <= totalExpenseAmount` (if `lentAmount == totalExpenseAmount`, `My Share = Rp 0` and no personal Expense transaction is created—only the `LEND` record is created).
* **Over-Settlement Guard:** `repayAmount` cannot exceed `remaining_amount` (`1 <= repayAmount <= remaining_amount`).
* **Atomic Deletion Integrity:** Deleting a linked Split Bill `EXPENSE` prompts the user whether to also delete the associated `LEND` record or keep it as a standalone receivable.
