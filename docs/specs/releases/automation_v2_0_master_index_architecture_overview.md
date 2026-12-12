# Automation v2.0 Master Index & Architecture Overview

**Module:** Automation Pipeline, URI Router (`budgetbuddy://`), Voice Input, Staging Inbox, Local SLM Tool-Calling & Platform Adapters  
**Target Release:** v2.0.0  
**Depends On:** v1.2–v1.7.0 (Share Sheet OCR, Pinned Templates, 5-Tab Navigation, Savings Pockets, Time Deposits, Modular Dashboard Widgets & Zero-Noise Rule, Dynamic Catppuccin Themes, Recurring Transactions, Desktop/Web Command Palette), v1.7.1–v1.7.3 (Grouped Navigation, Consolidated `wallets` with `account_number` / `account_holder_name` / `is_archived`, `AccountNumberNormalizer`, 4-Tier Waterfall Receipt `Note` & POS Parser, Mascot Empty States), v1.8.0 (Turso BYOD Delta Sync, `HybridLogicalClock`, Client-Side E2EE `SyncCryptoProvider`, `budgetbuddy://pair`), v1.8.1 (Smart Transaction Rules Engine with `ScheduleCondition`, Multi-Action `THEN` Pipeline & `Learned Rules`)  
**Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`) — *Do not modify or add `iosMain`*  
**Architecture:** 100% Offline Local-First SQLite (`commonMain`) + Dual-Path STT + Quantized On-Device SLM (`Q4_K_M`)

---

## 1. Architectural Overview & v1.7.1–v1.8.1 Baseline Alignment

**BudgetBuddy v2.0.0** builds directly on the complete **v1.7.1–v1.8.1** foundation—unifying background notification capture, upgraded receipt OCR, voice-to-transaction input, and scriptable URI deep links into a single, local-first automation pipeline across **Android**, **Desktop**, and **Web**:

* **Aligned with v1.7.1–v1.7.3 Consolidated `Wallets` & Receipt Intelligence:**
  * Resolves all wallets against the consolidated **`wallets`** table (`WHERE is_archived = 0 AND deleted_at_epoch IS NULL`), matching by UUID, case-insensitive wallet name, or normalized account number (`AccountNumberNormalizer`, including masked trailing digits `••••7890`).
  * Reuses the **v1.7.3 4-Tier Waterfall Receipt `Note` & POS Line-Item Parser** (`Indomaret`, `Alfamart`, etc.) and **Internal Transfer Auto-Match + Admin Fee Split** before invoking on-device AI.
  * Uses **`MascotEmptyState`** (`COZY_RESTING`) when the `Staging Inbox` is empty and suppresses **`PastelConfettiOverlay`** on background `AUTO_POSTED` items so celebrations only fire on explicit user confirmations.
* **Compatible with v1.8.0 Turso Sync, HLC & Client-Side E2EE:**
  * `staging_transactions` is strictly **device-local** (excluded from Turso sync so raw notifications captured on one device never duplicate drafts on another device).
  * Every confirmed or auto-posted draft commits through the single atomic repository write gate, stamping **`updated_hlc`** and **`origin_device_id`**, encrypting sensitive fields via **`SyncCryptoProvider`** when E2EE is enabled, and reconciling `wallets.balance_idr`.
  * Extends the unified **`budgetbuddy://`** URI scheme introduced in v1.8.0 (`budgetbuddy://pair`) with `/tx/new`, `/template/run`, `/ingest`, and `/voice`.
* **Powered by v1.8.1 Smart Transaction Rules Engine & `Learned Rules`:**
  * Tier 1 deterministic evaluation executes the full **v1.8.1 Smart Transaction Rules Engine** (`IF` multi-conditions including `ScheduleCondition`, `WalletCondition`, `AmountCondition`, `TextCondition`, `TransactionTypeCondition` $ightarrow$ `THEN` multi-actions `RenameTitle`, `SetCategory`, `SetOrAppendNote`, `ExcludeFromBudget`, plus `stop_processing`).
  * Confirming a draft in the `Staging Inbox` updates both `merchant_category_memory` and **v1.8.1 `learned_rules`** (`MerchantTitleNormalizer`).
* **Unified Navigation & v1.5.2 Catppuccin Theme Tokens:**
  * Automation settings reside under **`More -> Automation & Organization -> Automation & AI`** on Compact screens (`< 600.dp`) and in the unified **`Settings`** master-detail pane on Medium/Expanded screens (`>= 600.dp`), styled strictly with `MaterialTheme.colorScheme` semantic tokens across all 5 Catppuccin Latte & Mocha accent themes.

To keep technical context focused and AI-coding-agent friendly, the **v2.0.0** Automation specification is organized into **5 modular component documents**:

| Module | Specification File | Core Responsibility |
| :--- | :--- | :--- |
| **Module A** | `feature_spec_v2_0_staging_inbox_deterministic_rule_engine.md` | Device-local `staging_transactions` & `merchant_category_memory`, deterministic deduplication (`±5 min` transfer pairs + v1.6.0 recurring transaction collision guard), **v1.8.1 Smart Transaction Rules** execution, `DashboardWidget.STAGING_INBOX` (`Zero-Noise Rule`), auto-post IDR caps, and Batch Review (`Approve All High-Confidence` + inline quick-pick chips). |
| **Module B** | `feature_spec_v2_0_uri_based_automation_protocol.md` | Unified **`budgetbuddy://`** URI router (`/tx/new`, `/template/run`, `/ingest`, `/voice`, coexisting with v1.8.0 `/pair`) across Android intents, Desktop OS protocol/CLI handlers & Command Palette actions, and Web hash/query + Web Share Target routes; `ProgrammableTransactionPayload` schema (including `fromAccountNumber` / `toAccountNumber`); `Local Automation Key` (`bb_...`) security. |
| **Module C** | `feature_spec_v2_0_local_ai_tool_calling_engine.md` | Optional quantized SLM runtime (`Qwen 2.5 / 3 1.5B–1.7B Q4_K_M` via `llama.cpp` JNI on Android/Desktop), Dynamic Enum Injection (active non-archived `wallets` + `Savings Pockets`, excluding locked `Time Deposits`), GBNF grammar constraints, and the 6-tool JSON calling orchestrator. |
| **Module D** | `feature_spec_v2_0_platform_adapters_on_device_ocr_upgrade.md` | Native ingestion upgrades: Android `NotificationListenerService` (per-app allowlist + default wallet binding + OEM battery guidance) and upgraded v1.7.3 Share Sheet / File Drop On-Device OCR (`"Log to BudgetBuddy"`, Google ML Kit on Android + PDF/CSV parser on Desktop/Web). |
| **Module E** | `feature_spec_v2_0_voice_to_transaction_input_dual_path_stt.md` | User-selectable dual-path Speech-to-Text (`System / Web Speech` 0 MB default + optional `whisper.cpp` offline pack on Android/Desktop), spoken Indonesian IDR/slang normalizer, and Voice Input Overlay UX (triggered via FAB long-press, mic button, `budgetbuddy://voice`, or Command Palette / keyboard shortcut). |

---

## 2. End-to-End Ingestion & Processing Pipeline (v2.0.0)

```text
[ External & Interactive Triggers ]
 ├── URI Deep Links (budgetbuddy://tx/new, /template/run, /ingest, /voice) ──► [Module B]
 ├── Desktop / Web Command Palette & Keyboard Shortcuts                   ──► [Module B / E]
 ├── Android NotificationListenerService (Allowlisted Financial Apps)     ──► [Module D]
 ├── Share Sheet / File Drop Receipt OCR (Upgraded v1.7.3 Image/PDF/CSV)  ──► [Module D]
 └── Voice Input (Long-Press FAB / Mic / Shortcut -> Dual-Path STT)       ──► [Module E]
                                   │
                                   ▼
                 ┌───────────────────────────────────┐
                 │  Tier 1: Deterministic Fast-Path  │ ──► [Module A]
                 │  • Structured URI / Template      │
                 │  • Spoken IDR & Slang Normalizer  │
                 │  • AccountNumberNormalizer Match  │
                 │  • v1.8.1 Smart Rules + Memory    │
                 │  • Transfer Pair & Recurring Guard│
                 └─────────────────┬─────────────────┘
                                   │ (If raw/ambiguous text & SLM ready)
                                   ▼
                 ┌───────────────────────────────────┐
                 │  Tier 2: Local AI Tool-Calling    │ ──► [Module C]
                 │  • query_recent_candidates()      │
                 │  • create_transfer/expense/debt() │
                 │  • create_savings_topup_draft()   │
                 │  • ignore_notification()          │
                 └─────────────────┬─────────────────┘
                                   │
                                   ▼
                 ┌───────────────────────────────────┐
                 │  Tier 3: Staging Inbox / Ledger   │ ──► [Module A]
                 │  • Auto-Post (<= Cap & Trusted)   │
                 │  • Batch Review & Quick-Pick UI   │
                 │  • Atomic Write Gate + HLC/E2EE   │
                 └───────────────────────────────────┘
```

---

## 3. Core Design Guardrails Across v2.0.0

1. **Platform Scope (`androidMain`, `jvmMain`, `wasmJsMain`/`jsMain`):** All `expect`/`actual` contracts target Android, Desktop, and Web only. Do not introduce `iosMain` source sets or Apple-specific frameworks.
2. **Zero Cloud Telemetry & Device-Local Staging:** All OCR, speech normalizers, optional Whisper STT, SQLite lookups, and SLM tool-calling execute strictly on-device. `staging_transactions` stays local to the capturing device, while confirmed/auto-posted ledger entries sync cleanly via v1.8.0 Turso HLC + E2EE.
3. **Atomic Ledger, Active Wallet & Theme Integrity:** Confirmed or auto-posted staging items commit through the single atomic repository write gate (preserving `Long` integer IDR math, Transfer + child Admin Fee atomicity, active non-archived `wallets` filtering, `MascotEmptyState`, `PastelConfettiOverlay` suppression for silent auto-posts, and Catppuccin `MaterialTheme.colorScheme` tokens).
4. **Graceful Degradation:** On Web (`wasmJsMain`/`jsMain`) or devices where the optional Local AI SLM or Whisper offline pack is not downloaded—or when Battery Saver / Low-RAM mode is active—the pipeline falls back cleanly to System/Web Speech, Tier 1 deterministic rules, or the Staging Inbox for 1-tap manual review.
