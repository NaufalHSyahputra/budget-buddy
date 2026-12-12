# Modular Dashboard Widgets (v1.5.1)

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Module:** Home Dashboard Widget Architecture, Customization Sheet & Widget Specifications
- **Version:** 1.5.1
- **Depends On:** [v1.5.0 Modular Feature Flags](v1_5_0_modular_feature_flags.md), [v1.4.0 Reports & Analytics](v1_4_0_reports_analytics.md), [v1.5.0 Savings & Investments](v1_5_0_savings_investments.md)\
- **Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`) — *Do not modify or add `iosMain`*
- **Architecture:** 100% Offline Local-First SQLite Reactive Queries (`commonMain`), Zero Cloud Telemetry

---

## 1. Overview & Design Philosophy

The **v1.5.1 Home Dashboard** combines BudgetBuddy's core payday-cycle liquidity engine with **7 toggleable, modular widgets** adapted from Securo's actionable dashboard philosophy for Indonesian personal finance habits.

### Key Architectural Principles

1. **Core Anchors vs. Modular Widgets:**
   - **Core Anchors (Always Active):** The **Hero Balance & Daily Safe-to-Spend** card, **Pinned Quick-Add Templates**, and **Recent Transactions** feed remain permanent anchors so every user retains instant visibility into daily spending limits and 1-tap logging.
   - **Modular Widgets (User-Configurable `ON`/`OFF`):** Seven focused widgets can be toggled on or off (and reordered) via a lightweight **`Customize Home`** bottom sheet without deleting any underlying SQLite data.
2. **Elimination of Securo Redundancies:**
   - Securo widgets that duplicate existing BudgetBuddy screens or overwhelm `360.dp` mobile screens are intentionally omitted:
     - *Month's Spending* → Already served by the Core **Daily Safe-to-Spend** card.
     - *Period Transactions* → Already served by **Recent Transactions** on Home and the primary **`Transaction`** bottom-bar tab (v1.4.0).
     - *Spending Breakdown*, *Month Result*, & *Balance Evolution* → Already served with richer payday-cycle analytics in the **`Reports`** tab (v1.4.0).
3. **Smart Conditional Hiding (`Zero-Noise Rule`):**
   - Even when enabled, state-dependent widgets (**`Needs Category Review`**, **`Upcoming Bills & Maturities`**, **`Credit & PayLater`**, **`Borrow & Lend`**) collapse gracefully or hide automatically when their actionable item count is `0`, preventing empty placeholder cards from cluttering the dashboard.

---

## 2. Dashboard Architecture & Customization Controls

### 2.1 Home Screen Layout Hierarchy

1. **Top App Bar:**
   - Left: Greeting + active payday cycle label (e.g., `"Cycle: 25 Nov – 24 Dec"`).
   - Right: **`Customize Home`** icon button (`ph-sliders-horizontal`, `44.dp × 44.dp` touch target) opening the Dashboard Widget Manager sheet.
2. **Core Anchor 1 — Hero Balance & Daily Safe-to-Spend Card (Always Visible)**
3. **Core Anchor 2 — Pinned Quick-Add Templates Strip (Always Visible when templates exist)**
4. **Dynamic Modular Widget Stack (Ordered & Toggled by User Preference)**
5. **Core Anchor 3 — Recent Transactions Feed (Always Visible)**

### 2.2 `DashboardWidget` Registry & SQLite Persistence (`commonMain`)

```kotlin
enum class DashboardWidget(
    val key: String,
    val title: String,
    val subtitle: String,
    val iconKey: String,
    val defaultEnabled: Boolean,
    val defaultOrder: Int
) {
    MY_WALLETS(
        key = "dash_widget_my_wallets",
        title = "My Wallets",
        subtitle = "Quick balance overview across your cash, banks, and e-wallets",
        iconKey = "ph-wallet",
        defaultEnabled = true,
        defaultOrder = 0
    ),
    CREDIT_PAYLATER(
        key = "dash_widget_credit_paylater",
        title = "Credit & PayLater",
        subtitle = "Active bill totals and real cash remaining after paying them off",
        iconKey = "ph-credit-card",
        defaultEnabled = true,
        defaultOrder = 1
    ),
    UPCOMING_BILLS_MATURITIES(
        key = "dash_widget_upcoming_bills",
        title = "Upcoming in 30 Days",
        subtitle = "Bills, debt due dates, and maturing deposits in the next 30 days",
        iconKey = "ph-calendar-check",
        defaultEnabled = true,
        defaultOrder = 2
    ),
    SAVINGS_GOALS(
        key = "dash_widget_savings_goals",
        title = "Savings Goals",
        subtitle = "Progress bars for your emergency fund and savings pockets",
        iconKey = "ph-piggy-bank",
        defaultEnabled = true,
        defaultOrder = 3
    ),
    NEEDS_REVIEW(
        key = "dash_widget_needs_review",
        title = "Needs Category Review",
        subtitle = "Quick prompt to categorize uncategorized or 'Others' transactions",
        iconKey = "ph-tag",
        defaultEnabled = true,
        defaultOrder = 4
    ),
    CATEGORY_BUDGETS(
        key = "dash_widget_category_budgets",
        title = "Category Budgets",
        subtitle = "Track monthly spending limits for key categories like Food & Transport",
        iconKey = "ph-chart-pie-slice",
        defaultEnabled = false,
        defaultOrder = 5
    ),
    BORROW_LEND(
        key = "dash_widget_borrow_lend",
        title = "Borrow & Lend",
        subtitle = "Summary of money owed to you and personal debts you need to repay",
        iconKey = "ph-hand-coins",
        defaultEnabled = false,
        defaultOrder = 6
    )
}
```

- **Persistence:** Stored in `dashboard_widget_prefs` stores `is_enabled` and `sort_order` per widget key. `dashboard_settings` stores `show_hero_savings_rate`, which defaults to on. The Customize Home sheet is also available under Settings.
- **`Customize Home` Bottom Sheet:**
  - Displays all 7 modular widgets with Phosphor icon badge, title, 1-line description, reorder up/down arrows (or drag handle), Material 3 `Switch` (`#4F63D8`), and a `"Reset to Default"` text button.

---

## 3. Core Dashboard Anchors (Always Visible)

### 3.1 Hero Balance & Daily Safe-to-Spend Card *(Enhanced in v1.5.1)*

- **Purpose:** Answers *"How much spendable cash do I have right now, and how much can I safely spend per day until payday?"*
- **Metrics Displayed:**
  - **Spendable Wallet Balance:** Sum of active liquid `Wallets` (`Cash`, `Bank`, `E-Wallet`), formatted in `tabular-nums` (auto-scaling down for 15+ digit IDR numbers). Excludes `Savings` and `Investments` so protected funds are never accidentally spent.
  - **Daily Safe-to-Spend Pill:** Divide spendable cash by the days left in the cycle, including today. If budgets are active, cap the daily amount by the remaining budget after spending and net transfers to holdings.
  - **Cycle Cash Flow & Savings Rate Strip (Borderless `surfaceContainerLow` `#F6F7FA`):**
    - Displays cycle **`Income`**, **`Spending`**, and **`Savings Rate`** (`((Cycle Income - Cycle Spending) / Cycle Income) * 100%`, shown when `Cycle Income > 0`, e.g. `"Saved 28%"`).
- **Tap Action:** Tapping the cycle strip navigates to **`Reports -> Overview`**.

### 3.2 Pinned Quick-Add Templates Strip *(v1.2)*

- **Purpose:** 1-tap logging for frequent daily purchases (e.g., *Kopi*, *Makan Siang*, *GoRide/Grab*, *Parkir*).
- **Visibility:** Automatically hidden if the user has not pinned any templates.

### 3.3 Recent Transactions Feed *(v1.0 – v1.3)*

- **Purpose:** Displays the 5 most recent transactions with category icon badges, wallet chips, and `tabular-nums` IDR amounts.
- **Footer Action:** `"See all transactions"` button navigating to the **`Transaction`** tab.

---

## 4. Detailed Specifications for the 7 Modular Widgets

### Widget 1: `My Wallets`

- **Default State:** `ON` (Order `0`)
- **Indonesian Market Fit:** Indonesians routinely split funds across multiple accounts (`Cash`, `BCA`, `Mandiri`, `Blu`, `Jago`, `GoPay`, `OVO`, `DANA`, `ShopeePay`).
- **Card Layout (`18.dp` white card):**
  - Header: `"My Wallets"` + `"Manage"` link (`More -> Wallets`).
  - Body: Horizontal scrollable row (or compact 2-column grid) of wallet chips showing wallet colored icon, name (`maxLines = 1, overflow = TextOverflow.Ellipsis`), and current balance (`tabular-nums`).
- Tapping a wallet opens its details. Back returns to Home, and **Manage** opens the full wallet list.

---

### Widget 2: `Credit & PayLater` *(Adapted from Securo "Credit Cards")*

- **Default State:** `ON` (Order `1`) — *Auto-hidden when no active `CREDIT_CARD` or `PAYLATER` accounts exist.*
- **Indonesian Market Fit:** Directly addresses the **PayLater liquidity trap** (SPayLater, GoPayLater, Kredivo, Akulaku, Credit Cards), where users see a healthy bank balance but forget upcoming installment/statement deductions.
- **Calculation:**
  - `totalOwed` = sum of unpaid balances across all active `CREDIT_CARD` and `PAYLATER` accounts.
  - `cashLeftAfterBills` = `Total Spendable Wallets - totalOwed`.
- **Card Layout (`18.dp` white card):**
  - Header: `"Credit & PayLater"` (`ph-credit-card`) + `"View All"` link.
  - Primary Row:
    - Left: `"Total Owed"` + `Rp <totalOwed>` (`#D20F39` crimson, `tabular-nums`).
    - Right (Borderless `surfaceContainerLow` pill): `"Cash left after bills: Rp <cashLeftAfterBills>"` (`#40A02B` emerald if $\ge 0$, `#D20F39` crimson if $< 0$).
  - Sub-list (up to 3 active cards/PayLater accounts): Account name, utilization/balance (`tabular-nums`), and next due date badge (e.g., `"Due in 4d"`).
- **Tap Action:** Tapping an item opens quick bill payment / transfer settlement.

---

### Widget 3: `Upcoming Bills & Maturities` *(Adapted from Securo "Upcoming")*

- **Default State:** `ON` (Order `2`) — *Auto-hidden when 0 items fall within the next 30 days.*
- **Indonesian Market Fit:** Consolidates scattered monthly obligations (PayLater due dates, recurring bills/reminders, personal debt due dates, and **maturing Time Deposits** like Blu/Jago Deposito when `FeatureFlag.INVESTMENTS` is `true`) into one chronological list.
- **Data Aggregation (Next 30 Days Window):**
  1. Unpaid `Credit & PayLater` statement due dates within 30 days.
  2. Active `Borrow & Lend` records with `due_date` within 30 days (including overdue items pinned at the top with an `"Overdue"` crimson badge).
  3. Active `Time Deposits` (`FeatureFlag.INVESTMENTS == true`) with `maturity_date` within 30 days (tagged `"Matures"` in emerald `#40A02B`).
- **Card Layout (`18.dp` white card):**
  - Header: `"Upcoming (30 Days)"` (`ph-calendar-check`) + count badge.
  - List (max 4 chronological items, expandable): Icon badge + title (`Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis`), relative date badge (`"Overdue 2d"`, `"In 3d"`, `"25 Dec"`), and `Rp` amount (`tabular-nums`).

---

### Widget 4: `Savings Goals` *(Adapted from Securo "Goals Progress")*

- **Default State:** `ON` (Order `3`) — *Auto-hidden if user has `0` active `Savings Pockets`.*
- **Indonesian Market Fit:** Keeps medium- and long-term savings targets (*Dana Darurat*, *bluSaving*, *Kantong Nabung Jago*, *Liburan*, *Qurban/Lebaran*) visible and motivating right on the home screen.
- **Data Source:** Active `SAVINGS_POCKET` rows from `savings_investment_accounts` (v1.5.0). Prioritizes pockets with a defined `target_idr` sorted by highest completion percentage, followed by open-ended pockets.
- **Card Layout (`18.dp` white card):**
  - Header: `"Savings Goals"` (`ph-piggy-bank`) + total saved pill (`Rp <TotalSavings>`) + `"Manage"` link (`More -> Savings`).
  - List (top 3 active pockets):
    - Pocket icon badge + name (`Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis`) + current `Rp` amount (`tabular-nums`).
    - For pockets with `target_idr != null`: `6.dp` emerald progress bar (`#40A02B` on `#F6F7FA`) + `"<Pct>% of Rp <Target>"`.
    - Quick `+ Top Up` icon button (`44.dp` touch target) for instant wallet-to-savings transfer.

---

### Widget 5: `Needs Category Review` *(Adapted from Securo "Uncategorized")*

- **Default State:** `ON` (Order `4`) — *Strictly auto-hidden when uncategorized / `Others` transaction count is `0`.*
- **Indonesian Market Fit:** Transactions logged rapidly during busy commutes, QRIS payments, or via Android Share Sheet receipt OCR (v1.2) often land in `Others` / `Uncategorized`. Reviewing them keeps `Reports` accurate.
- **Query Criteria:** Unreviewed expense and income transactions in the current payday cycle assigned to Others, Uncategorized, or a missing category. The app recognizes fallback categories by name because existing SQLite backups use numeric IDs. Keeping a fallback category after review is recorded in `reviewed_transactions`.
- **Card Layout (`18.dp` tonal highlight card, `surfaceContainerLow` `#F6F7FA`):**
  - Compact single-row actionable banner (`minHeight = 56.dp`):
    - Left: `ph-tag` amber icon badge (`#DF8E1D`).
    - Middle (`Modifier.weight(1f)`): `"<N> transactions need a category"` (`14.sp` SemiBold) + `"Tap to organize for cleaner reports"` (`12.sp`, `#6C6F85`).
    - Right: `"Review"` pill button (`#4F63D8`).
- **Tap Action:** Opens a fast batch-categorization sheet (or filtered `Transaction` view) where each item can be reassigned in 1 tap.

---

### Widget 6: `Category Budgets` *(Adapted from Securo "Spending by Category")*

- **Default State:** `OFF` (Order `5` — Opt-in via `Customize Home`)
- **Indonesian Market Fit:** Ideal for users who set strict monthly caps on high-leakage daily categories (*Food & Drinks*, *Transport*, *Shopping*, *Entertainment*).
- **Data Source:** Active Monthly and Payday category budgets use the spending and effective limit for their configured cycle, including rollover.
- **Card Layout (`18.dp` white card):**
  - Header: `"Category Budgets"` (`ph-chart-bar`) + `"Edit Budgets"` link.
  - List (up to 4 budgeted categories sorted by highest utilization `%`):
    - Category icon + name (`Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis`) + `"Rp <Spent> / Rp <Limit>"` (`tabular-nums`).
    - `6.dp` progress bar colored by threshold: Emerald `#40A02B` (`< 80%`), Amber `#DF8E1D` (`80%–99%`), Crimson `#D20F39` (`>= 100%`).
  - *Empty State (when enabled by user but no budgets set yet):* Compact prompt `"Set category limits to track spending caps"` with `"Set Budget"` button.

---

### Widget 7: `Borrow & Lend` *(Adapted from Securo "Flagged Transactions")*

- **Default State:** `OFF` (Order `6` — Opt-in via `Customize Home`, auto-hidden when both receivables and payables equal `Rp 0`)
- **Indonesian Market Fit:** Tracks informal split-bills (*talangin makan/nongkrong*) and personal loans with friends or family without polluting expense reports.
- **Data Source:** Active unpaid balances from `debt_records` (`LEND` = `Owed to You`, `BORROW` = `You Owe`).
- **Card Layout (`18.dp` white card):**
  - Header: `"Borrow & Lend"` (`ph-hand-coins`) + `"Open"` link (`More -> Borrow & Lend`).
  - 2-Column Tonal Summary (`surfaceContainerLow` `#F6F7FA`, borderless):
    - Left (`Modifier.weight(1f)`): `"Owed to You"` + `Rp <ReceivableTotal>` (`#40A02B` emerald, `tabular-nums`).
    - Right (`Modifier.weight(1f)`): `"You Owe"` + `Rp <PayableTotal>` (`#D20F39` crimson, `tabular-nums`).
  - The most urgent counterparty by due date, or largest balance when there is no due date, with a `"Settle"` action.

---

## 5. Responsive Layout (`360.dp` Mobile vs. Desktop / Wide Web)

- **Mobile (`< 600.dp` width):** Single-column vertical feed with `16.dp` horizontal screen padding and `12.dp` vertical spacing between widget cards. All rows enforce `maxLines = 1`, `softWrap = false`, `overflow = TextOverflow.Ellipsis`, and `Modifier.weight(1f)` on text labels.
- **Desktop / Wide Web (`>= 840.dp` width):** Renders the **Hero Safe-to-Spend Card** across the top, followed by a balanced **2-column staggered/grid layout** for active modular widgets so wide displays utilize horizontal space cleanly without stretching cards excessively.

---

## 6. Automated Verification (`commonTest`)

1. **Version & Widget Registry Test:** Verify `AppInfo.VERSION_NAME == "1.5.1"`, verify all 7 `DashboardWidget` defaults (`enabled` and `defaultOrder`), and verify toggling/reordering persists across repository restarts without affecting underlying account/transaction data.
2. **Zero-Noise Auto-Hide Test:** Verify that `CREDIT_PAYLATER`, `UPCOMING_BILLS_MATURITIES`, `SAVINGS_GOALS`, `NEEDS_REVIEW`, and `BORROW_LEND` report `isVisibleOnHome = false` when their underlying actionable count is `0` even when `enabled == true`.
3. **Credit & PayLater Liquidity Math Test:** Verify `cashLeftAfterBills = spendableWalletsTotal - totalCreditPayLaterOwed` produces exact `Long` IDR results (including negative deficit states when PayLater bills exceed cash on hand).
4. **Savings Rate & Upcoming Aggregation Test:** Verify `Savings Rate %` calculation on the Hero card and verify `Upcoming Bills & Maturities` merges PayLater due dates, debt due dates, and `Time Deposit` maturities (only when `FeatureFlag.INVESTMENTS` is `true`) in chronological order.
