# Feature Spec (v2.0.0): URI-Based Automation Protocol (`budgetbuddy://`)

**Module:** Deep Link Router (`commonMain`, `androidMain`, `jvmMain`, `wasmJsMain`/`jsMain`) & External / Command Palette Integrations  
**Target Release:** v2.0.0  
**Depends On:** v1.2 (Pinned Templates & App Shortcuts), v1.5.0 (Savings Pockets), v1.7.0 (Desktop/Web Command Palette & Keyboard-First Navigation), v1.7.3 (Consolidated `wallets` & `AccountNumberNormalizer`), v1.8.0 (Unified `budgetbuddy://` Deep-Link Router & `budgetbuddy://pair`)  
**Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`)  
**Architecture:** Custom URL Scheme (`budgetbuddy://`) + Graceful Partial Pre-Fill (`ProgrammableTransactionPayload`)

---

## 1. Overview & Unified `budgetbuddy://` Design Principles

Building upon the **v1.8.0 `budgetbuddy://pair`** deep-link infrastructure, **BudgetBuddy v2.0.0** expands the single unified **`budgetbuddy://`** URI router across **Android (`androidMain`)**, **Desktop (`jvmMain`)**, and **Web (`wasmJsMain` / `jsMain`)** to enable scriptable transaction logging without restrictive OS background permissions (`READ_SMS`) and with full resilience against OEM battery killers.

Inspired by `programmable-object.json` partial pre-fill semantics:
1. **All fields are optional:** External scripts can pass as little as `amount=25000` or a full multi-field payload.
2. **Multi-identifier resolution:** Relational entities resolve against active non-archived records (`is_archived = 0 AND deleted_at_epoch IS NULL`) via strict UUID (`*Id`), case-insensitive display name (`fromWallet`, `category`, `savingsPocket`, `templateName`), or normalized account number (`fromAccountNumber`, `toAccountNumber` via **v1.7.3 `AccountNumberNormalizer`**).
3. **Non-blocking graceful fallback:** Unrecognized wallet, category, or pocket names never throw hard errors; they leave the field unset so the user can pick it cleanly in the UI.

---

## 2. Complete `budgetbuddy://` URI Endpoint Map (v1.8.0 – v2.0.0)

| Endpoint | Introduced | Purpose |
| :--- | :---: | :--- |
| `budgetbuddy://pair` | v1.8.0 | Cross-device Turso BYOD sync & E2EE pairing (`budgetbuddy://pair?data=<base64url>`). |
| `budgetbuddy://tx/new` | v2.0.0 | Opens `New Transaction` pre-filled with resolved parameters—or saves directly to SQLite when `autoPost=true` with a valid `token` (`bb_...`) and `amount <= automation_auto_post_max_amount_idr`. |
| `budgetbuddy://template/run` | v2.0.0 | Loads an existing `Pinned Template` by `templateId` or `templateName`, optionally overriding `amount`, `note`, or `transactionDate`. |
| `budgetbuddy://ingest` | v2.0.0 | Accepts raw unstructured notification/receipt text (`rawText`) and routes it into the **Tier 1 Deterministic Rules (v1.8.1) + Tier 2 Local AI Tool-Calling Pipeline**. |
| `budgetbuddy://voice` | v2.0.0 | Launches the **Voice Input Overlay** immediately from Android Quick Settings Tiles, Home Screen widgets, Desktop shortcuts, or the Command Palette. |

### 2.1 Endpoint Usage Examples
* **Structured Transaction (`budgetbuddy://tx/new`):**
  * Query String Mode: `budgetbuddy://tx/new?type=expense&amount=35000&fromWallet=GoPay&category=Food%20%26%20Drinks&note=Kopi`
  * JSON Payload Mode: `budgetbuddy://tx/new?payload=<URL-encoded JSON of ProgrammableTransactionPayload>`
* **1-Tap Pinned Template (`budgetbuddy://template/run`):**
  * `budgetbuddy://template/run?templateName=Isi%20Bensin%20Motor&autoPost=true&token=bb_9f8a2c1d`
* **Raw Text Ingest (`budgetbuddy://ingest`):**
  * `budgetbuddy://ingest?source=macrodroid&rawText=Pembayaran%20QRIS%20Rp%2045.000%20di%20Kopi%20Kenangan`
* **Voice Entry (`budgetbuddy://voice`):**
  * `budgetbuddy://voice`

---

## 3. `ProgrammableTransactionPayload` Schema Specification

| Field | Type | Required | Resolution & Validation Rules |
| :--- | :--- | :---: | :--- |
| `type` | `String?` | No | `'expense'`, `'income'`, `'transfer'`, `'debt'`, or `'savings_topup'` (case-insensitive). Defaults to `'expense'`. |
| `amount` | `Long?` | No | Whole IDR integer (e.g., `50000`). Strips thousand separators (`.` / `,`) automatically. |
| `adminFee` | `Long?` | No | Whole IDR integer (`>= 0`). Applied when `type = 'transfer'`. |
| `fromWalletId` | `String?` | No | Primary UUID match against active non-archived `wallets.id` (`is_archived = 0 AND deleted_at_epoch IS NULL`). |
| `fromWallet` | `String?` | No | Fallback case-insensitive match against active `wallets.name`. |
| `fromAccountNumber` | `String?` | No | Fallback normalized digit match (`v1.7.3 AccountNumberNormalizer`) against active `wallets.account_number`. |
| `toWalletId` | `String?` | No | Primary UUID match against active non-archived `wallets.id` (for `income`, `transfer`, and `debt` with `borrow`). |
| `toWallet` | `String?` | No | Fallback case-insensitive match against active `wallets.name`. |
| `toAccountNumber` | `String?` | No | Fallback normalized digit match (`v1.7.3 AccountNumberNormalizer`) against active `wallets.account_number`. |
| `savingsPocketId` | `String?` | No | Primary UUID match against active `savings_pockets.id` (`deleted_at_epoch IS NULL`, when `FeatureFlag.SAVINGS` is enabled). |
| `savingsPocket` | `String?` | No | Fallback case-insensitive match against `savings_pockets.name` (e.g., `"Dana Darurat"`). |
| `categoryId` | `String?` | No | Primary UUID match against visible `categories.id` (`deleted_at_epoch IS NULL`). |
| `category` | `String?` | No | Fallback case-insensitive match against visible `categories.name`. |
| `note` | `String?` | No | Pre-filled description/note text (URL-decoded, trimmed, max 200 chars). |
| `transactionDate` | `String?` | No | ISO-8601 timestamp (`YYYY-MM-DDTHH:mm:ss` or `YYYY-MM-DD`). Defaults to current local time. |
| `debtDirection` | `String?` | No | `'lend'` or `'borrow'` (when `type = 'debt'`). Defaults to `'lend'`. |
| `counterparty` | `String?` | No | Person/entity name for `type = 'debt'` or split-bill `expense`. |
| `lentAmount` | `Long?` | No | Split-bill lent portion (`0 < lentAmount <= amount`) when `type = 'expense'`. |
| `dueDate` | `String?` | No | ISO date (`YYYY-MM-DD`) for `type = 'debt'` repayment due date. |
| `templateId` | `String?` | No | Used by `/template/run`. Primary UUID match against active `pinned_templates.id`. |
| `templateName` | `String?` | No | Used by `/template/run`. Fallback case-insensitive match against active `pinned_templates.name`. |
| `rawText` | `String?` | No | Used by `/ingest`. Raw unstructured notification/receipt string (max 1,000 chars). |
| `source` | `String?` | No | Trigger source label (`macrodroid`, `tasker`, `nfc_tag`, `desktop_cli`, `command_palette`, `web_bookmarklet`, `widget`). |
| `autoPost` | `Boolean` | No | Defaults to `false`. If `true`, `token` is valid, all required fields are resolved, and `amount <= automation_auto_post_max_amount_idr`, posts directly to SQLite (stamping `updated_hlc` for v1.8.0 sync). |
| `token` | `String?` | No | Local security key (`bb_...`) required to authorize `autoPost = true`. |

---

## 4. Platform Binding (`androidMain`, `jvmMain`, `wasmJsMain`) & Security Guardrails

### 4.1 Multi-Platform URI, CLI & Command Palette Registration
* **Android (`androidMain`):** Registers `<intent-filter>` with `android:scheme="budgetbuddy"` on `MainActivity` (`singleTask` launch mode) handling `onNewIntent()`, routing `/pair` to v1.8.0 Cloud Sync pairing and `/tx/new`, `/template/run`, `/ingest`, `/voice` to the v2.0.0 Automation Router. Also supports NDEF NFC tags encoded with `budgetbuddy://...`.
* **Desktop (`jvmMain`):**
  * Registers custom OS URL protocol handler (`java.awt.Desktop.setOpenURIHandler` + Linux `.desktop` `MimeType=x-scheme-handler/budgetbuddy`, Windows Registry `HKCU\Software\Classesudgetbuddy`, and macOS `CFBundleURLTypes`).
  * Accepts direct command-line argument invocation (`budgetbuddy "budgetbuddy://tx/new?..."`) and forwards the URI to a running single-instance socket (`127.0.0.1` loopback IPC) so desktop launcher hotkeys (Raycast/Alfred/PowerToys/KRunner) and terminal scripts execute instantaneously without spawning duplicate windows.
* **Web (`wasmJsMain` / `jsMain`):**
  * Parses deep-link routes via URL hash/query parameters (e.g., `#/tx/new?amount=25000&category=Food&note=Lunch` or `#/ingest?rawText=...`) on initial page load and `hashchange` events, enabling 1-click browser bookmarks and bookmarklets.
  * Registers a PWA `share_target` manifest entry so mobile/desktop browsers can share selected receipt text directly into `#/ingest`.
* **Desktop/Web Command Palette Integration (`jvmMain` & `wasmJsMain`):**
  * Registers built-in Command Palette entries backed by the internal `budgetbuddy://` router:
    * `Automation: Open Staging Inbox`
    * `Automation: Voice Transaction Entry` (`budgetbuddy://voice`)
    * `Automation: Smart Paste / Ingest Text` (opens a compact modal accepting pasted bank SMS/receipt text and dispatches `budgetbuddy://ingest?source=command_palette&rawText=...`)
    * `Template: Run <Pinned Template Name>` (`budgetbuddy://template/run?templateId=...`)

### 4.2 Anti-Spoofing Enforcement (`Local Automation Key`)
* Stored in `app_settings.automation_uri_token` (auto-generated 16-character alphanumeric token prefixed with `bb_`, e.g., `bb_9f8a2c1d7e4b`), viewable and regeneratable in `More -> Automation & Organization -> Automation & AI -> URI Automation` (and `Settings` on Desktop/Web).
* Any external URI invocation with `autoPost=true` whose `token` is missing or invalid—or whose `amount` exceeds `automation_auto_post_max_amount_idr`—is **automatically downgraded** to `autoPost=false` and routed to the **Staging Inbox (`PENDING`)**, preventing malicious web links or chat messages from silently altering balances.
* For `/ingest`, `autoPost` is ignored unless the downstream classifier matches a trusted `merchant_category_memory` rule with `auto_post_enabled = 1` and `amount <= automation_auto_post_max_amount_idr`.
