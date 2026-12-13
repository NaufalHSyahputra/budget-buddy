# Reports & Analysis + 5-Slot Navigation (v1.4.0)

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Module:** Analytics Engine, Reports UI & Primary App Navigation
- **Version:** 1.4.0
- **Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`)
- **Architecture:** 100% Offline Local-First SQLite Analytics Engine in `commonMain` (Zero Cloud Telemetry, Existing Schema Only)

---

## 1. Overview & Indonesian Market Adaptation

The **Reports & Analysis** module brings automated, read-only financial reporting to **BudgetBuddy** while adapting traditional desktop accounting views to everyday Indonesian financial habits and `360.dp` mobile viewports:

1. **Payday Cycle First (Not Rigid Calendar Months):** Most Indonesian users budget from payday to payday (e.g., `25th – 24th` or `1st – end of month`), not strictly `1st – 31st`. Using calendar months causes artificial deficits when a salary arrives on the 25th. All reports default to the user's configured **`Payday Cycle`** while still supporting **`Custom`** date ranges.
2. **Net Balance (Real Liquidity vs. PayLater Trap):** Rather than requiring external stock/property feeds, **Net Balance** measures true cash position from existing SQLite data—comparing liquid wallets and money owed to the user against Credit Card / PayLater liabilities and personal debts (`(Wallets + Owed to You) - (Credit & PayLater + You Owe)`).
3. **Actionable Plain-English Takeaways Over Dense Accounting Tables:** Instead of wide multi-column P&L tables or complex Sankey flows that clip on `360.dp` screens, BudgetBuddy pairs clean mobile charts with deterministic **Smart Insights** tailored to Indonesian spending patterns (micro QRIS transactions `< Rp 50.000`, `Transfer Fee` drag, and weekend spending spikes).

---

## 2. Primary Navigation Bar Update (5 Slots)

To elevate transaction history and reporting to first-class destinations while keeping transaction entry one tap away, the primary bottom navigation bar updates to **5 slots**:

| Slot | Label | Phosphor Icon | Destination & Behavior |
| :--- | :--- | :--- | :--- |
| **1** | `Home` | `ph-house` | Dashboard (`Safe-to-Spend`, top wallets, recent transactions) |
| **2** | `Transaction` | `ph-list-bullets` | Full searchable & filterable Transaction Ledger (accepts incoming category/date/wallet filters from Reports) |
| **3** | `+` *(Center CTA)* | `ph-plus` | Elevated `48.dp × 48.dp` `#4F63D8` primary action button opening the `New Transaction` bottom sheet |
| **4** | `Reports` | `ph-chart-pie-slice` | `Reports & Analysis` screen (`Overview`, `Net Balance`, `Trends`) |
| **5** | `More` | `ph-squares-four` | Wallets, Borrow & Lend, Credit & PayLater, Pinned Templates, Auto-Categorize Rules, Settings |

### Mobile (`360.dp`) & Desktop Layout Constraints

* **Mobile Bottom Bar:** The 4 labeled destinations receive equal width (`Modifier.weight(1f)`), `11.sp` `Inter` Medium labels, `maxLines = 1`, `softWrap = false`, and `overflow = TextOverflow.Ellipsis` so `"Transaction"` and `"Reports"` never wrap or clip on `360.dp` screens.
* **Desktop / Wide Web (`jvmMain` / `wasmJsMain`):** Uses a left `NavigationRail` with the 4 destinations plus a top `+ New Transaction` primary button.

---

## 3. Global Report Controls & Payday-Cycle Filter Header

Rendered at the top of `ReportsScreen` and shared across tabs (persisted in `ReportsViewModel` state during the session):

### 3.1 Payday Cycle Preset Chips (`Row` / Horizontal Scroll)

* **`This Cycle`** *(Default)*: Active payday window derived from `pay_cycle_start_day` (e.g., `25 Nov – 24 Dec`).
* **`Last Cycle`**: Immediately preceding payday cycle.
* **`3 Cycles`**: Rolling window of the last 3 completed/active payday cycles.
* **`6 Cycles`**: Rolling window of the last 6 completed/active payday cycles.
* **`Custom`**: Opens a clean start-date & end-date picker dialog.

### 3.2 Cycle Stepper Bar

* Displays the exact formatted range (`< 25 Nov – 24 Dec >`, `tabular-nums`) flanked by `<` and `>` `44.dp × 44.dp` icon buttons (`ph-caret-left`, `ph-caret-right`) to step backward or forward one cycle (or equal custom day span). The forward `>` button disables when viewing the current active cycle.

### 3.3 Wallet Scope Pill

* Compact filter pill (`All Wallets` default, or specific wallet name with icon) that scopes **`Overview`** and **`Trends`** calculations to a single wallet. *(Disabled/hidden on the **`Net Balance`** tab, which always aggregates across all accounts and debts.)*

---

## 4. Tab 1: `Overview` (Income vs. Spending, Breakdown & Smart Insights)

Answers: *"How much came in, where did it go, and what spending habits stood out this cycle?"*

### 4.1 Accounting Rules for `Overview`

* **Included in `Income`:** All transactions with `type = EXPENSE/INCOME` where `type == INCOME` (excluding initial wallet starting balances unless logged as income).
* **Included in `Spending`:** All `EXPENSE` transactions **plus** auto-generated `Transfer Fee` expenses (`is_fee = true` or `Transfer & Bank Fees` category).
* **Excluded from Both:** Internal `Transfer` principal movements between user wallets, `I Lent` principal outflows, and `I Borrowed` / repayment principal transfers (unless forgiven/written off as an expense).

### 4.2 Visual Sections

1. **3-Column Summary Strip (Borderless `surfaceContainerLow` `#F6F7FA`, `14.dp` radius):**
   * **Column 1 — `Income`:** `#40A02B` emerald, `tabular-nums`.
   * **Column 2 — `Spending`:** `#D20F39` crimson, `tabular-nums`.
   * **Column 3 — `Net Saved`:** `Income - Spending`, formatted `+Rp ...` (`#40A02B`) if $\ge 0$ or `-Rp ...` (`#D20F39`) if $< 0$.
   * Each column uses `Modifier.weight(1f)`, `maxLines = 1`, `softWrap = false`, and automatic step-down font scaling (`15.sp` → `12.sp`) for 14+ digit IDR figures.
2. **Income vs. Spending Grouped Bar Chart (`18.dp` `#FFFFFF` card, `1.dp` `#DCE0E8` border):**
   * **Bucketing Logic:**
     * For **`3 Cycles`** or **`6 Cycles`**: 1 bar pair (`Income` `#40A02B` + `Spending` `#D20F39`) per payday cycle (`Cycle 1`, `Cycle 2`, ...).
     * For **`This Cycle`**, **`Last Cycle`**, or **`Custom`**: Divided into 4 weekly buckets (`Wk 1`–`Wk 4`) or daily buckets (`<= 14 days`).
   * **Tap Inspection:** Tapping any bar group highlights the pair and displays an inline callout pill above the chart (`"25 Nov – 24 Dec · In: Rp 8.500.000 · Out: Rp 5.200.000 · Net: +Rp 3.300.000"`).
3. **Category Breakdown Card (`18.dp` `#FFFFFF` card):**
   * Header with title `"By Category"` and a compact 2-option pill switch: **`Spending`** | **`Income`**.
   * **Proportional Ring / Donut Chart:** Displays total selected amount in the center (`tabular-nums`) and color-coded segments for the **Top 5 categories** + **`Others`** (slate `#6C6F85`).
   * **Ranked Category Rows (Top 5 + `Others`):**
     * Each row (`minHeight = 48.dp`) renders: Category colored icon badge, category name (`Modifier.weight(1f)`, `maxLines = 1`, `overflow = TextOverflow.Ellipsis`), percentage share (`"34%"`, `tabular-nums`, `#6C6F85`), and exact `Rp` total (`tabular-nums`).
     * **Drill-Down Action:** Tapping any category row navigates directly to the **`Transaction`** tab pre-filtered to that `categoryId`, `walletId`, and active date window.
4. **Smart Insights Cards (Up to 3 Plain-English Local Takeaways):**
   * Evaluated deterministically from SQLite transactions in the selected period and rendered in a single `18.dp` white card (`"Insights"` header) with borderless `surfaceContainerLow` rows:
     * **Rule A — Micro-Spending Leak:** Triggered when count of `EXPENSE` transactions `< Rp 50.000` is `>= 5`.
       * *Copy:* `"<N> small purchases under Rp 50.000 added up to Rp <Total>."`
     * **Rule B — Transfer & Bank Fee Drag:** Triggered when sum of `Transfer & Bank Fees` in the period is `> Rp 0`.
       * *Copy:* `"Transfer & bank fees cost Rp <Total> across <N> transfers."`
     * **Rule C — Weekend Spending Spike:** Triggered when average daily spending on Saturday–Sunday is `>= 1.4×` average daily spending on Monday–Friday (requires at least 2 weekend days in range).
       * *Copy:* `"Weekend spending averages Rp <WeekendAvg>/day—<Ratio>× higher than weekdays."`
     * **Rule D — Biggest Category Surge:** Triggered when any category's spending increases `>= 25%` (and at least `+Rp 50.000`) vs. the previous cycle.
       * *Copy:* `"<Category> spending is up <Percent>% compared to last cycle."`
   * *Empty State:* If `< 3` transactions exist in the selected period, show a single calm row: `"Log a few more transactions to unlock spending insights."`

---

## 5. Tab 2: `Net Balance` (Liquidity vs. PayLater & Debts)

Answers: *"If I settled every PayLater bill and personal debt today, how much money is truly mine?"*

### 5.1 Deterministic Calculation (`NetBalanceCalculator`)

Computed strictly from existing SQLite tables (no external investment/asset modules in v1.4.0):

$$\text{Net Balance} = (\text{Wallets Total} + \text{Owed to You}) - (\text{Credit \& PayLater Owed} + \text{You Owe})$$

* **`Wallets Total`:** Sum of current balances of all non-credit accounts, including existing Savings wallets.
* **`Owed to You`:** Sum of `(principal_amount - repaid_amount)` across all active, non-forgiven `RECEIVABLE` (`I Lent`) records.
* **`Credit & PayLater Owed`:** Sum of current unpaid statement/unbilled balances across all active `CREDIT_CARD` and `PAYLATER` accounts.
* **`You Owe`:** Sum of `(principal_amount - repaid_amount)` across all active `PAYABLE` (`I Borrowed`) records.

### 5.2 Visual Sections

1. **Hero Net Balance Card (`18.dp` `#FFFFFF` card):**
   * Label `"Net Balance"` (`#6C6F85`), large hero IDR figure (`Plus Jakarta Sans` Bold, `tabular-nums`, dynamically scaling from `30.sp` down to `20.sp` for 15+ digit amounts).
   * **Period Change Badge:** Compares current `Net Balance` against reconstructed `Net Balance` at the start timestamp of the selected filter window:
     * Positive delta: `+Rp 1.450.000 (+12.4%)` on soft emerald pill (`#40A02B` text).
     * Negative delta: `-Rp 420.000 (-3.8%)` on soft crimson pill (`#D20F39` text).
2. **Net Balance Over Time Line Chart (`18.dp` `#FFFFFF` card):**
   * **Historical Reconstruction Algorithm:** Starting from today's exact `Net Balance`, walk backward through all `transactions`, `debt_records`, and `debt_repayments` up to `window.startDate` to compute daily end-of-day `Net Balance` points:
     * Reversing an `EXPENSE` adds `+amount` back; reversing an `INCOME` subtracts `-amount`.
     * Reversing an internal `Transfer` between two liquid wallets has `0` net impact (except its `Transfer Fee`, which adds `+fee` back).
     * Reversing a `RECEIVABLE` (`I Lent`) or `PAYABLE` (`I Borrowed`) principal creation has `0` net impact (cash decreased/increased equally with receivable/payable balance), whereas forgiving/writing off a receivable adds `+forgivenAmount` back.
   * **Rendering:** Smooth `#4F63D8` line (`2.5.dp` stroke) with subtle vertical gradient fill, horizontal `0` baseline when negative values exist, and tap-to-scrub date/value callout.
3. **What You Have vs. What You Owe Card (`18.dp` `#FFFFFF` card):**
   * Contains two borderless tonal sections (`surfaceContainerLow` `#F6F7FA`, `14.dp` radius) separated by `12.dp` spacing:
     * **Section A — `What You Have` (Total in `#40A02B`):**
       * Expandable row 1: **`Wallets`** (`ph-wallet`, total `Rp`, expands to list each active wallet and balance).
       * Expandable row 2: **`Owed to You`** (`ph-hand-coins`, total `Rp`, expands to list active counterparties and remaining owed amounts).
     * **Section B — `What You Owe` (Total in `#D20F39`):**
       * Expandable row 1: **`Credit & PayLater`** (`ph-credit-card`, total `Rp`, expands to list each credit/PayLater account and unpaid balance).
       * Expandable row 2: **`You Owe`** (`ph-receipt`, total `Rp`, expands to list people you owe and remaining balances).

---

## 6. Tab 3: `Trends` (Spending Pace & Cycle-over-Cycle Category Comparison)

Answers: *"Am I spending faster than my safe daily pace, and which categories grew compared to last cycle?"*

### 6.1 Visual Sections

1. **Cumulative Spending Pace Chart (`18.dp` `#FFFFFF` card):**
   * **X-Axis:** Day `1` through Day `N` of the selected payday cycle (or custom range).
   * **Series 1 — Actual Cumulative Spending (`#4F63D8` solid line):** Running sum of `Spending` from Day 1 up to `today` (or cycle end for past cycles).
   * **Series 2 — Safe Pace Reference (`#6C6F85` dashed diagonal line):** Linear trajectory from `Rp 0` on Day 1 to the cycle's baseline ceiling (`Sum of Active Category Budgets` if budgets are configured, otherwise `Cycle Income`).
   * **Projection Status Banner (Borderless `surfaceContainerLow` `#F6F7FA`, `14.dp` radius):**
     * Computes current daily burn rate (`actualToDate / elapsedDays`) projected to Day `N`:
     * If `projectedTotal <= baseline`: `"On track — projected Rp <Remaining> left at cycle end."` (`#40A02B` icon tint).
     * If `projectedTotal > baseline`: `"Spending ahead of pace — projected Rp <Overage> over your target."` (`#DF8E1D` amber or `#D20F39` crimson tint).
2. **Category Cycle-over-Cycle Comparison (`18.dp` `#FFFFFF` card):**
   * Mobile-friendly vertical list replacing wide multi-month desktop tables. Compares each category's spending in the selected window against the immediately preceding window of equal cycle length.
   * **Row Layout (`minHeight = 56.dp`):**
     * Left: Category colored icon badge + `Column(Modifier.weight(1f))` containing Category Name (`maxLines = 1`, `overflow = TextOverflow.Ellipsis`) and subtitle `"Last cycle: Rp <PrevAmount>"` (`12.sp`, `#6C6F85`, `tabular-nums`).
     * Right: `Column(horizontalAlignment = Alignment.End)` containing Current `Rp <CurrAmount>` (`14.sp` SemiBold, `tabular-nums`) and a compact delta badge:
       * Spending increased (`> 0%`): `+18%` (`#D20F39` crimson text on soft crimson pill).
       * Spending decreased (`< 0%`): `-12%` (`#40A02B` emerald text on soft emerald pill).
       * Unchanged (`0%`): `0%` (`#6C6F85`).
       * No prior spending (`prev == 0 && curr > 0`): `New` (`#1E66F5` sapphire text).
   * **Drill-Down Action:** Tapping any row opens the **`Transaction`** tab filtered to that category and date range.

---

## 7. Automated Verification (`commonTest`)

1. **Navigation & Version Sync Test:** Verify `AppInfo.VERSION_NAME == "1.4.0"` and navigation state transitions across all 5 slots (`Home`, `Transaction`, `+`, `Reports`, `More`).
2. **Overview Analytics Test:** Verify payday cycle date boundaries (including 31st-of-month clamping on shorter months), exclusion of internal `Transfer` principal while counting `Transfer Fee`, Top 5 + `Others` grouping, and all 4 Indonesian Smart Insight rules.
3. **Net Balance & Historical Walk-Back Test:** Verify `(Wallets + Owed to You) - (Credit & PayLater + You Owe)` accuracy and verify that walking backward across expenses, income, transfers, and debt repayments reconstructs prior daily snapshots accurately.
4. **Trends Pace & Delta Test:** Verify cumulative spending curve points, linear pace projection math, and cycle-over-cycle percentage deltas (including division-by-zero `"New"` handling).

## 8. Existing Ledger Mappings

- Reports use the existing `app_settings.payday_day` and weekend rule. Existing Savings wallets count with other non-credit wallets. Credit and PayLater both use `CREDIT_CARD`. Debt directions map to `LEND` and `BORROW`.
- Budgets remain available from **Home → Active Budgets** and **More → Manage → Budgets**. Daily Safe-to-Spend divides the unused active budget limits, or cycle income when no budget is active, by the days remaining including today.
- A three- or six-cycle comparison uses the immediately preceding window of the same cycle count. Custom ranges use the same number of calendar days. Opening historical balances include events strictly before the first day. The daily line stops today and excludes future-dated movements.
- Pace uses each overlapping budget period once. Existing rollover is included at the first period, and later periods contribute their base limits. Wallet filtering scopes cashflow and income fallback. Category budgets are shared across wallets.
- The grouped **Others** row opens the ledger for the set of categories it represents. Debt drill-down includes the linked split expense, loan movements, and repayments across wallets. **Clear filters** removes the report scope.
