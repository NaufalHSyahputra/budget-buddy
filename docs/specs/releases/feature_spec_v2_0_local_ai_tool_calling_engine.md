# Feature Spec (v2.0.0): Local AI Tool-Calling Engine (On-Device SLM)

**Module:** `LocalSlmEngine` (`expect`/`actual`), `TransactionToolRegistry` & Model Manager  
**Target Release:** v2.0.0  
**Depends On:** v1.5.0 (Feature Flags, Savings Pockets & Time Deposits), v1.6.0 (Recurring Transactions), v1.7.3 (Consolidated `wallets`, `is_archived`, `account_number`), v1.8.0 (Soft-Delete Tombstones `deleted_at_epoch`), v1.8.1 (Smart Transaction Rules Engine)  
**Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain` graceful no-op fallback)  
**Architecture:** Quantized 4-Bit SLM (`1.5B–1.7B Q4_K_M`) + Grammar-Constrained Decoding (`GBNF` / JSON Schema)

---

## 1. Overview & Model Selection

When raw Indonesian banking notifications, v1.7.3 OCR receipt text, or voice transcripts cannot be resolved deterministically by **Tier 1** (v1.8.1 Smart Transaction Rules + merchant memory + `AccountNumberNormalizer` + math pair & v1.6.0 recurring matching), **BudgetBuddy v2.0.0** invokes an optional, 100% offline **Tool-Calling Small Language Model (SLM)** on **Android** and **Desktop**.

Rather than outputting free-form text, the SLM acts as a deterministic **tool orchestrator**—querying recent SQLite transactions, staging drafts, and v1.6.0 recurring schedules first to prevent duplicates, then calling a typed draft-creation tool constrained by dynamic active-wallet, category, and `Savings Pocket` enums (while strictly excluding archived/deleted wallets and `Time Deposits` from spendable wallet choices).

### 1.1 Target Quantized Models (`Q4_K_M`)
* **Primary Recommended Model:** **Qwen 2.5 (1.5B Instruct)** or **Qwen 3 (1.7B)** (`~1.0–1.1 GB` GGUF `Q4_K_M`) — best-in-class comprehension of Indonesian banking abbreviations (`TRF`, `BI-FAST`, `QRIS`, `Top Up VA`, `Pelunasan`, `Kasbon`, `Nabung`, `Dana Darurat`) and native tool-calling support.
* **Secondary Alternative:** **Hammer 2.1 (1.5B)** or **Llama 3.2 (1B / 3B)** via `llama.cpp` (Android JNI with Vulkan/CPU + Desktop `jvmMain` JNI with Vulkan/Metal/CPU).
* **Web (`wasmJsMain` / `jsMain`):** Implements `NoOpLocalSlmEngine` (`isSupported = false`), automatically routing uncategorized text through Tier 1 rules into the Staging Inbox without blocking Web builds.

---

## 2. Dynamic Enum Injection & Grammar Constraints

To eliminate hallucinated wallet/category/pocket IDs and keep prompt prefill latency under `800 ms` on mobile CPUs:

1. **Dynamic Enum Injection (v1.7.3 Active-Wallet & v1.5.0 Asset-Aware):**
   * Queries `wallets WHERE is_archived = 0 AND deleted_at_epoch IS NULL` and injects only active **spendable/credit `Wallets`** (`Cash`, `Bank`, `E-Wallet`, `Credit Card`, `PayLater`) into `<ACTIVE_WALLET_IDS>`, accompanied by compact prompt hints (`id | name | type | last4_digits_if_present`, e.g., `w_bca | BCA Main | BANK | ••••7890`) so masked account numbers on bank receipts match accurately.
   * **Archived Wallets & Locked `Time Deposits` (`FeatureFlag.INVESTMENTS`) are strictly excluded** from wallet enums so the SLM never proposes spending from an archived account or fixed-term deposit.
   * Injects visible `category_id` + `category_name` pairs (`deleted_at_epoch IS NULL`) into `<EXPENSE_CATEGORY_IDS>` / `<INCOME_CATEGORY_IDS>`.
   * When `FeatureFlag.SAVINGS == true`, injects active `savings_pocket_id` + `savings_pocket_name` pairs (`deleted_at_epoch IS NULL`, e.g., `"Dana Darurat"`, `"bluSaving"`, `"Liburan"`) into `<ACTIVE_SAVINGS_POCKET_IDS>` and enables Tool 5 (`create_savings_topup_draft`).
   * Total system prompt stays compact (`< 450 tokens`).
2. **Grammar-Constrained Decoding (`GBNF`):** Restricts token sampling so the model can **only** emit valid JSON conforming to the registered tool schemas.

---

## 3. The 6 Registered Automation Tools

### Tool 1: `query_recent_candidates`
Called first by the SLM to check whether a matching transaction already exists in `transactions`, `staging_transactions`, or v1.6.0 `recurring_transactions` (`deleted_at_epoch IS NULL`) within a short time window (catching cross-channel duplicates such as an e-commerce receipt + bank VA alert, two-sided transfer alerts, or already-recorded recurring bills).
```json
{
  "name": "query_recent_candidates",
  "description": "Search recent transactions, pending staging drafts, and v1.6.0 recurring schedules within a time window to detect duplicates or transfer pairs.",
  "parameters": {
    "type": "object",
    "properties": {
      "amount": { "type": "integer", "description": "Whole IDR amount to search around" },
      "tolerance_idr": { "type": "integer", "description": "Admin fee tolerance in IDR (0 to 10000)" },
      "window_minutes": { "type": "integer", "description": "Lookback window in minutes (default 15)" }
    },
    "required": ["amount"]
  }
}
```

### Tool 2: `create_transfer_draft`
Called when `query_recent_candidates` finds an opposite-direction wallet movement or when the text explicitly describes an inter-wallet transfer / e-wallet top-up.
```json
{
  "name": "create_transfer_draft",
  "parameters": {
    "type": "object",
    "properties": {
      "from_wallet_id": { "type": "string", "enum": ["<ACTIVE_WALLET_IDS>"] },
      "to_wallet_id": { "type": "string", "enum": ["<ACTIVE_WALLET_IDS>"] },
      "amount": { "type": "integer", "description": "Principal transfer amount in IDR" },
      "admin_fee": { "type": "integer", "description": "Admin fee in IDR (0 if none)" },
      "note": { "type": "string" },
      "confidence": { "type": "number", "minimum": 0.0, "maximum": 1.0 }
    },
    "required": ["from_wallet_id", "to_wallet_id", "amount", "confidence"]
  }
}
```

### Tool 3: `create_expense_draft`
Called for QRIS payments, debit/credit/PayLater purchases, bills, or e-commerce checkouts.
```json
{
  "name": "create_expense_draft",
  "parameters": {
    "type": "object",
    "properties": {
      "wallet_id": { "type": "string", "enum": ["<ACTIVE_WALLET_IDS>"] },
      "category_id": { "type": "string", "enum": ["<EXPENSE_CATEGORY_IDS>"] },
      "amount": { "type": "integer" },
      "merchant": { "type": "string", "description": "Normalized merchant name" },
      "note": { "type": "string" },
      "is_split_hint": { "type": "boolean", "description": "True if text suggests group split bill / talangan" },
      "confidence": { "type": "number", "minimum": 0.0, "maximum": 1.0 }
    },
    "required": ["wallet_id", "category_id", "amount", "confidence"]
  }
}
```

### Tool 4: `create_debt_draft`
Called when text indicates lending money to or borrowing money from an individual (`"pinjam"`, `"talangin"`, `"kasbon"`, `"bayar hutang"`).
```json
{
  "name": "create_debt_draft",
  "parameters": {
    "type": "object",
    "properties": {
      "direction": { "type": "string", "enum": ["LEND", "BORROW"] },
      "counterparty_name": { "type": "string" },
      "wallet_id": { "type": "string", "enum": ["<ACTIVE_WALLET_IDS>"] },
      "amount": { "type": "integer" },
      "note": { "type": "string" },
      "confidence": { "type": "number", "minimum": 0.0, "maximum": 1.0 }
    },
    "required": ["direction", "counterparty_name", "wallet_id", "amount", "confidence"]
  }
}
```

### Tool 5: `create_savings_topup_draft` *(Registered when `FeatureFlag.SAVINGS == true` and `>= 1` active Savings Pocket exists)*
Called when text indicates allocating funds from a liquid wallet into a v1.5.0 **Savings Pocket** (`"nabung"`, `"isi dana darurat"`, `"transfer ke kantong"`, `"bluSaving"`).
```json
{
  "name": "create_savings_topup_draft",
  "parameters": {
    "type": "object",
    "properties": {
      "from_wallet_id": { "type": "string", "enum": ["<ACTIVE_WALLET_IDS>"] },
      "to_savings_pocket_id": { "type": "string", "enum": ["<ACTIVE_SAVINGS_POCKET_IDS>"] },
      "amount": { "type": "integer" },
      "note": { "type": "string" },
      "confidence": { "type": "number", "minimum": 0.0, "maximum": 1.0 }
    },
    "required": ["from_wallet_id", "to_savings_pocket_id", "amount", "confidence"]
  }
}
```

### Tool 6: `ignore_notification`
Mandatory escape hatch so the SLM rejects bank promos, cashback ads, OTP codes, balance inquiries, and confirmed duplicate recurring transactions without fabricating entries.
```json
{
  "name": "ignore_notification",
  "parameters": {
    "type": "object",
    "properties": {
      "reason": { "type": "string", "enum": ["PROMO_OR_AD", "OTP_OR_SECURITY", "NON_TRANSACTION_INFO", "DUPLICATE_CONFIRMED"] }
    },
    "required": ["reason"]
  }
}
```

---

## 4. On-Device Resource & Lifecycle Guardrails

* **Optional Model Download Pack:** The base KMP binary stays lightweight (`~30 MB`). Users on Android and Desktop opt in via `More -> Automation & Organization -> Automation & AI -> Smart AI Engine` (and `Settings` on Desktop/Web) to download, verify SHA-256 checksum, or delete the GGUF model file on Wi-Fi.
* **Serial Execution & Memory Release:** Inference runs serially via a background worker (`WorkManager` on Android, background coroutine dispatcher on Desktop) with a strict `10-second` timeout and automatic context unloading after `60 seconds` of inactivity to keep idle RAM overhead near zero.
* **Battery Saver Bypass:** If OS Battery Saver is active on Android or available free RAM is `< 1.2 GB`, SLM inference is skipped and the raw text is routed directly to the Staging Inbox (`PENDING`) for manual review.
