# URI-Based Automation Protocol (`budgetbuddy://`)

[Docs index](../../INDEX.md) · [Automation v2.0.0](automation_v2_0_master_index_architecture_overview.md)

- **Module:** Deep Link Router (`commonMain`, `androidMain`, `jvmMain`, `wasmJsMain`) & External / Command Palette Integrations
- **Target Release:** v2.0.0
- **Depends On:** v1.2 (Pinned Templates & App Shortcuts), v1.5.0 (Savings Pockets), v1.7.0 (Desktop/Web Command Palette & Keyboard-First Navigation), v1.7.3 (Consolidated `wallets` & `AccountNumberNormalizer`), v1.8.0 (Unified `budgetbuddy://` Deep-Link Router & `budgetbuddy://pair`)
- **Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain`)
- **Architecture:** Custom URL Scheme (`budgetbuddy://`) + Graceful Partial Pre-Fill (`ProgrammableTransactionPayload`)

---

## 1. Overview & Unified `budgetbuddy://` Design Principles

Building upon the **v1.8.0 `budgetbuddy://pair`** deep-link infrastructure, **BudgetBuddy v2.0.0** expands the single unified **`budgetbuddy://`** URI router across **Android (`androidMain`)**, **Desktop (`jvmMain`)**, and **Web (`wasmJsMain`)** to enable scriptable transaction logging without restrictive OS background permissions (`READ_SMS`) and with full resilience against OEM battery killers.

Inspired by `programmable-object.json` partial pre-fill semantics:
1. **All fields are optional:** External scripts can pass as little as `amount=25000` or a full multi-field payload.
2. **Multi-identifier resolution:** Relational entities resolve against active non-archived records (`is_archived = 0 AND deleted_at_epoch IS NULL`) via strict UUID (`*Id`), case-insensitive display name (`fromWallet`, `category`, `savingsPocket`, `templateName`), or normalized account number (`fromAccountNumber`, `toAccountNumber` via **v1.7.3 `AccountNumberNormalizer`**).
3. **Non-blocking graceful fallback:** Unrecognized wallet, category, or pocket names never throw hard errors; they leave the field unset so the user can pick it cleanly in the UI.

---

## 2. Complete `budgetbuddy://` URI Endpoint Map (v1.8.0 – v2.0.0)

| Endpoint | Introduced | Purpose |
| :--- | :---: | :--- |
| `budgetbuddy://pair` | v1.8.0 | Cross-device Turso BYOD sync & E2EE pairing (`budgetbuddy://pair?data=<base64url>`). |
| `budgetbuddy://tx/new` | v2.0.0 | Opens `New Transaction` pre-filled with resolved parameters. Automatic posting requires `autoPost=true`, a valid `token`, a stable `requestId`, and an amount within the configured cap. |
| `budgetbuddy://template/run` | v2.0.0 | Loads an existing `Pinned Template` by `templateId` or `templateName`, optionally overriding `amount`, `note`, or `transactionDate`. |
| `budgetbuddy://ingest` | v2.0.0 | Accepts raw unstructured notification/receipt text (`rawText`) and routes it into the **Tier 1 Deterministic Rules (v1.8.1) + Tier 2 Local AI Tool-Calling Pipeline**. |
| `budgetbuddy://voice` | v2.0.0 | Launches the **Voice Input Overlay** immediately from Android Quick Settings Tiles, Home Screen widgets, Desktop shortcuts, or the Command Palette. |

### 2.1 Endpoint Usage Examples

* **Structured Transaction (`budgetbuddy://tx/new`):**
  * Query String Mode: `budgetbuddy://tx/new?type=expense&amount=35000&fromWallet=GoPay&category=Food%20%26%20Drinks&note=Kopi`
  * JSON Payload Mode: `budgetbuddy://tx/new?payload=<URL-encoded JSON of ProgrammableTransactionPayload>`
* **1-Tap Pinned Template (`budgetbuddy://template/run`):**
  * `budgetbuddy://template/run?templateName=Isi%20Bensin%20Motor&autoPost=true&token=bb_REPLACE_WITH_LOCAL_KEY&requestId=purchase-123`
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
| `fromWalletId` | `String?` | No | Primary UUID match against an active wallet’s `sync_id` (`is_archived = 0 AND deleted_at_epoch IS NULL`). |
| `fromWallet` | `String?` | No | Fallback case-insensitive match against active `wallets.name`. |
| `fromAccountNumber` | `String?` | No | Fallback normalized digit match (`v1.7.3 AccountNumberNormalizer`) against active `wallets.account_number`. |
| `toWalletId` | `String?` | No | Primary UUID match against an active wallet’s `sync_id` (for `income`, `transfer`, and `debt` with `borrow`). |
| `toWallet` | `String?` | No | Fallback case-insensitive match against active `wallets.name`. |
| `toAccountNumber` | `String?` | No | Fallback normalized digit match (`v1.7.3 AccountNumberNormalizer`) against active `wallets.account_number`. |
| `savingsPocketId` | `String?` | No | ID match against an active savings pocket. |
| `savingsPocket` | `String?` | No | Fallback case-insensitive match by savings pocket name (e.g., `"Dana Darurat"`). |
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
| `requestId` | `String?` | For authenticated auto-post | One case-sensitive ID per transaction. Use 1–128 letters, digits, periods, underscores, colons, or hyphens. Reuse the ID when retrying the same request. |

---

## 4. Platform Binding (`androidMain`, `jvmMain`, `wasmJsMain`) & Security Guardrails

### 4.1 Multi-Platform URI, CLI & Command Palette Registration

* **Android (`androidMain`):** Registers `<intent-filter>` with `android:scheme="budgetbuddy"` on `MainActivity` (`singleTask` launch mode) handling `onNewIntent()`, routing `/pair` to v1.8.0 Cloud Sync pairing and `/tx/new`, `/template/run`, `/ingest`, `/voice` to the v2.0.0 Automation Router. Also supports NDEF NFC tags encoded with `budgetbuddy://...`.
* **Desktop (`jvmMain`):**
  * Registers custom OS URL protocol handler (`java.awt.Desktop.setOpenURIHandler` + Linux `.desktop` `MimeType=x-scheme-handler/budgetbuddy`, Windows Registry `HKCU\Software\Classes\budgetbuddy`, and macOS `CFBundleURLTypes`).
  * Accepts direct command-line argument invocation (`budgetbuddy "budgetbuddy://tx/new?..."`) and forwards the URI to a running single-instance socket (`127.0.0.1` loopback IPC) so desktop launcher hotkeys (Raycast/Alfred/PowerToys/KRunner) and terminal scripts execute instantaneously without spawning duplicate windows.
* **Web (`wasmJsMain`):**
  * Parses deep-link routes via URL hash/query parameters (e.g., `#/tx/new?amount=25000&category=Food&note=Lunch` or `#/ingest?rawText=...`) on initial page load and `hashchange` events, enabling 1-click browser bookmarks and bookmarklets.
  * The PWA share target sends text to `./share`. The service worker forwards it to ingestion on supported browsers.
* **Desktop/Web Command Palette Integration (`jvmMain` & `wasmJsMain`):**
  * Registers built-in Command Palette entries backed by the internal `budgetbuddy://` router:
    * `Automation: Open Staging Inbox`
    * `Automation: Voice Transaction Entry` (`budgetbuddy://voice`)
    * `Automation: Smart Paste / Ingest Text` (opens a compact modal accepting pasted bank SMS/receipt text and dispatches `budgetbuddy://ingest?source=command_palette&rawText=...`)
    * `Template: Run <Pinned Template Name>` (`budgetbuddy://template/run?templateId=...`)

### 4.2 Anti-Spoofing Enforcement (`Local Automation Key`)

* The local key starts with `bb_` and contains 16 hexadecimal characters after the prefix. View or rotate it in **Automation & AI**. The platform credential vault stores the key separately from SQLite and a restore issues a new one.
* Authenticated auto-post requests that lack a valid key or request ID, or exceed the configured cap, go to **Draft Inbox**. An accepted request ID is consumed across all automation routes in the same local database, even when the first request needs review. Retention cleanup and key rotation preserve its fingerprint.
* For `/ingest`, automatic posting requires a trusted merchant and confidence of at least 0.90. An explicit `autoPost=true` request also requires a valid key and request ID. Trusted text ingestion without an explicit auto-post request retains its existing policy.
* Supply either one JSON payload or flat query parameters. Duplicate names and malformed encoding cannot authorize posting. Recognized malformed links can create a draft with a validation reason.
* Treat the key as a bearer secret. Keep it out of shared URLs, notes, and clipboard history. For Web, use an automation fragment instead of a query so the key stays out of the HTTP request. External launchers, browser history, and the operating system may retain a link supplied to them.
