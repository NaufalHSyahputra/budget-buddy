# Automation in BudgetBuddy v2.0.0

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

Android, Desktop, and Web route transaction captures through a shared local-first pipeline. Voiced amounts, links, templates, receipt text, statement files, and allowlisted Android notifications can produce drafts for the **Automation Inbox**. The Inbox keeps raw drafts on the device. Confirmed and automatically posted entries use the regular SQLite ledger and optional Turso sync.

## Component specs

| Spec | Responsibility |
| --- | --- |
| [Inbox and deterministic rules](feature_spec_v2_0_staging_inbox_deterministic_rule_engine.md) | Draft storage, wallet resolution, smart rules, duplicate detection, posting policy, and batch review. |
| [URI automation](feature_spec_v2_0_uri_based_automation_protocol.md) | Payloads for `/tx/new`, `/template/run`, `/ingest`, and `/voice`, plus the local automation key and platform link handling. |
| [Local AI](feature_spec_v2_0_local_ai_tool_calling_engine.md) | Optional Qwen classifier, grammar-constrained draft tools, and model lifecycle. |
| [Platform capture and receipt OCR](feature_spec_v2_0_platform_adapters_on_device_ocr_upgrade.md) | Android notification capture, share-sheet receipts, and Desktop and Web file imports. |
| [Voice input](feature_spec_v2_0_voice_to_transaction_input_dual_path_stt.md) | System speech, offline Whisper, spoken Indonesian amounts, and the voice overlay. |

## How capture reaches the ledger

1. An adapter sends a structured payload or text to the shared ingestion engine. The receipt path reuses the [v1.7.3 note and account matching rules](v1_7_3_account_details_smart_receipt.md). Voice capture normalizes spoken IDR before classification.
2. The engine resolves active wallets and categories, runs [smart transaction rules](v1_8_1_smart_rules_and_fixes.md), then checks learned categories and merchant memory. Replay, [recurring payment](v1_6_0_recurring_transactions.md), and transfer checks prevent duplicates. Transfer pairing needs a shared reference or matching account evidence in addition to amount and timing.
3. When deterministic rules cannot complete a text draft, a supported device with the optional model installed can use the local classifier. It proposes a draft with validated wallet, category, and savings pocket choices.
4. The engine classifies the result as a duplicate, ready to post, or needing review. Posting requires a complete draft, a source that allows automatic posting, and the configured trust and amount checks. It commits the draft and ledger updates atomically. The Home widget appears when drafts are pending. Opening or reviewing a draft uses the [shared theme and empty-state patterns](../../design_system.md).

[Ingestion engine](../../../composeApp/src/commonMain/kotlin/app/financialgps/data/AutomationIngestionEngine.kt) · [Posting rules](../../../composeApp/src/commonMain/kotlin/app/financialgps/automation/AutomationRules.kt)

## Financial assistant

Open the assistant from Home, More, or Automation & AI. It accepts typed or spoken Indonesian. Read tools calculate allowances, budget progress, spending, wallet balances, and net worth from SQLite. The optional local model helps route requests. Deterministic replies preserve the relationship between each amount and its label.

Transaction, budget, and rule proposals stay in the session until a user saves them. Clear chat removes the session timeline. Shared receipt OCR can use the local model to fill gaps before review. Model-suggested amounts, fees, and wallets require OCR evidence for their individual roles.

## Local data and sync

[`13.sqm`](../../../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/13.sqm) adds device-local drafts and syncable merchant memory. [`14.sqm`](../../../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/14.sqm) adds local statement fingerprints and clears the legacy SQLite automation key. Android, Desktop, and Web store the current key in platform credential storage. E2EE protects eligible synced merchant and ledger fields when enabled. [Database and sync guide](../../architecture/database_schema_and_sync.md#automation)

Android and Desktop can use optional local AI and Whisper packs. Android and supported browsers also provide system speech, which can require network access through the system provider. When speech or the model is unavailable, users can still use the local ledger and supported text or file capture paths. [Platform matrix](../../architecture/platform_matrix.md)
