# Feature Spec (v2.0.0): Staging Inbox & Deterministic Rule Engine

**Module:** Automation Database, Deterministic Deduplicator, v1.5.1 `DashboardWidget.STAGING_INBOX`, v1.6.0 Recurring Collision Guard, v1.8.1 Smart Rules Integration & Batch Review UI  
**Target Release:** v2.0.0  
**Depends On:** v1.5.0 (Savings Pockets), v1.5.1 (`DashboardWidget` Registry & Zero-Noise Rule), v1.5.2 (Catppuccin Theme Tokens), v1.6.0 (Recurring Transactions), v1.7.0 (Command Palette), v1.7.2 (`MascotEmptyState` & `PastelConfettiOverlay` Guardrail), v1.7.3 (`wallets` Schema & `AccountNumberNormalizer`), v1.8.0 (Turso Sync, HLC & E2EE), v1.8.1 (Smart Transaction Rules Engine & `Learned Rules`)  
**Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`)  
**Architecture:** Local-First SQLite (`commonMain`) + Compose Multiplatform UI

---

## 1. Overview

Before any automated transaction in **BudgetBuddy v2.0.0** mutates real wallet or savings balances, it passes through the **Deterministic Rule Engine** and **Automation Staging Inbox**. This prevents double-sided bank/e-wallet alerts or incoming notifications for already-posted **v1.6.0 Recurring Transactions** from creating duplicate entries, executes **v1.8.1 Smart Transaction Rules** (`IF` multi-conditions including `ScheduleCondition` + `THEN` multi-actions), enforces safe IDR amount caps on auto-posting, and surfaces pending drafts cleanly via a `Zero-Noise` v1.5.1 dashboard widget and the Desktop/Web Command Palette.

---

## 2. Database Schema Extensions

### 2.1 `staging_transactions` Table (Device-Local Only)
Stores incoming transaction candidates awaiting review or auditing auto-posted items. **Sync Boundary:** `staging_transactions` is strictly **device-local** and excluded from v1.8.0 Turso sync so notifications captured on a phone do not create duplicate unreviewed drafts on Desktop/Web; once confirmed or auto-posted, the resulting `transactions` / `borrow_lend_entries` / `savings_pockets` write stamps `updated_hlc` and syncs normally.

* `id` (`TEXT PRIMARY KEY`): UUID string.
* `source` (`TEXT NOT NULL`): `'NOTIFICATION'`, `'URI_TX'`, `'URI_TEMPLATE'`, `'URI_INGEST'`, `'OCR_SHARE'`, or `'VOICE'`.
* `source_app` (`TEXT NULL`): Package identifier or trigger label (e.g., `'id.co.bankbca.mbca'`, `'macrodroid'`, `'desktop_cli'`, `'voice_stt'`).
* `raw_payload` (`TEXT NOT NULL`): Original notification text, OCR string, voice transcript, or serialized URI payload.
* `dedup_hash` (`TEXT NOT NULL`, indexed): SHA-256 hash of `(normalizedSource, amount, timeBucket5Min)` to block duplicate OS broadcast replays.
* `proposed_type` (`TEXT NOT NULL`): `'EXPENSE'`, `'INCOME'`, `'TRANSFER'`, `'DEBT'`, or `'SAVINGS_TOPUP'` (when `FeatureFlag.SAVINGS` is enabled).
* `amount` (`INTEGER NOT NULL`): Whole IDR amount (`> 0`).
* `admin_fee` (`INTEGER NOT NULL DEFAULT 0`): Detected or pre-filled transfer fee (`>= 0`).
* `from_wallet_id` (`TEXT NULL`, FK -> `wallets.id` `ON DELETE SET NULL`).
* `to_wallet_id` (`TEXT NULL`, FK -> `wallets.id` `ON DELETE SET NULL`).
* `to_savings_pocket_id` (`TEXT NULL`, FK -> `savings_pockets.id` `ON DELETE SET NULL`): Target savings pocket when `proposed_type = 'SAVINGS_TOPUP'`.
* `category_id` (`TEXT NULL`, FK -> `categories.id` `ON DELETE SET NULL`).
* `exclude_from_budget` (`INTEGER NOT NULL DEFAULT 0`): Populated if a matching **v1.8.1 Smart Rule** triggers `ExcludeFromBudget(true)`.
* `debt_direction` (`TEXT NULL`): `'LEND'` or `'BORROW'` (when `proposed_type = 'DEBT'`).
* `counterparty_name` (`TEXT NULL`): Person/entity name for `DEBT` or split-bill hints.
* `lent_amount` (`INTEGER NOT NULL DEFAULT 0`): Split-bill lent portion (when `proposed_type = 'EXPENSE'`).
* `merchant_name` (`TEXT NULL`): Normalized merchant/payee title (may be rewritten by v1.8.1 `RenameTitle`).
* `note` (`TEXT NULL`): Pre-filled transaction description (populated by v1.7.3 4-tier receipt extraction or v1.8.1 `SetOrAppendNote`).
* `confidence` (`REAL NOT NULL DEFAULT 0.0`): Confidence score (`0.0` to `1.0`).
* `classifier_tier` (`TEXT NOT NULL`): `'URI_STRUCTURED'`, `'V1_8_1_SMART_RULE'`, `'DETERMINISTIC_RULE'`, `'MERCHANT_MEMORY'`, or `'LOCAL_SLM'`.
* `status` (`TEXT NOT NULL DEFAULT 'PENDING'`): `'PENDING'`, `'CONFIRMED'`, `'AUTO_POSTED'`, or `'DISMISSED'`.
* `posted_tx_id` (`TEXT NULL`): Resulting `transactions.id` or `borrow_lend_entries.id` once confirmed/posted.
* `matched_recurring_id` (`TEXT NULL`): Optional reference to a v1.6.0 `recurring_transactions.id` when reconciled against a scheduled recurring rule.
* `event_at` (`TEXT NOT NULL`): ISO timestamp when the real-world transaction occurred.
* `created_at` (`TEXT NOT NULL`): ISO timestamp when captured.

### 2.2 `merchant_category_memory` Table (Synced via v1.8.0 Turso HLC + E2EE)
Caches user-confirmed merchant mappings alongside v1.8.1 `auto_categorize_rules` and `learned_rules`:
* `normalized_merchant` (`TEXT PRIMARY KEY`): Normalized uppercase/trimmed merchant key (aligned with `MerchantTitleNormalizer`).
* `category_id` (`TEXT NOT NULL`, FK -> `categories.id` `ON DELETE CASCADE`).
* `default_wallet_id` (`TEXT NULL`, FK -> `wallets.id` `ON DELETE SET NULL`).
* `confirm_count` (`INTEGER NOT NULL DEFAULT 1`): Increments each time the user confirms this mapping.
* `auto_post_enabled` (`INTEGER NOT NULL DEFAULT 0`): User-toggleable trust flag (`1` = eligible for automatic posting without staging confirmation, subject to `automation_auto_post_max_amount_idr`).
* `updated_at` (`TEXT NOT NULL`).
* `updated_hlc` (`TEXT NOT NULL DEFAULT ''`), `deleted_at_epoch` (`INTEGER NULL`), `origin_device_id` (`TEXT NOT NULL DEFAULT ''`).

### 2.3 `app_settings` Extensions
* `automation_enabled` (`INTEGER NOT NULL DEFAULT 1`)
* `automation_auto_post_trusted` (`INTEGER NOT NULL DEFAULT 1`)
* `automation_auto_post_max_amount_idr` (`INTEGER NOT NULL DEFAULT 250000`): Maximum IDR transaction amount eligible for silent auto-posting (`0` = unlimited when trusted; defaults to `Rp 250.000`).
* `automation_staging_retention_days` (`INTEGER NOT NULL DEFAULT 30`)

---

## 3. Tier 1 Deterministic Fast-Path & Deduplication Rules

Every incoming event runs through the following deterministic checks in `< 5 ms`:

1. **Replay Guard (`dedup_hash`):** If an identical `dedup_hash` exists within the last `2 minutes`, drop the duplicate OS broadcast immediately.
2. **Active Wallet & Account Number Resolution (`v1.7.3`):**
   * All wallet lookups filter strictly `WHERE is_archived = 0 AND deleted_at_epoch IS NULL`.
   * Resolves source/destination wallets using `AccountNumberNormalizer` (matching full normalized digits or trailing 4–6 masked digits `••••7890` with `account_holder_name` tie-breaking).
3. **v1.6.0 Recurring Transaction Collision Guard (`±24 Hours`):**
   * Checks active v1.6.0 `recurring_transactions` (`deleted_at_epoch IS NULL`) and ledger transactions created by recurring schedules within `±24 hours` matching `amount` (exact or within `±5%` for variable bills when payee/category matches) and `wallet_id`:
     * **Already Auto-Posted by v1.6.0:** Marks the incoming staging item as `'DISMISSED'` with reason `"Already recorded by Recurring Schedule"`.
     * **Pending Manual Confirmation in v1.6.0:** Links `matched_recurring_id` and resolves the pending recurring occurrence upon confirmation in the Staging Inbox.
4. **v1.8.1 Smart Transaction Rules Engine & Merchant Memory Lookup:**
   * Evaluates active **v1.8.1 `auto_categorize_rules`** ordered by `priority ASC` (`ALL`/`ANY` conditions including `ScheduleCondition`, `WalletCondition`, `AmountCondition`, `TextCondition`, `TransactionTypeCondition`) and applies matched `THEN` actions (`RenameTitle`, `SetCategory`, `SetOrAppendNote`, `ExcludeFromBudget`) respecting `stop_processing`.
   * If no custom Smart Rule sets `category_id`, queries `merchant_category_memory` (and `learned_rules`) by normalized merchant name (`confidence = 0.95`, `classifier_tier = 'MERCHANT_MEMORY'`).
5. **Cross-Wallet Transfer Pair Deduplication (`±5 Minutes`):**
   * When an outgoing candidate (`EXPENSE` of amount $A_{	ext{out}}$ on `Wallet A`) arrives within `±5 minutes` of an incoming candidate (`INCOME` of amount $A_{	ext{in}}$ on `Wallet B` where $A 
eq B$):
     * **Exact Match ($A_{	ext{out}} == A_{	ext{in}}$):** Merge both candidates into a single `TRANSFER` (`amount = A_in`, `admin_fee = 0`, `from_wallet_id = Wallet A`, `to_wallet_id = Wallet B`).
     * **Indonesian Admin Fee Tolerance Match ($A_{	ext{out}} - A_{	ext{in}} \in \{1000, 2500, 6500\}$):** Merge both candidates into a single `TRANSFER` (`amount = A_in`, `admin_fee = A_out - A_in`, `from_wallet_id = Wallet A`, `to_wallet_id = Wallet B`).
   * The secondary paired staging row is marked `'DISMISSED'` with reason `"Merged into transfer"`.

---

## 4. Auto-Post vs. Pending Review Policy (With IDR Amount Cap & Sync Guardrails)

A staging candidate is **auto-posted immediately** into the live SQLite ledger (via the single atomic repository write gate, stamping `updated_hlc` & `origin_device_id`, encrypting E2EE fields if enabled, and reconciling `wallets.balance_idr`) **only if ALL of the following hold**:
1. `automation_auto_post_trusted == 1`, AND
2. **Amount Cap Check:** `automation_auto_post_max_amount_idr == 0` OR `amount <= automation_auto_post_max_amount_idr`, AND
3. All required fields (`amount > 0`, active non-archived `wallet_id`, and valid `category_id` for Expense/Income or `to_savings_pocket_id` for Savings Top-Up) are resolved, AND
4. Either:
   * It came from a token-authenticated URI (`autoPost = true` with valid `Local Automation Key` `bb_...`), **OR**
   * It matched a `merchant_category_memory` record with `auto_post_enabled == 1` and `confidence >= 0.90`.

* **Confetti Guardrail (`v1.7.2`):** Background `AUTO_POSTED` items MUST **never** trigger `PastelConfettiOverlay`. Confetti only triggers when the user explicitly confirms a Savings Pocket top-up or goal milestone interactively in the UI.
* All other candidates remain `'PENDING'` in `staging_transactions` and increment the **Staging Inbox** counter.

---

## 5. v1.5.1 `DashboardWidget.STAGING_INBOX`, Theme Compliance & Batch Review UI

### 5.1 `DashboardWidget.STAGING_INBOX` (`Zero-Noise Rule`)
Registered in the v1.5.1 `DashboardWidget` enum so users can toggle or reorder it inside **`Customize Home`**:
```kotlin
STAGING_INBOX(
    key = "dash_widget_staging_inbox",
    title = "Automation Inbox",
    subtitle = "Review captured drafts from notifications, receipts, voice, and URIs",
    iconKey = "ph-tray-arrow-down",
    defaultEnabled = true,
    defaultOrder = 0
)
```
* **Zero-Noise Auto-Hide:** Strictly hidden (`isVisibleOnHome = false`) whenever `pendingStagingCount == 0`, even when `enabled == true`.
* **Theme-Adaptive Tonal Highlight Banner (`18.dp`, `MaterialTheme.colorScheme.surfaceContainerLow`):**
  * Styled with `MaterialTheme.colorScheme.primary` / `primaryContainer` tokens across all 5 Catppuccin Latte & Mocha accent themes.

### 5.2 Staging Inbox Batch Review, Empty State & Keyboard/Command Access
* **Multiple Entry Points:** Accessible from `DashboardWidget.STAGING_INBOX`, the top banner of the `Transaction` tab, and the **Desktop/Web Command Palette** (`"Open Automation Inbox"`).
* **Empty State (`v1.7.2`):** When `pendingStagingCount == 0`, renders the unified **`MascotEmptyState`** (`COZY_RESTING` pose) with `"All Caught Up!"` and a shortcut to `"Automation & AI Settings"`.
* **Batch Header Bar (`Approve All High-Confidence`):**
  * When $\ge 2$ pending items have `confidence >= 0.85` and complete required fields, displays an `"Approve All (<M>)"` action button that posts all complete high-confidence drafts in one atomic SQLite batch transaction (stamping `updated_hlc` for v1.8.0 sync).
* **Inline Quick-Pick Chips & Keyboard Navigation:**
  * Each staging card renders interactive **Wallet / Pocket** (filtered to active non-archived wallets) and **Category** chips directly on the card.
  * On Desktop/Web, supports arrow-key focus traversal across pending cards with `Enter` to confirm, `E` to edit, and `Backspace`/`Delete` to dismiss.
  * **1-Tap Confirm (`✓`):** Posts the transaction atomically to the main ledger, marks any linked `matched_recurring_id` occurrence as fulfilled, increments `merchant_category_memory.confirm_count`, and feeds `(merchant_name, category_id)` into **v1.8.1 `learned_rules`**.
  * **Full Edit (`✎`):** Opens the standard `New Transaction` bottom sheet/dialog pre-filled with the draft's fields.
  * **Dismiss (`✕`):** Marks the draft as `'DISMISSED'` without altering balances.
