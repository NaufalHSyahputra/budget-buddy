# Feature Specification: Receipt & Payment Proof Parsing — Local On-Device OCR (v1.2)

**Module:** Transactions, Wallets & Cross-Platform Image Capture Integration  
**Version:** 1.2  
**Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`)  
**Architecture:** Local-First Platform OCR (`Google ML Kit` on Android, `Tess4J` on Desktop, `Tesseract.js WASM` on Web) with Pure-Kotlin Dynamic Spatial & Keyword-Anchor Parser in `commonMain`

---

## 1. Overview & Problem Statement

Manually transcribing amounts, timestamps, merchant names, and administrative fees from Indonesian mobile banking proofs (BCA mobile, myBCA, Livin' by Mandiri, BRImo, BNI Mobile / wondr, SeaBank, Bank Jago, Blu), e-wallets (GoPay, OVO, DANA, ShopeePay, QRIS receipts), and physical thermal receipts creates friction immediately after paying.

The **Receipt & Payment Proof Parsing** module provides 100% offline, privacy-preserving on-device OCR extraction across **Android, Desktop, and Web** without sending sensitive financial screenshots to external cloud servers—integrating seamlessly with **BudgetBuddy** v1 and v1.1 features (**Automatic Transfer Admin Fee**, **Borrow & Lend / Split Bill**, and **Smart Local Account/Category Matching**) while always presenting a fast **Review & Confirm** bottom sheet rather than silent database writes.

---

## 2. Cross-Platform Entry Points & Privacy Lifecycle

### 2.1 Android Entry Points (`androidMain`)
1. **OS Share Sheet (`Share to BudgetBuddy`):** Registers `android.intent.action.SEND` (`image/*`) intent filter on `MainActivity` (`launchMode="singleTask"`) so users can tap **Share / Bagikan** inside any banking or e-wallet app immediately after paying.
2. **In-App Gallery & Camera Picker:** Uses `ActivityResultContracts.PickVisualMedia` (zero storage permission required) and `TakePicture` via `FileProvider` for physical thermal receipts or WhatsApp screenshots, triggered from **New Transaction (Step 1)** or the **v1.2 Home Screen Widget (`Scan`)**.

### 2.2 Desktop & Web Entry Points (`jvmMain`, `wasmJsMain` / `jsMain`)
1. **Clipboard Image Paste (`Ctrl+V` / `Cmd+V`):** Pressing `Ctrl+V` (or `Cmd+V`) anywhere on the Home Dashboard or New Transaction dialog reads image data directly from the system clipboard (`Toolkit.getDefaultToolkit().systemClipboard` on Desktop; `navigator.clipboard.read()` / `paste` event on Web)—enabling 1-second parsing of screenshots copied from WhatsApp Web or internet banking without saving files to disk.
2. **Drag-and-Drop Image Zone:** Dropping a `.png`, `.jpg`, or `.webp` receipt screenshot onto the Desktop window or Web viewport automatically triggers receipt OCR parsing.
3. **In-App File Picker:** Clicking **`Scan Receipt`** in **New Transaction (Step 1)** opens the native OS file chooser (`FileDialog` / `<input type="file" accept="image/*">`).

### 2.3 Privacy & Temporary Buffer Cleanup
* If `onboarding_completed == false`, incoming shared images are queued in memory/cache and processed automatically immediately after Onboarding completes.
* Receipt image buffers exist solely in volatile memory or temporary cache during active confirmation preview and are **purged immediately** upon saving or dismissing the sheet. **Zero external network calls** are made during OCR parsing.

---

## 3. Cross-Platform Local OCR Architecture (`expect` / `actual`)

### 3.1 Shared Platform OCR Contract (`commonMain`)
```kotlin
data class OcrTextLine(
    val text: String,
    val left: Float,    // Normalized 0.0f..1.0f (left edge)
    val top: Float,     // Normalized 0.0f..1.0f (top edge, top-left origin)
    val right: Float,   // Normalized 0.0f..1.0f (right edge)
    val bottom: Float,  // Normalized 0.0f..1.0f (bottom edge)
    val confidence: Float? = null
)

interface ReceiptOcrEngine {
    suspend fun recognizeText(imageBytes: ByteArray): Result<List<OcrTextLine>>
}
```

### 3.2 Platform Implementations (`androidMain`, `jvmMain`, `wasmJsMain`/`jsMain`)
* **Image Downscaling Guard (All Platforms):** Before invoking OCR, cap the longest image dimension at `1600px` while preserving aspect ratio to guarantee fast latency and safe memory usage on tall scrolling screenshots.
* **Android (`androidMain` — Google ML Kit Text Recognition v2):**
  * Uses `com.google.mlkit:text-recognition:16.0.1` (bundled Latin model, ~3.5 MB, 100% offline, `< 200ms` latency).
  * Normalizes `line.boundingBox` coordinates by `(imageWidth, imageHeight)` with top-left `(0, 0)` origin.
* **Desktop (`jvmMain` — Tess4J / Local Tesseract):**
  * Uses bundled `tessdata_fast` (`eng` + `ind` traineddata) via `Tess4J` on `Dispatchers.IO`, extracting line-level `Word` / `TextLine` bounding boxes normalized to `0.0f..1.0f`.
* **Web (`wasmJsMain` / `jsMain` — Tesseract.js WASM Web Worker):**
  * Runs `Tesseract.js` in an off-main-thread Web Worker using locally bundled/cached `.wasm` and `eng+ind.traineddata.gz` assets so the Compose UI remains responsive at 60fps. Extracts `lines` with normalized `bbox` coordinates.

---

## 4. Pure-Kotlin Receipt Parser Engine (`commonMain`)

### 4.1 Stage 1 — Dynamic Spatial Row Reconstruction (Scrolling-Screenshot Safe)
Indonesian digital receipts and thermal slips arrange data in two columns (*Label* on left, *Value* on right). Using a fixed percentage of image height fails on tall scrolling screenshots where two distinct rows can fall within `1.5%` of total image height.
* **Dynamic Line-Height Tolerance:**
  1. Compute `lineHeight = (bottom - top)` for all recognized `OcrTextLine` items and calculate `medianLineHeight`.
  2. Set the vertical row-grouping threshold dynamically:
     $$\text{verticalTolerance} = \text{medianLineHeight} \times 0.6\text{f}$$
  3. Sort lines by vertical center `cy = (top + bottom) / 2f` and cluster lines whose `cy` delta falls within `verticalTolerance`, sorting left-to-right by `left` to pair `Label <-> Value` accurately regardless of image aspect ratio.

### 4.2 Stage 2 — Indonesian IDR Currency & Decimal Normalization
Every candidate monetary string undergoes deterministic normalization into whole `Long` IDR:
* **Rule A (Indonesian Comma Cents):** Strings ending in `,00` or `,-` (e.g., `Rp 50.000,00`, `IDR 1.250.000,-`) strip the trailing `,00` / `,-` suffix first, then remove `.` thousand separators $\rightarrow$ `50000L`, `1250000L`.
* **Rule B (International Dot Cents):** Strings formatted like `IDR 50,000.00` strip the trailing `.00` suffix first, then remove `,` thousand separators $\rightarrow$ `50000L`.
* **Rule C (Standard Integer IDR):** Strings like `Rp50.000` or `Rp 2.500` strip non-digit characters directly $\rightarrow$ `50000L`, `2500L`.
* **Safety Guard:** Reject bare 10–16 digit account numbers, reference IDs, VA numbers, and timestamps (`12.30.45`) lacking currency prefixes (`Rp`, `IDR`) or monetary row labels.

### 4.3 Stage 3 — Resilient Keyword-Anchor Extraction & Source Detection
Extraction relies on **Indonesian financial keyword anchors**, limiting app fingerprinting strictly to source identification:
1. **Source Institution Detection (For Wallet Matching):** Scan header/footer lines for known institution tokens (`BCA` / `myBCA`, `Mandiri` / `Livin'`, `BRI` / `BRImo`, `BNI` / `wondr`, `SeaBank`, `Jago`, `Blu`, `GoPay`, `OVO`, `DANA`, `ShopeePay`, `QRIS`).
2. **Status Detection:**
   * **Success:** `"Berhasil"`, `"Transaksi Berhasil"`, `"Sukses"`, `"Pembayaran Berhasil"`, `"Selesai"`.
   * **Non-Success Warning:** `"Gagal"`, `"Dibatalkan"`, `"Menunggu Pembayaran"`, `"Pending"`, `"Expired"`. Triggers an amber warning banner on the review sheet.
3. **Transaction Type Classification:**
   * **`EXPENSE`:** Triggered by `"QRIS"`, `"Pembayaran"`, `"Merchant"`, `"Bayar"`, `"Purchase"`, `"Debit"`, or retail thermal receipt structure (`"Struk"`, `"Tunai"`, `"Kembalian"`).
   * **`TRANSFER`:** Triggered by `"Transfer"`, `"BI-FAST"`, `"Top Up"`, `"Isi Saldo"`, `"Virtual Account"`, or when the detected recipient matches one of the user's own wallet names in SQLite.
   * **`INCOME`:** Triggered by `"Transfer Masuk"`, `"Dana Masuk"`, `"Uang Masuk"`, `"Terima Dana"`, `"Kredit"`, `"Cashback"`, or `"Refund"`.
4. **Principal vs. Admin Fee Extraction (v1.1 Integration):**
   * Match spatial rows anchored by `"Nominal"`, `"Jumlah Transfer"`, `"Nilai Transaksi"`, or `"Subtotal"` $\rightarrow$ `principalAmount`.
   * Match spatial rows anchored by `"Biaya Admin"`, `"Biaya Transaksi"`, `"Biaya Layanan"`, or `"Admin Fee"` $\rightarrow$ `adminFee` (default `0L` if `"Gratis"` / `"Rp 0"`).
   * Cross-check against `"Total"` / `"Total Bayar"`: if `principalAmount + adminFee == totalAmount`, preserve both values so `Transfer` mode pre-fills both `Amount` and `Admin Fee`.

### 4.4 Stage 4 — Local SQLite Smart Matching
* **Wallet Resolution (`account_id`):** Fuzzy-match the detected source institution against active `accounts` in SQLite (case-insensitive substring match).
* **Category Suggestion (`category_id`):** Query past non-system transactions in SQLite matching the extracted `merchantName` first, falling back to built-in Indonesian merchant keyword heuristics (`"Pertamina"` $\rightarrow$ Fuel, `"PLN"`/`"PDAM"` $\rightarrow$ Bills, `"Kopi"`/`"Resto"`/`"Indomaret"` $\rightarrow$ Food & Drinks).
* **Timestamp Extraction:** Parse Indonesian date formats (`04 Des 2026 12:30`, `04/12/2026 12:30:15`, `2026-12-04`) or default to `Clock.System.now()`.

---

## 5. UI & UX Specifications (Review & Confirm Flow)

### 5.1 Parsing Loading & Low-Confidence Fallback States
* **Processing State:** Selecting, sharing, dropping, or pasting (`Ctrl+V`) an image opens a compact loading bottom sheet/modal (`"Reading receipt locally..."`).
* **Unreadable / Blurry Image Fallback:** If OCR extracts zero valid monetary amounts, transition smoothly into **New Transaction (Step 1 of 2)** with an inline helper banner (`"Couldn't detect amount automatically — enter manually"`) while keeping the receipt thumbnail accessible.

### 5.2 Pre-Filled Review & Confirm Sheet (Step 2 of 2)
1. **Receipt Source & Thumbnail Strip:** Displays a `44×44dp` rounded thumbnail on the left, source pill badge (`"Detected · BCA Mobile · QRIS"` or `"Scanned Receipt"`), and a `"View Receipt"` button opening a zoomable full-screen lightbox overlay.
2. **Non-Success Status Alert (Conditional):** Displays an amber warning banner (`warningContainer`) if status was detected as `Pending` or `Failed`.
3. **Full Editable v1 & v1.1 Controls:** Displays the standard Step 2 form (`Expense | Income | Transfer | Debt` switcher, tappable `Amount`, `Wallet` / `From -> To Wallet`, `Admin Fee` if Transfer, `Category`, 2-step `Date & Time Picker`, `Description / Note`, and `Split / Lend Part of This` toggle). Saving executes the atomic SQLite commit and purges the temporary receipt image buffer immediately.