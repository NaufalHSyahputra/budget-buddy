# Savings (Core) & Investments (Optional Feature Flag) — v1.5.0

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Module:** Savings Pockets, Optional Investments (Time Deposits & Unit/Gold Assets), Gold Price Sync Cache & Net Balance Integration
- **Version:** 1.5.0
- **Depends On:** [v1.5.0 Modular Feature Flags](v1_5_0_modular_feature_flags.md) (`FeatureFlag.INVESTMENTS`)\
- **Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`) — *Do not modify or add `iosMain`*
- **Architecture:** 100% Offline Local-First SQLite Storage (`commonMain`), Opt-In 1×/Day Public JSON Gold Price Sync (`logam-mulia-api`), Zero Cloud Telemetry

---

## 1. Core Architectural Philosophy & Feature Separation

To keep **BudgetBuddy** approachable for everyday salary budgeting while fully supporting Indonesian digital banking & retail gold habits, **Savings** and **Investments** are cleanly separated into two tiers:

| Dimension | **Savings (Always Active — Core)** | **Investments (Controlled by `FeatureFlag.INVESTMENTS`)** |
| :--- | :--- | :--- |
| **Activation State** | Always enabled for all users out of the box | Governed by `FeatureFlagManager.observe(FeatureFlag.INVESTMENTS)` (`defaultEnabled = false`) in `Settings -> Optional Features` |
| **Supported Instruments** | **Savings Pockets** (*bluSaving*, *Kantong Nabung Jago*, *Dana Darurat*, holiday funds, or open-ended retirement/JHT buckets with optional target) | **1. Time Deposits (Deposito):** Blu Deposit, Jago Deposito, SeaBank, SBN Ritel (`% p.a.`, tenor, automatic 20% PPh Final tax check, maturity actions)<br>**2. Unit-Based Assets:** Gold (*Pegadaian, Antam/Logam Mulia, Galeri 24, Brankas LM, Pluang, Treasury*), Mutual Funds (`unit`), Foreign Currency (`valas`) |
| **Navigation Visibility** | Always visible in `More` (`Savings`) and in `Reports -> Net Balance` | Shown in `More` (`Investments`) and `Reports -> Net Balance` only when `FeatureFlag.INVESTMENTS` is `true` |
| **External Network & Alerts** | Zero network calls; purely manual wallet transfers | Opt-in 1×/day (`24h`) gold price sync (`logam-mulia-api`) and local H-3 deposit maturity reminders when flag is `true` |
| **Wallet Integration (Option 1)** | Funding a pocket deducts the source `Wallet` as a non-expense `ASSET_TRANSFER` (with an *"Existing balance / Don't deduct wallet"* switch) | Opening a deposit or buying gold/units deducts the source `Wallet` as a non-expense `ASSET_TRANSFER` (with an *"Existing holding / Don't deduct wallet"* switch) |

### 1.1 `FeatureDisableGuard` Implementation for `FeatureFlag.INVESTMENTS`

- Registers a `FeatureDisableGuard` with `FeatureFlagManager`:
  - `hasActiveData()` returns `true` when the investment group contains an active holding with a positive current value.
  - `disableWarningMessage()` returns: *"Your saved deposits and gold records stay safely stored offline, but they will be hidden from More and excluded from your Net Balance until you turn Investments back on."*

---

## 2. Database Schema & Domain Models (`commonMain` SQLite)

Schema version 4 adds `savings_investment_accounts` for both groups, `asset_ledger_entries`, `gold_price_cache`, `gold_sync_attempts`, `asset_preferences`, and `feature_flags`. The first two tables below describe the savings and investment views of the shared account table. Unit quantities are stored as integer micro-units and date-only fields are stored as epoch days. Event times and fetch times are epoch milliseconds.

An asset transfer links an asset event to a protected wallet ledger entry. CSV exports identify it as `ASSET_TRANSFER`. The link preserves existing transaction types and makes the transfer visible in the ledger while keeping it outside spending and income. Investment gain, investment loss, and earned interest have separate reporting entries. The historical balance line replays asset movements and revaluations. A buyback valuation can change by the difference between purchase cost and the liquidation quote.

Add clean, migration-safe tables without breaking existing v1.1–v1.4.0 tables:

### 2.1 `savings_pockets` Table (Always Active)

| Column | Type | Description |
| :--- | :--- | :--- |
| `id` | `TEXT PRIMARY KEY` | UUID |
| `name` | `TEXT NOT NULL` | e.g., `"Dana Darurat"`, `"bluSaving"`, `"Liburan Jepang"` |
| `icon_key` | `TEXT NOT NULL` | Phosphor icon key (default `"ph-piggy-bank"`) |
| `color_hex` | `TEXT NOT NULL` | Catppuccin accent hex |
| `current_amount` | `INTEGER NOT NULL` | Current saved balance in `Long` IDR |
| `target_amount` | `INTEGER NULL` | Optional target goal in `Long` IDR (`NULL` = open-ended savings bucket) |
| `notes` | `TEXT NULL` | Optional user note |
| `is_archived` | `INTEGER NOT NULL` | `0` active, `1` archived |
| `created_at` | `INTEGER NOT NULL` | Epoch millis |

### 2.2 `investment_holdings` Table (Active when `FeatureFlag.INVESTMENTS` is `true`)

| Column | Type | Description |
| :--- | :--- | :--- |
| `id` | `TEXT PRIMARY KEY` | UUID |
| `asset_type` | `TEXT NOT NULL` | `TIME_DEPOSIT` or `UNIT_ASSET` |
| `name` | `TEXT NOT NULL` | e.g., `"Blu Deposito 3 Bulan"`, `"Emas Pegadaian"`, `"Antam LM"` |
| `institution` | `TEXT NULL` | e.g., `"BCA Digital (blu)"`, `"Bank Jago"`, `"Pegadaian"`, `"Antam"` |
| `principal_idr` | `INTEGER NOT NULL` | Total cost basis / deposit principal in `Long` IDR |
| `interest_rate_pa` | `REAL NULL` | *(Time Deposit)* Annual interest rate percentage, e.g., `5.5` for `5.5% p.a.` |
| `start_date` | `INTEGER NULL` | *(Time Deposit)* Placement date in epoch millis |
| `maturity_date` | `INTEGER NULL` | *(Time Deposit)* Maturity date in epoch millis |
| `apply_tax_20_pct` | `INTEGER NOT NULL` | *(Time Deposit)* `1` if 20% PPh Final applies (auto-default `1` when `principal_idr > 7_500_000L`, else `0`) |
| `status` | `TEXT NOT NULL` | `ACTIVE` or `MATURED_CLOSED` |
| `unit_label` | `TEXT NULL` | *(Unit Asset)* `"gram"`, `"unit"`, or `"valas"` |
| `unit_quantity` | `REAL NULL` | *(Unit Asset)* Decimal quantity, e.g., `5.25` grams |
| `price_source_key` | `TEXT NULL` | *(Unit Asset)* `MANUAL`, `pegadaian`, `logammulia`, `galeri24`, `brankaslm`, `bankbsi`, `treasury`, `pluang`, `indogold`, `lakuemas` |
| `manual_unit_price_idr` | `INTEGER NULL` | *(Unit Asset)* User-entered override price per unit in `Long` IDR |
| `color_hex` | `TEXT NOT NULL` | Catppuccin accent hex |
| `created_at` | `INTEGER NOT NULL` | Epoch millis |

### 2.3 `gold_price_cache` Table

| Column | Type | Description |
| :--- | :--- | :--- |
| `source_key` | `TEXT PRIMARY KEY` | e.g., `"pegadaian"`, `"logammulia"`, `"galeri24"`, `"pluang"`, `"treasury"` |
| `source_display_name` | `TEXT NOT NULL` | Human-readable label (e.g., `"Pegadaian"`, `"Antam (Logam Mulia)"`) |
| `sell_price_per_gram` | `INTEGER NOT NULL` | Retail buy price (`sellPrice` from API) in `Long` IDR |
| `buyback_price_per_gram` | `INTEGER NOT NULL` | Cash liquidation / buyback price (`buybackPrice` from API) in `Long` IDR |
| `fetched_at` | `INTEGER NOT NULL` | Epoch millis of last successful sync |

### 2.4 Module-Specific `app_settings` Keys Added in v1.5.0

- `gold_price_auto_sync`: `Boolean` (default `false` — strictly opt-in to preserve offline-by-default privacy)
- `gold_price_base_url`: `String` (default `"https://logam-mulia-api.iamutaki.workers.dev"`)
- `deposit_maturity_reminder_enabled`: `Boolean` (default `true`)
*(Note: The master `FeatureFlag.INVESTMENTS` state is stored under `"feature_investments_enabled"` via `FeatureFlagManager`.)*

---

## 3. Wallet Integration & Transaction Accounting Rules (Option 1)

Moving money between daily **Wallets** and **Savings / Investments** is treated as an **asset reallocation (`ASSET_TRANSFER`)**, never as an `EXPENSE` or `INCOME`:

1. **Top Up / Open Deposit / Buy Asset (From Wallet):**
   - User selects a source `Wallet` (e.g., `Blu` with `Rp 10.000.000`) and enters `Rp 5.000.000`.
   - `Blu` wallet balance decreases to `Rp 5.000.000`.
   - `Home` total wallet balance & `Daily Safe-to-Spend` immediately recalculate from `Rp 5.000.000`.
   - `Reports -> Overview -> Spending` remains `Rp 0` (saving/investing is never penalized as overspending).
   - `Reports -> Net Balance` remains `Rp 10.000.000` (`Rp 5.000.000` Wallets + `Rp 5.000.000` Savings/Investments).
2. **Existing Balance / Holding Switch (`"Already held before tracking"`):**
   - When adding an existing savings pocket, active deposit, or previously purchased gold, toggling **"Existing balance (don't deduct wallet)"** records the asset without altering current `Wallet` balances.
3. **Withdraw / Redeem to Wallet:**
   - Moving money out of a `Savings Pocket` or selling a `Unit Asset` into a destination `Wallet` increases the `Wallet` balance without inflating `Reports -> Overview -> Income`.
   - For **Unit Assets**, if `redeemedAmount != proportionalPrincipal`, the realized gain/loss difference (`redeemedAmount - proportionalPrincipal`) is logged cleanly as `Investment Gain` (`INCOME`) or `Investment Loss` (`EXPENSE`).

---

## 4. Savings Module Specification (`More -> Savings` — Always Active)

### 4.1 `SavingsScreen` Layout

- **Top Summary Card (`18.dp` white card):**
  - Label `"Total Savings"`, large `tabular-nums` IDR sum across all active pockets, and count badge (`"<N> pockets"`).
  - Primary CTA button `+ New Pocket`.
- **Savings Pockets List:**
  - Each pocket renders as a clean `18.dp` card (`1.dp` `#DCE0E8` border) with:
    - Colored icon badge + Pocket Name (`Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis`) + `Top Up` / `Withdraw` quick action buttons (`44.dp` touch targets).
    - Current saved amount (`tabular-nums`).
    - If `target_amount != null`: Borderless `8.dp` rounded linear progress bar (`#40A02B` emerald fill on `#F6F7FA` track) + `"Rp 12.000.000 of Rp 30.000.000 (40%)"`.
    - If `target_amount == null`: Calm sub-label `"Open-ended savings"`.

---

## 5. Investments Module Specification (`More -> Investments` — Controlled by `FeatureFlag.INVESTMENTS`)

### 5.1 Activation & Entry Points

- Controlled via `More -> Settings -> Optional Features -> Investments` (`FeatureFlag.INVESTMENTS`).
- When `FeatureFlagManager.observe(FeatureFlag.INVESTMENTS)` is `true`:
  - Display **`Investments`** row in `MoreScreen` right below **`Savings`** showing total active investment value (`tabular-nums`).
  - Deep link `budgetbuddy://investments` navigates directly to `InvestmentsScreen` (if `false`, routes to `Settings -> Optional Features`).

### 5.2 Time Deposit (Deposito) Calculation & Maturity Flow

Designed around Indonesian digital bank deposits (**Blu Deposito, Jago Deposito, SeaBank, Superbank, SBN**):
- **Interest & Tax Formula:**
  $$\text{Gross Interest} = \operatorname{round}(\text{principal} \times \frac{\text{ratePA}}{100} \times \frac{\text{days}}{365})$$
  $$\text{Tax (PPh Final 20\%)} = \begin{cases} \lfloor \text{Gross Interest} \times 0.20 \rfloor & \text{if } \texttt{apply\_tax\_20\_pct == true} \\ 0 & \text{otherwise} \end{cases}$$
  $$\text{Net Estimated Return} = \text{Gross Interest} - \text{Tax}$$
  - *Indonesian Tax Rule Helper:* When creating/editing a deposit, automatically toggle `apply_tax_20_pct = true` if `principal_idr > 7_500_000L` (with helper microcopy: *"20% PPh Final automatically enabled for deposits above Rp 7.500.000"*), while allowing manual override.
- **Valuation Rule (`Net Balance` Safety):**
  - While `status == ACTIVE`, `Net Balance` counts **`principal_idr` only** so unearned future interest never inflates current liquidity.
  - The deposit card displays: Principal (`Rp 10.000.000`), Rate & Tenor (`"5.5% p.a. · Matures 15 Mar 2027"`), countdown pill (`"42 days left"` or `"Matured"`), and estimated net payout (`"Est. net interest: +Rp 108.493"`).
- **One-Tap Maturity Settlement (`Matured` or Manual Early Close):**
  - Tapping **`Settle Maturity`** opens a clean bottom sheet pre-filled with `principal_idr` and editable `net_interest_received` (defaulting to `Net Estimated Return` so the user can adjust by a few rupiah to match exact bank statement rounding), offering two choices:
    1. **`Disburse to Wallet`:** Credits `principal_idr` back to the chosen `Wallet` as `ASSET_TRANSFER`, logs `net_interest_received` as `INCOME` (`Interest & Dividends`), and marks the deposit `MATURED_CLOSED`.
    2. **`Rollover (Extend)`:** Logs `net_interest_received` as `INCOME` (either credited to a `Wallet` or compounded into `principal_idr` if `Rollover Principal + Interest` is selected) and advances `start_date` and `maturity_date` by the same tenor.
- **Local H-3 Maturity Reminder:**
  - Uses existing local notification scheduler (`WorkManager` / Desktop scheduler) to trigger a reminder 3 days before `maturity_date` when `featureFlagManager.isEnabled(FeatureFlag.INVESTMENTS) && deposit_maturity_reminder_enabled`.

### 5.3 Unit-Based Assets & Opt-In Gold Price Sync (`logam-mulia-api`)

**Valuation sources**

**Manual** works offline for gram, unit, and foreign-currency holdings. For gram holdings, the picker also lists all 19 gold-price sources from the [Logam Mulia API catalog](https://github.com/iamutaki/logam-mulia-api#endpoint-yang-tersedia).

| Picker label | Source key |
| --- | --- |
| Aneka Logam | `anekalogam` |
| Antam (Logam Mulia) | `logammulia` |
| Bank BSI | `bankbsi` |
| Brankas LM | `brankaslm` |
| Cermati | `cermati` |
| Emasku | `emasku` |
| Galeri 24 | `galeri24` |
| Harga Emas.com | `hargaemas-com` |
| Harga Emas.net | `hargaemas-net` |
| Harga Emas.org | `hargaemas-org` |
| Hartadinata Abadi | `hartadinataabadi` |
| IndoGold | `indogold` |
| Kurs Dolar | `kursdolar` |
| Lakuemas | `lakuemas` |
| Pegadaian | `pegadaian` |
| Pluang | `pluang` |
| Sakumas | `sakumas` |
| Sampoerna Gold | `sampoernagold` |
| Treasury | `treasury` |

Each source uses its own key for SQLite storage and the `/api/prices/{sourceKey}` endpoint. A source can return a retail price without a buyback price. BudgetBuddy needs a buyback quote for valuation and uses the manual override when set, then the saved buyback quote, then cost basis.

- **Response Parsing & Normalization (`GoldPriceSyncService`):**
  - Fetch `GET {baseUrl}/api/prices/{sourceKey}` with a `10s` timeout.
  - From `data[]` or a wrapped `data.prices[]` response, select the item where `weight == 1.0` and `weightUnit == "gr"` (or if a source returns a different base weight, normalize `buybackPrice / weight` and `sellPrice / weight` to 1-gram `Long` IDR values).
  - If an explicit refresh gets a response without a usable latest quote, check the same source's history for a dated IDR buyback quote. Keep any newer cached quote and show the provider's price date on the holding. Use a manual buyback price when the provider and its history have no usable quote.
  - Persist into `gold_price_cache` with `fetched_at = Clock.System.now()`. Automatic sync requests only the latest endpoint.
- **Valuation & Gain/Loss Math:**
  - Use a manual price override when provided. Otherwise, use the cached buyback price. Until either exists, use cost basis.
  - **Current Liquidation Value:** $\text{currentValue} = \operatorname{round}(\text{unit\_quantity} \times \text{effectiveUnitPrice})$.
  - **Unrealized Gain/Loss:** $\text{delta} = \text{currentValue} - \text{principal\_idr}$ (`+Rp 420.000 · +7.4%` in `#40A02B`, or `-Rp ...` in `#D20F39`).
  - `Net Balance` uses **`currentValue`** (based on `buybackPrice`) so it reflects true cash value if sold today, while the asset detail card also displays retail `sellPrice` for reference.
- **1×/Day Sync Policy & Offline Resilience:**
  - Auto-sync runs at most **once every 24 hours per source** while the app is running **only if** `featureFlagManager.isEnabled(FeatureFlag.INVESTMENTS) && gold_price_auto_sync == true` and at least one gold holding uses a non-manual provider.
  - Users can tap **`Refresh Prices`** manually on `InvestmentsScreen` (rate-limited to one refresh per 60 seconds per source).
  - On network failure, offline mode, or Web CORS restriction, silently retain cached SQLite values and show `"Offline · Using price from <Date>"`—never block the UI with error modals.

---

## 6. `Reports -> Net Balance` Integration (v1.4.0 Update)

Update `NetBalanceCalculator` in `commonMain` so **What You Have** dynamically reflects `Savings` and (when `FeatureFlag.INVESTMENTS` is enabled) `Investments`:

$$
\text{Net Balance} = (\text{Wallets} + \text{Savings} + \text{Investments}_{\text{if flag enabled}} + \text{Owed to You}) - (\text{Credit \& PayLater} + \text{You Owe})
$$

- **What You Have Breakdown Rows (`Reports -> Net Balance`):**
  1. **`Wallets`** (`ph-wallet`) — always shown
  2. **`Savings`** (`ph-piggy-bank`) — always shown (expands to list active `savings_pockets`)
  3. **`Investments`** (`ph-trend-up`) — shown when `FeatureFlag.INVESTMENTS` is `true` (expands to list active `Time Deposits` at principal and `Unit Assets` at current buyback value)
  4. **`Owed to You`** (`ph-hand-coins`) — always shown

---

## 7. Automated Verification (`commonTest`)

1. **Version & Feature Flag Integration Test:** Verify `AppInfo.VERSION_NAME == "1.5.0"`. Verify that when `FeatureFlag.INVESTMENTS` is `false`, `Savings` remains active and included in `NetBalanceCalculator`, while `Investments` holdings are hidden from UI state and excluded from `NetBalanceCalculator` without deleting SQLite rows.
2. **Wallet Deduction & Non-Expense Rule Test:** Verify funding a `Savings Pocket`, opening a `Time Deposit`, or buying `Gold` reduces source `Wallet` balance and `Safe-to-Spend`, leaves `Reports -> Overview -> Spending` unchanged, and keeps total `Net Balance` neutral.
3. **Time Deposit Interest & Tax Test:** Verify `5.5% p.a.` calculation, automatic `20%` PPh Final tax activation above `Rp 7.500.000`, and both `Disburse to Wallet` and `Rollover` settlement flows.
4. **Gold Price Parser & 24h Cache Test:** Verify JSON parsing of `iamutaki/logam-mulia-api` payloads (multi-weight array `1 gr` selection, `buybackPrice` valuation, `24h` sync throttle, and offline fallback).
