# Wallets & Accounts (v1)

[Docs index](../../INDEX.md) · [Core specs](../../INDEX.md#core-specs)

> **Status:** Extended by [v1.1 Credit & PayLater Expansion](../releases/v1_1_credit_paylater_reminders.md) [v1.7.1 Wallet Consolidation](../releases/v1_7_1_grouped_more_hub.md), and [v1.7.3 Account Details & Safe Account Deletion](../releases/v1_7_3_account_details_smart_receipt.md).

## 1. Overview & Design Principles

The **Wallets & Accounts** module manages cash, bank accounts, e-wallets, savings, credit cards, and PayLater accounts. Every ledger entry updates account balances in whole Indonesian Rupiah (`IDR`). Each wallet uses a `WalletCardStyle` for its card and icon.

* **Multi-Group Account Support:** Organizes accounts into five intuitive groups: **Cash**, **Bank**, **E-Wallet**, **Savings**, and **Credit Card**.
* **Net Liquid Balance Control:** Allows any account to be flagged **Exclude from Total Balance** (automatically enforced for **Credit Card** accounts) so emergency funds or credit limits never distort spendable cash on the **Dashboard**.
* **Shared 12-Color Visual Identity:** Shares the exact same 12-color Catppuccin-inspired preset palette (`color_key`) with **Categories**, ensuring cohesive icon badges and tinted account detail cards across the application.
* **Ledger-Backed Balance Integrity:** Opening balances and manual balance adjustments always generate hidden system transactions (**Initial Balance** and **Balance Correction**) so the transaction ledger always reconciles 100% with `Current Balance`.

---

## 2. Account Groups & Behavioral Rules

| Account Group | Balance Semantics | Default `Exclude from Total` | Special Rules |
| :--- | :--- | :--- | :--- |
| **Cash** | Positive asset balance | `false` (Included) | Standard liquid wallet |
| **Bank** | Positive asset balance | `false` (Included) | Standard liquid bank account |
| **E-Wallet** | Positive asset balance | `false` (Included) | Standard liquid digital wallet |
| **Savings** | Positive asset balance | `false` (User toggleable) | Often toggled `true` to ring-fence savings |
| **Credit Card** | Debt / statement balance | `true` (Locked) | Tracks `Credit Limit`, `Statement Day`, `Due Day`, and triggers Dashboard due alerts |

---

## 3. Wallet Colors

Wallet creation and editing save the selected card style and its representative hex in `wallet_card_style` and `color_key`. Earlier wallets and onboarding shortcuts can still use these preset keys in `color_key`.

| `color_key` | Display Name | Primary Accent | Soft Tint | Common Wallet Examples |
| :--- | :--- | :--- | :--- | :--- |
| `indigo` | **Indigo** (Default) | `#7287FD` | `#EEF0FF` | Bank Jago, Default Account |
| `sapphire` | **Sapphire** | `#1E66F5` | `#E8F0FE` | BCA, DANA |
| `sky` | **Sky** | `#04A5E5` | `#E5F6FD` | GoPay, Jenius |
| `teal` | **Teal** | `#179299` | `#E6F4F5` | BNI, BSI |
| `emerald` | **Emerald** | `#40A02B` | `#E6F4E3` | Physical Cash, Payroll |
| `olive` | **Olive** | `#7C9A2E` | `#EFF4E4` | Sinking Fund |
| `amber` | **Amber** | `#DF8E1D` | `#FFF3E0` | Mandiri, Gold Savings |
| `peach` | **Peach** | `#FE640B` | `#FFEDE3` | ShopeePay, SeaBank |
| `crimson` | **Crimson** | `#D20F39` | `#FFEDEA` | Credit Cards, PayLater |
| `coral` | **Coral** | `#DD7878` | `#FCEBEB` | Travel Fund |
| `rose` | **Rose** | `#EA76CB` | `#FCEBF7` | Lifestyle / Pocket Wallet |
| `mauve` | **Mauve** | `#8839EF` | `#F3EAFF` | OVO, Bibit / Investment |

---

## 4. Screen & Component Specifications

### 4.1 Wallets & Accounts List Screen (Accessed via `More → Wallets & Accounts` or Home `See All`)

* **Net Liquid Summary Header:** Displays the summed `Current Balance` of all accounts where `exclude_from_total = false`, plus counts of included vs. excluded accounts.
* **Grouped & Reorderable List:** Displays accounts grouped by type with drag-and-drop ordering (`display_order`) that also controls the card order in the Dashboard **Horizontal Wallet Strip**.
* Wallet rows use the shared tactile card for the account icon, name, status, and tabular IDR balance.

### 4.2 Wallet Detail Screen

* The hero uses the same gradient, ornaments, and contrast resolver as the wallet cards on Home and Wallets. Its account type, balance, **Transfer**, and **Adjust Balance** use the card's ink.
* Credit Card and PayLater accounts show utilization, due dates, and **Pay Bill** in the same hero style.
* **Cycle Cashflow Strip:** Displays current payday cycle inflow and outflow specific to the selected account.
* **Filtered Transaction Ledger:** Displays chronological, date-grouped transactions involving this account (including incoming/outgoing transfers).

### 4.3 Create / Edit Wallet Form

* **Wallet Name:** Required unique text input (case-insensitive).
* The account type selector offers **Cash**, **Bank**, **E-Wallet**, **Savings**, **Credit Card**, and **PayLater**. The two credit types share the existing `CREDIT_CARD` group and store their display type in `credit_type`.
* The live preview shows the wallet name, balance, selected icon, and card style. The form suggests a style from the wallet name until the user picks one. The monochrome icon grid uses the active accent for selection.
* **Initial Balance (Create Mode):** Whole IDR input (defaults to `0`). If non-zero on creation, automatically records a hidden **Initial Balance** system transaction.
* Credit Card and PayLater share these billing fields.
  * **Credit Limit:** Whole IDR maximum credit limit.
  * **Statement Day (`1–31`):** Monthly billing statement cut-off date.
  * **Due Day (`1–31`):** Monthly payment due date used for Dashboard due alerts.
* **Include in Total Balance** starts on for liquid accounts and stays off for Credit Card and PayLater accounts.

---

## 5. Balance Reconciliation & Deletion Rules

* **Adjust Balance (`Balance Correction`):** When a user reconciles an account's real-world balance via **Adjust Balance**, the system computes $\Delta = \text{Target Balance} - \text{Current Balance}$ and inserts a hidden **Balance Correction** transaction for $|\Delta|$ (as inflow if $\Delta > 0$, or outflow if $\Delta < 0$) without skewing Dashboard Income/Expense metrics.
* **Account Deletion Guard:** An account with existing transaction history cannot be hard-deleted while transactions reference it (preventing orphaned transfer legs or broken ledger history); users must delete/reassign associated transactions first or exclude the account from totals.
