# Automatic Transfer Admin Fee (v1.1)

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Module:** Transactions & Pinned Templates
- **Version:** 1.1
- **Architecture:** Local-First SQLite (`Long` integer IDR, atomic transactions)

---

## 1. Overview & Problem Statement

In Indonesia, interbank transfers (BI-FAST / Online Transfer) and e-wallet top-ups via Virtual Account frequently incur fixed administrative fees (e.g., `Rp 1.000`, `Rp 2.500`, `Rp 6.500`). Previously, recording a transfer moved funds 1:1 between wallets, forcing users to manually log a second expense transaction or suffer from minor balance discrepancies.

The **Automatic Transfer Admin Fee** feature embeds an optional `admin_fee` directly into **Transfer** transactions and **Pinned Templates**, atomically deducting both the principal and fee from the source wallet while logging the fee as a clean child expense entry.

---

## 2. Database Schema Extensions

### 2.1 `transactions` Table Updates

* `admin_fee` (`INTEGER NOT NULL DEFAULT 0`): Whole IDR administrative fee associated with a `TRANSFER` transaction (`0` for `EXPENSE` and `INCOME`).
* `parent_transaction_id` (`TEXT NULL`, indexed, `ON DELETE CASCADE`): Links an auto-generated child `EXPENSE` fee record back to its parent `TRANSFER` record.

### 2.2 `transaction_templates` Table Updates

* `admin_fee` (`INTEGER NOT NULL DEFAULT 0`): Default administrative fee saved on `TRANSFER` templates.

### 2.3 System / Default Category Guarantee

* Uses the built-in visible Expense category **`Admin Fee`** (`is_system = true`, `is_hidden = false`, `icon_key = "receipt"`). If missing during migration, it is seeded automatically.

---

## 3. Atomic Accounting & Ledger Rules

When a `TRANSFER` transaction is saved with `principal = P` and `admin_fee = F` (where $F > 0$):

1. **Parent Transfer Entry:**
   * `type = TRANSFER`, `amount = P`, `admin_fee = F`, `account_id = sourceWalletId`, `to_account_id = destinationWalletId`.
   * Excluded from monthly Income/Expense cashflow totals (only $F$ affects expense stats via the child entry).
2. **Linked Child Expense Entry:**
   * `type = EXPENSE`, `amount = F`, `account_id = sourceWalletId`, `category_id = adminFeeCategoryId`, `parent_transaction_id = parentTransfer.id`, `note = "Admin Fee: <Parent Note>"`, `transaction_at = parentTransfer.transactionAt`.
   * Included in **Expense** cashflow totals and counts toward any active budget bound to `Admin Fee`.
3. **Wallet Balance Effects:**
   * `sourceWallet.balance` changes by $-(P + F)$.
   * `destinationWallet.balance` changes by $+P$.

### 3.1 Edit & Delete Cascading Behavior

* **Editing Principal or Fee:**
  * If $F$ changes from $> 0$ to another $> 0$ value, the linked child `EXPENSE` updates its `amount`, `account_id`, and `transaction_at` atomically, and both wallet balances recalculate cleanly.
  * If $F$ is edited to `0`, the child `EXPENSE` row is deleted and `sourceWallet.balance` is credited back $+F$.
  * If $F$ was `0` and is edited to $> 0$, a new child `EXPENSE` row is inserted atomically.
* **Deleting Parent Transfer:**
  * Deleting the parent `TRANSFER` cascades deletion to the child `EXPENSE` and restores $+(P + F)$ to `sourceWallet` and $-P$ from `destinationWallet`.

---

## 4. UI & UX Specifications

### 4.1 Add / Edit Template Form (`Transfer` Mode)

* Displays a compact **Admin Fee (`Biaya Admin`)** card below `To Wallet`:
  * Quick-tap preset chips: `Rp 0` (default), `Rp 1.000`, `Rp 2.500`, `Rp 6.500`.
  * Numeric IDR input field for custom fee amounts.
  * Live helper caption when `admin_fee > 0`: *"Total deducted from [From Wallet]: Rp [P + F]"*.

### 4.2 Add / Edit Transaction Wizard (`Transfer` Mode)

* **Step 1 / Step 2 Route Summary:** Includes a compact **Admin Fee** row with preset chips (`Rp 0`, `Rp 1.000`, `Rp 2.500`, `Rp 6.500`) and custom numeric input.
* **1-Tap Template Pre-Fill:** Tapping a `Transfer` Pinned Template pre-fills `amount`, `fromWallet`, `toWallet`, `admin_fee`, and `note`.
* **Ledger Display:**
  * In `Transactions` history, the parent transfer displays a subtle caption pill (`"+ Rp 2.500 admin"`) when `admin_fee > 0`.
  * Tapping either the parent transfer or the child admin fee opens the **Edit Transaction** sheet for the parent transfer so both stay synchronized.
