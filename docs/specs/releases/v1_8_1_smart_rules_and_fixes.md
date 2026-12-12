# Smart transaction rules engine, learned rules fix, and More hub accent icons

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Release:** `v1.8.1` (`VERSION_CODE = 16`)
- **Database Migration:** [`11.sqm`](../../../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/11.sqm) (`11 → 12`, `PRAGMA user_version = 12`)
- **Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain`), iOS (`iosMain`)
- **Supersedes / Extends:** [Smart categorization (`v1.3`)](v1_3_smart_categorization.md), [Desktop & Web workspace (`v1.7.0`)](v1_7_0_desktop_web_keyboard.md), [Grouped More hub (`v1.7.1`)](v1_7_1_grouped_more_hub.md), [Turso BYOD sync (`v1.8.0`)](v1_8_0_turso_byod_sync.md)

---

## 1. Overview

BudgetBuddy `v1.8.1` upgrades `user_category_rules` from single-keyword category matching into a modular **Smart Transaction Rules Engine (`IF` Conditions → `THEN` Actions)** with **Day & Time Schedule Conditions** (such as automatically classifying weekday office-hour expenses from Monday to Friday `08:00–17:00` into *"Jajan Kantor"* without enumerating every merchant).

In addition, `v1.8.1` resolves two user-reported defects:
1. **Learned Rules Population & Backfill Fix:** Strips Indonesian payment channel prefixes (`QRIS`, `Pembayaran`, `Transfer ke`, `Top Up`) and trailing date/reference suffixes in `SmartCategorizationEngine.normalizeKeyword()`, fixes immediate promotion on manual category overrides during transaction edits, and adds a one-tap **Scan Past Transactions** historical backfill (`backfillLearnedRulesFromHistory()`) in `CategoryRulesScreen`.
2. **More Hub (`Finance & Plans`) Icon Accent Fix:** Replaces the hardcoded `PresetColor.SAPPHIRE` badge in [`MoreHub.kt`](../../../composeApp/src/commonMain/kotlin/app/financialgps/ui/settings/MoreHub.kt) with the user's active Catppuccin `AccentTheme` tokens (`MaterialTheme.colorScheme.primary`).

All database updates adhere to BudgetBuddy's **additive-only SQLite migration** rule and integrate with `v1.8.0` Turso BYOD sync (`updated_hlc`, `deleted_at_epoch`, `origin_device_id`) and client-side AES-256-GCM E2EE (`SyncTables` / `SyncFieldCipher`).

---

## 2. Additive-only database schema (`11.sqm`)

Migration [`11.sqm`](../../../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/11.sqm) upgrades schema version `11` to `12` without dropping or renaming any existing columns:

### 2.1 `user_category_rules` extensions

Existing columns (`id`, `keyword`, `normalized_keyword`, `match_type`, `category_id`, `wallet_id`, `min_amount`, `max_amount`, `is_enabled`, `created_at`, `updated_at`, `priority`, `sync_id`, `updated_hlc`, `deleted_at_epoch`, `origin_device_id`) are preserved intact. Additive columns:

```sql
ALTER TABLE user_category_rules ADD COLUMN rule_name TEXT;
ALTER TABLE user_category_rules ADD COLUMN conditions_json TEXT;
ALTER TABLE user_category_rules ADD COLUMN actions_json TEXT;
ALTER TABLE user_category_rules ADD COLUMN stop_processing INTEGER NOT NULL DEFAULT 1 CHECK (stop_processing IN (0, 1));
```

* **Legacy Backward Compatibility:** When `conditions_json IS NULL`, `SmartCategorizationEngine` synthesizes a `RuleConditionGroup(matchMode = MatchMode.ALL, conditions = listOfNotNull(...))` at runtime from the legacy `keyword`, `match_type`, `wallet_id`, `min_amount`, and `max_amount` columns, paired with `actions = listOf(RuleAction.SetCategory(category_id.toLong()))`.
* **v1.8.0 Sync & E2EE Integration:**
  * Register `rule_name`, `conditions_json`, `actions_json`, and `stop_processing` on the `user_category_rules` entry in [`SyncTables.kt`](../../../composeApp/src/commonMain/kotlin/app/financialgps/sync/SyncTables.kt).
  * Add `"rule_name"`, `"conditions_json"`, and `"actions_json"` to `privateFields` in `SyncTables.kt` so `SyncFieldCipher` encrypts rule conditions and merchant patterns with AES-256-GCM before uploading to Turso when E2EE is enabled.

### 2.2 `transactions` extension (`exclude_from_budget`)

To support the `ExcludeFromBudget` rule action without altering wallet cash balances:

```sql
ALTER TABLE transactions ADD COLUMN exclude_from_budget INTEGER NOT NULL DEFAULT 0 CHECK (exclude_from_budget IN (0, 1));
```

* **Ledger vs. Budget Semantics:** Transactions with `exclude_from_budget = 1` still update `accounts.balance` accurately inside `FinanceStore.applyLedgerChanges()` and appear in the ledger with a subtle *"Excluded from budget"* badge, but are excluded from:
  * `BudgetEngine.calculate()` monthly/cycle budget consumption;
  * `HomeDashboardData` cycle `spent` and `safeToSpendToday` budget calculations;
  * `ReportsAnalyticsEngine` budget-vs-actual expense breakdowns.

---

## 3. Smart Transaction Rules Engine (`commonMain`)

### 3.1 Modular `IF` Condition Model (`RuleConditionGroup`)

Each v1.8.1 rule evaluates a `RuleConditionGroup(matchMode: MatchMode, conditions: List<RuleCondition>)` where `MatchMode` is `ALL` (logical `AND`) or `ANY` (logical `OR`):

1. **`TextCondition`**:
   * `target`: `TextTarget` (`TITLE`, `NOTE`, or `BOTH` — evaluating `title`, `rawMerchant`, and `note`).
   * `operator`: `TextOperator` (`CONTAINS`, `STARTS_WITH`, `EXACT`, `NOT_CONTAINS`, `REGEX`).
   * `value`: `String` — evaluated case-insensitively after trimming whitespace. Invalid regex patterns in `REGEX` mode are caught safely and evaluate to `false` without throwing.
2. **`WalletCondition`**:
   * `walletIds`: `Set<Long>` — matches if `input.walletId in walletIds` or (for `TRANSFER`) `input.toWalletId in walletIds`.
3. **`AmountCondition`**:
   * `operator`: `AmountOperator` (`EQUALS`, `GREATER_THAN`, `LESS_THAN`, `BETWEEN`).
   * `amountIdr`: `Long` (exact integer IDR), `maxAmountIdr`: `Long?` (required when `operator == BETWEEN`, must satisfy `maxAmountIdr >= amountIdr`).
4. **`TransactionTypeCondition`**:
   * `types`: `Set<TransactionType>` (`EXPENSE`, `INCOME`, `TRANSFER`).
5. **`ScheduleCondition` (Day & Time Window)**:
   * `daysOfWeek`: `Set<Int>` — ISO-8601 day numbers (`1` = Monday through `7` = Sunday). Empty set matches all days.
   * `startMinuteOfDay`: `Int?` (`0..1439`, e.g., `08:00` = `480`).
   * `endMinuteOfDay`: `Int?` (`0..1439`, e.g., `17:00` = `1020`).
   * **Evaluation Rules:**
     * Converts `transactionAt: Instant` to `LocalDateTime` in `TimeZone.currentSystemDefault()` via `kotlinx-datetime`.
     * Verifies `localDateTime.dayOfWeek.isoDayNumber in daysOfWeek` (when `daysOfWeek` is non-empty).
     * When `startMinuteOfDay != null && endMinuteOfDay != null`, computes `minuteOfDay = localDateTime.hour * 60 + localDateTime.minute`:
       * Standard intraday range (`start <= end`): `minuteOfDay in start..end`.
       * Overnight wrap-around (`start > end`, e.g., `22:00`–`03:00` = `1320..180`): `minuteOfDay >= start || minuteOfDay <= end`.
   * **Schedule-Only UX Safeguard:** When a user adds a `ScheduleCondition` in `RuleBuilderDialog` without any `TextCondition` and selects an `EXPENSE` category (e.g., *"Jajan Kantor"*), the editor automatically attaches `TransactionTypeCondition(setOf(TransactionType.EXPENSE))` by default so incoming salary or transfers during weekday working hours are never miscategorized.

### 3.2 Multi-Action `THEN` Pipeline (`List<RuleAction>`)

When a rule's `RuleConditionGroup` evaluates to `true`, its ordered `actions: List<RuleAction>` execute sequentially over a mutable `RuleEvaluationContext`:

1. **`RuleAction.SetCategory(val categoryId: Long)`**: Sets `context.categoryId` (validated against active non-system categories matching the transaction's `TransactionType`).
2. **`RuleAction.RenameTitle(val newTitle: String)`**: Replaces `context.title` with the clean canonical merchant name (e.g., `"PT. INDOMARCO PRISMATAMA"` → `"Indomaret"`).
3. **`RuleAction.SetOrAppendNote(val text: String, val mode: NoteActionMode)`**:
   * `NoteActionMode.REPLACE`: Sets `context.note = text`.
   * `NoteActionMode.APPEND`: Appends `text` joined by `" · "` if `context.note` is non-blank (skipping if `context.note` already contains `text` case-insensitively).
4. **`RuleAction.ExcludeFromBudget(val exclude: Boolean = true)`**: Sets `context.excludeFromBudget = exclude`.

### 3.3 Priority Order & `stop_processing` Control

* Enabled rules (`is_enabled = 1 AND deleted_at_epoch IS NULL`) are sorted by `SmartCategorizationEngine.userOrder` (`priority ASC NULLS LAST`, followed by deterministic tie-breakers).
* **`stop_processing = true` (Default):** Once a rule matches and applies its `THEN` actions, rule evaluation terminates immediately. Specific high-priority rules (e.g., *"Title contains 'Pertamina' → Transport"*) therefore take precedence over broad lower-priority schedule rules (e.g., *"Mon–Fri 08:00–17:00 → Jajan Kantor"*).
* **`stop_processing = false` (Fallthrough):** Actions mutate `RuleEvaluationContext` and evaluation continues to subsequent rules, enabling two-stage normalization + categorization pipelines.

### 3.4 Live Match Preview & Retroactive Bulk Apply

* **Debounced Live Preview (`SmartCategorizationRepository.preview`):** In `RuleBuilderDialog`, debounced by `300 ms` on condition edits, evaluates the draft `RuleConditionGroup` against active local transactions (`deleted_at_epoch IS NULL`) and displays:
  * Total matching transaction count (*"Matches X existing transactions"*);
  * Up to 3 recent sample matching transactions with current vs. resulting category/title preview.
* **Atomic Retroactive Bulk Apply (`SmartCategorizationRepository.saveAndApply` / `applyRuleRetroactively`):** Executes inside `FinanceStore.write { ... }`, applying all `THEN` actions (`categoryId`, `title`, `note`, `excludeFromBudget`) to matching historical transactions (supporting both `RuleApplyScope.UNCATEGORIZED` and `RuleApplyScope.ALL`), stamping `updated_at` and `updated_hlc` via `LocalSyncLedger` for `v1.8.0` Turso sync.

### 3.5 Zero-Friction Rule Creation Shortcuts

1. **Create Rule from Transaction:** Adds a **"Create Rule from Transaction"** action in transaction details / edit sheets (`LedgerViews.kt` / `TransactionWizard.kt`) that launches `RuleBuilderDialog` pre-filled with the transaction's `title` (or `rawMerchant`), `accountId`, `type`, and `categoryId`.
2. **Inline Similar-Transaction Prompt:** When a user manually changes a transaction's category during edit and `≥ 2` other non-deleted transactions share the same `normalizeKeyword()` key, displays a non-blocking banner/snackbar: *"Apply '<Category>' to <N> similar transactions & save as rule?"*.

---

## 4. Fix: `Learned Rules` Population, Normalization & Historical Backfill

### 4.1 Root Causes in `v1.8.0`

1. `SmartCategorizationEngine.normalizeKeyword()` stripped `PT`/`CV` prefixes and trailing IDs, **but left payment channel prefixes** (`"qris - "`, `"qris "`, `"pembayaran "`, `"transfer ke "`, `"trf "`, `"top up "`, `"topup "`) and trailing dates/times (`08/12`, `08/12/2026`, `12:45`) intact—splitting identical merchants across distinct keys so `learned_rule_candidates.hit_count` never reached `2`.
2. Editing a transaction's category in `FinanceStore.editTransaction()` incremented `learned_rule_candidates` by `1` for `LearnedRuleSource.MANUAL` instead of promoting immediately on an explicit manual category correction (`isManualOverride = true`).
3. Users upgrading with existing historical transactions saw an empty **Learned** tab until logging new transactions twice, with no way to scan existing ledger history.

### 4.2 Upgraded `SmartCategorizationEngine.normalizeKeyword()`

`normalizeKeyword(value: String)` applies deterministic normalization steps in order:
1. Trim whitespace and lowercase.
2. Strip leading payment channel prefixes (`^(?:qris\s*[-:]?\s*|pembayaran\s+|transfer\s+ke\s+|trf\s+|top\s*up\s+)+`).
3. Strip leading company legal prefixes (`^(?:(?:pt|cv)[.\s]+)+`).
4. Strip trailing date tokens (`\b\d{1,2}[/-]\d{1,2}(?:[/-]\d{2,4})?\b`, `\b\d{4}-\d{2}-\d{2}\b`), timestamps (`\b\d{1,2}:\d{2}(?::\d{2})?\b`), and trailing numeric/reference suffixes (`codeSuffix`).
5. Collapse repeated internal whitespace to a single space and trim.

### 4.3 Immediate Manual Override Promotion & One-Tap Historical Backfill

* **Manual Override Promotion:** Passing `isManualOverride = true` from `FinanceStore.editTransaction()` (when `confirmed.categoryId != previous.details.categoryId`) promotes `(normalizedKeyword, categoryId)` directly into `learned_category_rules` (unless suppressed in `suppressed_learned_keywords`).
* **One-Tap Historical Backfill (`SmartCategorizationRepository.backfillLearnedRulesFromHistory()`):**
  * Scans all active (`deleted_at_epoch IS NULL`), non-transfer, non-system-categorized transactions in SQLite.
  * Groups by `(normalizedKeyword, categoryId)` (skipping `suppressed_learned_keywords` and existing active `user_category_rules`).
  * Upserts any pattern with `count >= 2` (or `count >= 1` when `raw_merchant` is present from OCR) into `learned_category_rules` inside a single `FinanceStore.write` transaction, returning the number of newly surfaced learned rules.
  * Exposed via a **"Scan Past Transactions"** button in `CategoryRulesScreen` (`RulesTab.LEARNED` empty state and overflow menu).

---

## 5. Fix: `MoreHub` (`Finance & Plans`) Accent Icon Colors

### 5.1 Defect in `v1.8.0`

In [`MoreHub.kt`](../../../composeApp/src/commonMain/kotlin/app/financialgps/ui/settings/MoreHub.kt), the 2×2 quick-access cards under **Finance & Plans** (**Wallets**, **Budgets**, **Recurring**, **Savings**) rendered:
```kotlin
PastelIconBubble(item.destination.icon, PresetColor.SAPPHIRE, size = 32.dp)
```
hardcoding `PresetColor.SAPPHIRE` regardless of the user's selected Catppuccin `AccentTheme` (`Rose`, `Lilac Mauve`, `Warm Peach`, `Matcha`, `Classic`).

### 5.2 Theme-Aware Accent Token Specification

* Replace the hardcoded `PresetColor.SAPPHIRE` badge in `MoreHub.kt` with semantic Material 3 / `LocalAppColors` accent tokens driven by `AppSettings.accentTheme`:
  * **Icon Container Fill:** `MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)`
  * **Icon Vector Tint:** `MaterialTheme.colorScheme.primary`
* Verify consistent accent rendering across **Wallets**, **Budgets**, **Recurring**, **Savings**, and **Borrow & Lend** under all 5 Catppuccin Latte (Light) and Catppuccin Mocha (Dark) accent themes.

---

## 6. Verification & Acceptance Criteria

1. **Schema & Sync Compatibility:**
   * `11.sqm` cleanly migrates `PRAGMA user_version` from `11` to `12` on existing databases, and fresh databases initialize at `user_version = 12`.
   * `SyncTables` + `SyncFieldCipher` encrypt `rule_name`, `conditions_json`, and `actions_json` when E2EE is active, and `AdditiveSchemaGuard` adds missing columns on remote Turso replicas.
2. **Smart Rules Engine:**
   * `ScheduleCondition(daysOfWeek = setOf(1, 2, 3, 4, 5), startMinuteOfDay = 480, endMinuteOfDay = 1020)` + `TransactionTypeCondition(setOf(TransactionType.EXPENSE))` classifies weekday expenses between `08:00` and `17:00` as *"Jajan Kantor"*, skips Saturday/Sunday expenses, and leaves weekday `INCOME` untouched.
   * Overnight schedule windows (`22:00`–`03:00`) evaluate accurately across midnight.
   * `stop_processing = true` halts lower-priority rules; `stop_processing = false` allows multi-rule pipelines (`RenameTitle` → `SetCategory`).
   * `ExcludeFromBudget(true)` sets `transactions.exclude_from_budget = 1`, excluding the amount from `BudgetEngine` while preserving `accounts.balance`.
3. **Learned Rules & Backfill:**
   * `"QRIS Kopi Kenangan 08/12"` and `"QRIS Kopi Kenangan 09/12"` both normalize to `"kopi kenangan"` and surface in `Learned Rules`.
   * Tapping **Scan Past Transactions** populates `learned_category_rules` from historical transactions in one tap.
4. **UI Theme Consistency & Version Metadata:**
   * `MoreHub` **Finance & Plans** badges adapt dynamically to all 5 Catppuccin accent themes.
   * `AppInfo.VERSION_NAME == "1.8.1"` and `AppInfo.VERSION_CODE == 16`.
