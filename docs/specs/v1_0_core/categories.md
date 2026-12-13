# Categories (v1)

[Docs index](../../INDEX.md) · [Core specs](../../INDEX.md#core-specs)

> This baseline covers category management. Transaction classification also uses [smart rules and learned rules](../releases/v1_8_1_smart_rules_and_fixes.md).

## 1. Overview & Design Principles

The **Categories** module provides structured classification for **Expense** and **Income** transactions across **BudgetBuddy**. It enforces strict type separation, protects core system ledger entries, supports customizable visual styling via a shared **12-Color Preset Palette**, and guarantees zero orphaned records when deleting categories.

* **Strict Expense vs. Income Separation:** Every category belongs exclusively to either **Expense** or **Income**, preventing cross-type misclassification and ensuring accurate cashflow reporting.
* **Protected System Categories:** Essential system operations (*Initial Balance*, *Balance Correction*, and *Admin Fee*) are backed by built-in categories that cannot be deleted or converted across types.
* **Shared 12-Color Visual Identity:** Shares the exact same 12-color Catppuccin-inspired preset palette (`color_key`) with **Wallets & Accounts**, allowing users to pair primary icon accents with soft pastel icon/header tints consistently across the app.
* **Safe Reassign & Delete Workflow:** Categories with existing transactions or budgets can only be deleted by reassigning their historical transactions to another category of the same type.

---

## 2. Category Types & Visibility Rules

### 2.1 User-Selectable Types

1. **Expense:** Used for outgoing spending transactions (e.g., *Food & Drinks*, *Transport*, *Bills & Utilities*). Eligible for 1-to-1 binding with **Budgets**.
2. **Income:** Used for incoming cashflow transactions (e.g., *Salary*, *Freelance & Bonus*, *Other Income*).

### 2.2 Built-In System Categories

Seeded automatically during **Onboarding** (and **Reset All Data**):
* **Hidden System Categories (`is_hidden = true`, `is_system = true`):**
  * **Initial Balance:** Automatically assigned when an account is created with a non-zero opening balance. Excluded from Dashboard Income/Expense summaries and hidden from standard category pickers.
  * **Balance Correction:** Automatically assigned when a user reconciles an account balance via *Adjust Balance*. Excluded from Dashboard Income/Expense summaries and hidden from standard category pickers.
* **Visible System Category (`is_hidden = false`, `is_system = true`):**
  * **Admin Fee:** Pre-seeded under **Expense** for transfer/bank fees; selectable in standard Expense pickers and eligible for budgeting, but protected from deletion.

---

## 3. Shared 12-Color Preset Palette

Both **Categories** and **Wallets & Accounts** share a unified **12-Color Preset Palette** (`color_key`). Each preset defines a **Primary Accent** (for icons, active borders, and badges) and a **Soft Tint** (for rounded icon backgrounds and tinted detail headers) calibrated for legibility on light surfaces (`#FFFFFF` / `#EFF1F5`):

| `color_key` | Display Name | Primary Accent | Soft Tint | Typical Usage Examples |
| :--- | :--- | :--- | :--- | :--- |
| `indigo` | **Indigo** (Default) | `#7287FD` | `#EEF0FF` | General, Default Category |
| `sapphire` | **Sapphire** | `#1E66F5` | `#E8F0FE` | Bills, Utilities, Subscriptions |
| `sky` | **Sky** | `#04A5E5` | `#E5F6FD` | Transport, Parking, Internet |
| `teal` | **Teal** | `#179299` | `#E6F4F5` | Household, Water & Electricity |
| `emerald` | **Emerald** | `#40A02B` | `#E6F4E3` | Salary, Groceries, Cashflow |
| `olive` | **Olive** | `#7C9A2E` | `#EFF4E4` | Health, Fitness, Wellness |
| `amber` | **Amber** | `#DF8E1D` | `#FFF3E0` | Bonus, Education, Books |
| `peach` | **Peach** | `#FE640B` | `#FFEDE3` | Food & Drinks, Dining Out |
| `crimson` | **Crimson** | `#D20F39` | `#FFEDEA` | Debt Installments, Urgent |
| `coral` | **Coral** | `#DD7878` | `#FCEBEB` | Coffee & Snacks, Entertainment |
| `rose` | **Rose** | `#EA76CB` | `#FCEBF7` | Shopping, Personal Care, Gifts |
| `mauve` | **Mauve** | `#8839EF` | `#F3EAFF` | Freelance, Investments, Hobbies |

### 3.1 Phosphor Category Icon Catalog

The category picker supports these 55 Phosphor icons. SQLite stores the selected identifier in `categories.icon_key`.

| Group | Supported `icon_key` values |
| --- | --- |
| Food & Drinks | `fork-knife`, `coffee`, `hamburger`, `bowl-food`, `cake`, `wine`, `shopping-cart`, `basket`, `package` |
| Transport & Vehicles | `moped`, `car`, `train`, `bus`, `gas-pump`, `wrench` |
| Bills & Utilities | `house`, `lightning`, `drop`, `wifi-high`, `device-mobile`, `flame` |
| Shopping & Personal Care | `shopping-bag`, `t-shirt`, `scissors`, `watch`, `sparkle` |
| Health, Family & Social | `first-aid-kit`, `stethoscope`, `barbell`, `paw-print`, `users`, `hand-heart` |
| Entertainment & Travel | `game-controller`, `popcorn`, `television`, `music-notes`, `airplane-tilt`, `suitcase`, `film-strip` |
| Education, Work & Finance | `book-open`, `graduation-cap`, `cloud`, `receipt`, `percent`, `shield-check`, `gift`, `arrows-left-right`, `dots-three-circle` |
| Income | `briefcase`, `laptop`, `trophy`, `trend-up`, `coins`, `arrows-counter-clockwise`, `plus-circle` |

Legacy identifiers resolve to the corresponding catalog icon when displayed. Examples include `first-aid` → `first-aid-kit`, `airplane` → `airplane-tilt`, and `scooter` → `moped`. Unknown identifiers display `fork-knife`. Saving a category writes a catalog identifier.

### 3.2 Starter Categories

The following categories are installed automatically on fresh setups and after a reset. Existing categories retain their names, icons, and ledger links. Seeding recognizes Transport & Parking as the older name for Transport and Admin & Bank Fees as the older name for Transfer & Bank Fees.

| Expense | Icon | Income | Icon |
| --- | --- | --- | --- |
| Food & Drinks | `fork-knife` | Salary | `briefcase` |
| Groceries | `shopping-cart` | Freelance & Bonus | `coins` |
| Transport | `train` | Other Income | `plus-circle` |
| Fuel | `gas-pump` | | |
| Bills & Utilities | `lightning` | | |
| Shopping | `shopping-bag` | | |
| Health | `first-aid-kit` | | |
| Entertainment | `film-strip` | | |
| Transfer & Bank Fees | `arrows-left-right` | | |
| Others | `dots-three-circle` | | |

The protected ledger categories are also installed. Initial Balance and Balance Correction stay hidden, and Admin Fee remains available for manual expenses.

---

## 4. Screen & Component Specifications

### 4.1 Categories List Screen (Accessed via `More → Categories`)

* **Type Segmented Switcher:** Toggles between **Expense** and **Income** category lists, showing active category counts per tab.
* **Custom Reordering:** Supports drag-and-drop reordering (`display_order`), which directly determines the display order inside the transaction **Category Picker** popup.
* **Row Metadata:** Displays the color-tinted rounded icon badge, category name, transaction count, and a subtle **Budgeted** badge if linked to an active budget. Hidden system categories are omitted from this list.

### 4.2 Category Detail Screen

* **Color-Tinted Hero Card:** Uses the category's selected `color_key` soft tint for the header card accent, displaying the category icon, name, type pill (**Expense** or **Income**), current payday cycle total, transaction count, and active budget progress bar (if budgeted).
* **Filtered Transaction Ledger:** Displays chronological, date-grouped transactions belonging strictly to the selected category.
* **Header Edit Action:** Provides direct navigation to edit the category's name, icon, or color preset.

### 4.3 Create / Edit Category Form

* **Category Name:** Required text field (unique per type, case-insensitive).
* **Category Type:** Segmented selector (**Expense** / **Income**). Locked when editing an existing category that already has transactions or an active budget.
* **12-Color Preset Picker:** 2-row × 6-column grid of circular swatches representing the **12-Color Preset Palette** (`indigo` through `mauve`), updating the live category icon preview immediately upon selection.
* **Icon Grid Picker:** A five-column grid scrolls within a 240 dp maximum height and uses full-width headers for the eight groups. Expense opens with **Food & Drinks** followed by **Transport & Vehicles**. Income moves the **Income** group to the top and keeps the other groups in their existing order. Selecting a tile animates its highlight and immediately updates the badge beside **Category Name**.

---

## 5. Reassign & Delete Workflow

1. **Unused Custom Category:** If a custom category has `0` transactions and no linked budget, tapping **Delete** prompts a simple confirmation dialog and removes it immediately.
2. **In-Use Custom Category:** If a custom category has $\ge 1$ transactions (or an active/historical budget), the user must select a **Target Replacement Category** of the **exact same type** (*Expense → Expense* or *Income → Income*).
3. **Atomic Reassignment:** Upon confirmation, all transactions referencing the deleted category are atomically updated to the target category (and any linked budget is either reassigned if the target category has no budget or removed after warning), followed by deleting the old category.
4. **System Category Protection:** Built-in system categories (`is_system = true`) cannot be deleted.
