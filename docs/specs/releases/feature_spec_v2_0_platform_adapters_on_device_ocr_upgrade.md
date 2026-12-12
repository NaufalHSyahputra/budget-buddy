# Feature Spec (v2.0.0): Platform Adapters & On-Device Receipt OCR Upgrade

**Module:** Native Ingestion Adapters (`androidMain`, `jvmMain`, `wasmJsMain`/`jsMain`)  
**Target Release:** v2.0.0  
**Depends On:** v1.5.1 (`NEEDS_REVIEW` & `STAGING_INBOX` Home Widgets), v1.6.0 (Recurring Transactions), v1.7.0 (Desktop/Web Keyboard-First Navigation), v1.7.3 (4-Tier Waterfall Receipt `Note` & POS Line-Item Parser, `AccountNumberNormalizer` & Admin Fee Split), v1.8.1 (Smart Transaction Rules Engine)  
**Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`)  
**Architecture:** Android `NotificationListenerService` + Upgraded v1.7.3 Share Sheet / File Drop OCR Pipeline

---

## 1. Overview

Building on the **v1.7.3 Smart Receipt Note & Transfer Auto-Match OCR**, **BudgetBuddy v2.0.0** introduces two major ingestion upgrades across supported platforms:

1. **Android `NotificationListenerService` (`androidMain`):** Automatically captures real-time Indonesian banking, PayLater, and e-wallet push notifications in the background and routes them into the **Staging Inbox** pipeline.
2. **Upgraded Share Sheet & File Drop OCR (`androidMain`, `jvmMain`, `wasmJsMain`):** Unifies the **v1.7.3 4-Tier Waterfall Receipt `Note` & POS Parser** and **`AccountNumberNormalizer`** with **Tier 1 Deduplication (v1.8.1 Smart Rules) + Tier 2 Local AI Tool-Calling** across mobile image shares and Desktop/Web `.pdf`/`.csv` imports.

---

## 2. Android `NotificationListenerService` (`androidMain`)

### 2.1 Explicit Per-App Allowlist (Privacy & Play Store Compliance)
* **Zero Broad Scanning:** BudgetBuddy **never** reads notifications from chat, social media, or non-financial apps.
* Users explicitly toggle which installed financial apps are monitored inside `More -> Automation & Organization -> Automation & AI -> Monitored Apps` (with preset quick-toggles for common Indonesian packages: `id.co.bankbca.mbca`, `id.bmri.livin`, `com.jago.digitalBanking`, `com.bcadigital.blu`, `id.co.seabank.id`, `com.gojek.app`, `ovo.id`, `id.dana`, `com.shopee.id`).
* **Per-App Default Wallet Binding:** Each enabled package can be mapped directly to an active non-archived `Wallet` (`is_archived = 0 AND deleted_at_epoch IS NULL`, e.g., `id.co.bankbca.mbca -> BCA Main`) so wallet resolution is 100% deterministic.
* **Prominent Disclosure:** Before opening `Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS`, the app displays a clear in-app disclosure explaining that notification text is processed 100% offline on-device and never transmitted externally.

### 2.2 OEM Battery Optimization Guidance
* Includes a live status indicator (`Active` vs. `Restricted by Battery Saver`) in `More -> Automation & Organization -> Automation & AI` with a 1-tap shortcut to `Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` and concise OEM tips (HyperOS/MIUI, ColorOS, OneUI) so background capture stays reliable.

---

## 3. Upgraded Share Sheet & Desktop/Web Receipt Drop (`androidMain`, `jvmMain`, `wasmJsMain`)

### 3.1 Multi-Platform Ingestion Entry Points
* **Android (`androidMain`):** Preserves the `ACTION_SEND` Share Sheet target (`image/*` and `application/pdf` labeled `"Log to BudgetBuddy"`) using bundled **Google ML Kit Text Recognition v2** and `PdfRenderer`.
* **Desktop (`jvmMain`) & Web (`wasmJsMain` / `jsMain`):** Supports drag-and-drop, file picker import, or Command Palette (`"Import Receipt / Statement"`) for `.pdf` e-statements / bank receipts (via Apache PDFBox / Kotlin text extraction) and `.csv` bank statements inside `Transactions -> Import Receipt / Statement`.

### 3.2 Unified Pipeline Combining v1.7.3 OCR & v2.0.0 Staging
1. Extracted receipt lines undergo Indonesian OCR digit normalization (`Rp 25.OOO` $ightarrow$ `Rp 25.000`, `IDR` prefixes, admin fee lines, and Indonesian date formats) and pass through the **v1.7.3 4-Tier Waterfall `Note` Extractor** (explicit `Berita`/`Catatan`/`Keterangan`, POS thermal receipt line items from `Indomaret`/`Alfamart` with `TOTAL` vs. `TUNAI`/`KEMBALI` isolation, channel fallback, and source app fallback) plus **`AccountNumberNormalizer`** internal transfer & admin fee detection.
2. When shared interactively by the user, opens the pre-filled Receipt Review sheet immediately; when imported in batch (e.g., multi-row `.csv`/`.pdf` bank statement) or triggered via `budgetbuddy://ingest`, routes items through **Tier 1 (v1.8.1 Smart Rules + v1.6.0 Recurring Guard) + Tier 2 Local AI Tool-Calling** with `source = 'OCR_SHARE'`.
3. Cross-channel deduplication automatically merges a shared QRIS/e-commerce receipt with an already-captured bank notification from the same `±5 minute` window.
