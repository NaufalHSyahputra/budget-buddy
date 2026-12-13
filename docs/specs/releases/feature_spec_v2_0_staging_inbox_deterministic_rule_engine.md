# Staging Inbox & Deterministic Rule Engine

[Docs index](../../INDEX.md) · [Automation v2.0.0](automation_v2_0_master_index_architecture_overview.md)

- **Module:** Automation Database, Deterministic Deduplicator, v1.5.1 `DashboardWidget.STAGING_INBOX`, v1.6.0 Recurring Collision Guard, v1.8.1 Smart Rules Integration & Batch Review UI
- **Target Release:** v2.0.0
- **Depends On:** v1.5.0 (Savings Pockets), v1.5.1 (`DashboardWidget` Registry & Zero-Noise Rule), v1.5.2 (Catppuccin Theme Tokens), v1.6.0 (Recurring Transactions), v1.7.0 (Command Palette), v1.7.2 (`MascotEmptyState` & `PastelConfettiOverlay` Guardrail), v1.7.3 (`wallets` Schema & `AccountNumberNormalizer`), v1.8.0 (Turso Sync, HLC & E2EE), v1.8.1 (Smart Transaction Rules Engine & `Learned Rules`)
- **Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain`)
- **Architecture:** Local-First SQLite (`commonMain`) + Compose Multiplatform UI

---

## 1. Overview

Before any automated transaction in **BudgetBuddy v2.0.0** mutates real wallet or savings balances, it passes through the **Deterministic Rule Engine** and **Automation Staging Inbox**. This prevents double-sided bank/e-wallet alerts or incoming notifications for already-posted **v1.6.0 Recurring Transactions** from creating duplicate entries, executes **v1.8.1 Smart Transaction Rules** (`IF` multi-conditions including `ScheduleCondition` + `THEN` multi-actions), enforces safe IDR amount caps on auto-posting, and surfaces pending drafts cleanly via a `Zero-Noise` v1.5.1 dashboard widget and the Desktop/Web Command Palette.

---

## 2. Database Schema Extensions

The [shipped migration](../../../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/13.sqm) defines column types, constraints, and indexes. See the [database guide](../../architecture/database_schema_and_sync.md#automation) for the device-local and synced tables.

### 2.1 `staging_transactions` Table (Device-Local Only)

Stores incoming transaction candidates awaiting review or auditing auto-posted items. **Sync Boundary:** `staging_transactions` is strictly **device-local** and excluded from v1.8.0 Turso sync so notifications captured on a phone do not create duplicate unreviewed drafts on Desktop/Web; once confirmed or auto-posted, the resulting `transactions`, `debt_records`, or asset ledger writes receive `updated_hlc` and syncs normally.

* `id` (`TEXT PRIMARY KEY`): UUID string.
* `source` (`TEXT NOT NULL`): `'NOTIFICATION'`, `'URI_TX'`, `'URI_TEMPLATE'`, `'URI_INGEST'`, `'OCR_SHARE'`, or `'VOICE'`.
* `source_app` (`TEXT NULL`): Package identifier or trigger label (e.g., `'id.co.bankbca.mbca'`, `'macrodroid'`, `'desktop_cli'`, `'voice_stt'`).
* `raw_payload` (`TEXT NOT NULL`): Original notification text, OCR string, voice transcript, or serialized URI payload.
* `dedup_hash` (`TEXT NOT NULL`, indexed): SHA-256 hash of `(normalizedSource, amount, timeBucket5Min)` to block duplicate OS broadcast replays.
* `proposed_type` (`TEXT NOT NULL`): `'EXPENSE'`, `'INCOME'`, `'TRANSFER'`, `'DEBT'`, or `'SAVINGS_TOPUP'`.
* `amount` (`INTEGER NOT NULL`): Whole IDR amount. Zero represents an unresolved amount in a draft. Posting requires a positive amount.
* `admin_fee` (`INTEGER NOT NULL DEFAULT 0`): Detected or pre-filled transfer fee (`>= 0`).
* `from_wallet_id` (`INTEGER NULL`, FK → `accounts.id` `ON DELETE SET NULL`).
* `to_wallet_id` (`INTEGER NULL`, FK → `accounts.id` `ON DELETE SET NULL`).
* `to_savings_pocket_id` (`TEXT NULL`, FK → `savings_investment_accounts.id` `ON DELETE SET NULL`): Target savings pocket when `proposed_type = 'SAVINGS_TOPUP'`.
* `category_id` (`INTEGER NULL`, FK → `categories.id` `ON DELETE SET NULL`).
* `exclude_from_budget` (`INTEGER NOT NULL DEFAULT 0`): Populated if a matching **v1.8.1 Smart Rule** triggers `ExcludeFromBudget(true)`.
* `debt_direction` (`TEXT NULL`): `'LEND'` or `'BORROW'` (when `proposed_type = 'DEBT'`).
* `counterparty_name` (`TEXT NULL`): Person/entity name for `DEBT` or split-bill hints.
* `lent_amount` (`INTEGER NOT NULL DEFAULT 0`): Split-bill lent portion (when `proposed_type = 'EXPENSE'`).
* `merchant_name` (`TEXT NULL`): Normalized merchant/payee title (may be rewritten by v1.8.1 `RenameTitle`).
* `note` (`TEXT NULL`): Pre-filled transaction description (populated by v1.7.3 4-tier receipt extraction or v1.8.1 `SetOrAppendNote`).
* `confidence` (`REAL NOT NULL DEFAULT 0.0`): Confidence score (`0.0` to `1.0`).
* `classifier_tier` (`TEXT NOT NULL`): `'URI_STRUCTURED'`, `'V1_8_1_SMART_RULE'`, `'DETERMINISTIC_RULE'`, `'MERCHANT_MEMORY'`, or `'LOCAL_SLM'`.
* `status` (`TEXT NOT NULL DEFAULT 'PENDING'`): `'PENDING'`, `'CONFIRMED'`, `'AUTO_POSTED'`, or `'DISMISSED'`.
* `posted_tx_id` (`TEXT NULL`): Identifier recorded for the result of confirmation or posting.
* `matched_recurring_id` (`TEXT NULL`): Optional reference to a local `recurring_series.id` when reconciled against a scheduled recurring rule.
* `event_at` (`INTEGER NOT NULL`): Event timestamp in epoch milliseconds.
* `created_at` (`INTEGER NOT NULL`): Capture timestamp in epoch milliseconds.

### 2.2 `merchant_category_memory` Table (Synced via v1.8.0 Turso HLC + E2EE)

Caches user-confirmed merchant mappings alongside `user_category_rules` and `learned_category_rules`.

* `normalized_merchant` (`TEXT PRIMARY KEY`): Merchant key normalized with `SmartCategorizationEngine.normalizeKeyword()`.
* `category_id` (`INTEGER NOT NULL`, FK → `categories.id` `ON DELETE CASCADE`).
* `default_wallet_id` (`INTEGER NULL`, FK → `accounts.id` `ON DELETE SET NULL`).
* `confirm_count` (`INTEGER NOT NULL DEFAULT 1`): Increments each time the user confirms this mapping.
* `auto_post_enabled` (`INTEGER NOT NULL DEFAULT 0`): User-toggleable trust flag (`1` = eligible for automatic posting without staging confirmation, subject to `automation_auto_post_max_amount_idr`).
* `updated_at` (`INTEGER NOT NULL`).
* `updated_hlc` (`TEXT NOT NULL DEFAULT ''`), `deleted_at_epoch` (`INTEGER NULL`), `origin_device_id` (`TEXT NOT NULL DEFAULT ''`).

### 2.3 `app_settings` Extensions

* `automation_enabled` (`INTEGER NOT NULL DEFAULT 1`)
* `automation_auto_post_trusted` (`INTEGER NOT NULL DEFAULT 1`)
* `automation_auto_post_max_amount_idr` (`INTEGER NOT NULL DEFAULT 250000`): Maximum IDR transaction amount eligible for silent auto-posting (`0` = unlimited when trusted; defaults to `Rp 250.000`).
* `automation_staging_retention_days` (`INTEGER NOT NULL DEFAULT 30`)

Retention removes old resolved drafts. Pending drafts remain until confirmed or dismissed. Device-local replay fingerprints survive draft cleanup.

---

## 3. Tier 1 Deterministic Fast-Path & Deduplication Rules

The deterministic checks run before a capture can post.

1. **Replay Guard:** Android notification capture remembers a local hash of the source app, notification key, and posting instant. The same delivery is skipped even after its draft expires. The short replay window still applies to links and older notification captures that lack a stable identifier. Repeated voice or receipt text within that window stays in review.
2. **Active Wallet & Account Number Resolution (`v1.7.3`):**
   * All wallet lookups filter strictly `WHERE is_archived = 0 AND deleted_at_epoch IS NULL`.
   * Resolves source/destination wallets using `AccountNumberNormalizer` (matching full normalized digits or trailing 4–6 masked digits `••••7890` with `account_holder_name` tie-breaking).
3. **v1.6.0 Recurring Transaction Collision Guard (`±24 Hours`):**
   * Checks active v1.6.0 `recurring_series` (`deleted_at_epoch IS NULL`) and ledger transactions created by recurring schedules within `±24 hours` matching `amount` (exact or within `±5%` for variable bills when payee/category matches) and `wallet_id`:
     * **Already Auto-Posted by v1.6.0:** Marks the incoming staging item as `'DISMISSED'` with reason `"Already recorded by Recurring Schedule"`.
     * **Pending Manual Confirmation in v1.6.0:** Links `matched_recurring_id` and resolves the pending recurring occurrence upon confirmation in the Staging Inbox.
4. **v1.8.1 Smart Transaction Rules Engine & Merchant Memory Lookup:**
   * Evaluates active **v1.8.1 `user_category_rules`** ordered by `priority ASC` (`ALL`/`ANY` conditions including `ScheduleCondition`, `WalletCondition`, `AmountCondition`, `TextCondition`, `TransactionTypeCondition`) and applies matched `THEN` actions (`RenameTitle`, `SetCategory`, `SetOrAppendNote`, `ExcludeFromBudget`) respecting `stop_processing`.
   * If no custom Smart Rule sets `category_id`, queries `merchant_category_memory` (and `learned_category_rules`) by normalized merchant name (`confidence = 0.95`, `classifier_tier = 'MERCHANT_MEMORY'`).
5. **Cross-Wallet Transfer Pair Deduplication (`±5 Minutes`):**
   * Pair an outgoing expense and incoming income on different wallets within five minutes when they share a transaction reference or one identifies the other wallet by account number. If both records contain references, they must agree.
   * The difference between the outgoing and incoming amounts must be Rp 0, Rp 1.000, Rp 2.500, or Rp 6.500. Use the incoming amount as principal and the difference as the admin fee.
   * The secondary staging row becomes `DISMISSED` with the reason “Merged into transfer.”
   * Multiple possible pairs stay in review. For same-direction cross-source captures, a unique matching transaction reference is required for automatic dismissal. Similar amount, merchant, and wallet details flag a possible duplicate for review.

---

## 4. Auto-Post vs. Pending Review Policy (With IDR Amount Cap & Sync Guardrails)

A candidate can post automatically when all required fields are valid, there is no review reason, trusted posting is enabled, and the amount fits the configured cap. A cap of `0` allows any positive amount. Source-specific checks also apply.

| Source | Additional requirements |
| --- | --- |
| Transaction or template link | `autoPost=true` and a valid local automation key. |
| Raw text link | Trusted merchant and confidence of at least 0.90. An explicit `autoPost=true` also requires a valid key. |
| Notification | Trusted merchant and confidence of at least 0.90. |
| Voice | A single transaction, voice auto-confirm enabled, and confidence of at least 0.90. |
| OCR and statement files | Review before posting. |

Duplicates are dropped or dismissed, depending on the evidence. Other captures that do not qualify for automatic posting stay pending. Background posts skip the celebration overlay. [Posting policy](../../../composeApp/src/commonMain/kotlin/app/financialgps/automation/AutomationRules.kt)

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

* **Multiple Entry Points:** Open the Inbox from the Home widget, More, or the Desktop and Web command palette.
* **Empty State (`v1.7.2`):** When `pendingStagingCount == 0`, renders the unified **`MascotEmptyState`** (`COZY_RESTING` pose) with `"All Caught Up!"` and a shortcut to `"Automation & AI Settings"`.
* **Batch Header Bar (`Approve All High-Confidence`):**
  * When $\ge 2$ pending items have `confidence >= 0.85` and complete required fields, displays an `"Approve All (<M>)"` action button that posts all complete high-confidence drafts in one atomic SQLite batch transaction (stamping `updated_hlc` for v1.8.0 sync).
* **Inline Quick-Pick Chips & Keyboard Navigation:**
  * Each staging card renders interactive **Wallet / Pocket** (filtered to active non-archived wallets) and **Category** chips directly on the card.
  * On Desktop/Web, supports arrow-key focus traversal across pending cards with `Enter` to confirm, `E` to edit, and `Backspace`/`Delete` to dismiss.
  * **1-Tap Confirm (`✓`):** Posts the transaction atomically to the main ledger, marks any linked `matched_recurring_id` occurrence as fulfilled, increments `merchant_category_memory.confirm_count`, and feeds `(merchant_name, category_id)` into **v1.8.1 `learned_rules`**.
  * **Full Edit (`✎`):** Opens the standard `New Transaction` bottom sheet/dialog pre-filled with the draft's fields.
  * **Dismiss (`✕`):** Marks the draft as `'DISMISSED'` without altering balances.
