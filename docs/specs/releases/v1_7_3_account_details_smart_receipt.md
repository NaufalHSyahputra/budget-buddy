# Feature Specification: Account Details (`account_number` & `account_holder_name`), Safe Account Deletion, Smart Receipt Note Extraction & Transfer Auto-Match, and Expanded Icon Library (`v1.7.3`)

**Module:** Wallet Account Identity Fields & Privacy Masking, Safe 3-Option Account Deletion/Archival Flow, Waterfall Receipt Note Extractor (Digital Transfers + POS Thermal Receipts), Internal Transfer Destination Auto-Matcher, and Categorized 54-Icon Vector Library (`Accounts`, `Savings`, `Investments`)

**Version:** `1.7.3`

**Depends On:** [v1.7.1 Grouped More Hub & Unified Settings](v1_7_1_grouped_more_hub.md), [v1.7.2 Reactive Mascot](v1_7_2_reactive_mascot.md), [v1.7.0 Desktop & Web Workspace](v1_7_0_desktop_web_keyboard.md), [design system](../../design_system.md)

**Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`) — *Do not modify or add `iosMain`*

**Architecture:** 100% Offline-First Local SQLite (`commonMain`), Additive-Only Schema Evolution (forward-compatible with `v1.8.0` Turso Sync), Pure Compose Vector Icons (`commonMain`)

---

## 1. Release Overview & Goals (`v1.7.3`)

**BudgetBuddy v1.7.3** bridges real-world banking/payment identity with receipt OCR intelligence and clean account lifecycle management right before `v1.8.0` multi-device sync:

1. **Account Identity Fields (`account_number` & `account_holder_name`):** Store optional account/phone/card numbers and account holder names on `Wallets` (`Accounts`), with screen-privacy masking, 1-tap shareable copy, and normalized matching indices.
2. **Safe Account Deletion & Archival (`Delete Account`):** Allow users to delete or archive accounts safely without corrupting ledger-derived balances or orphaning cross-account transfers.
3. **Smart Receipt Note Extraction & POS Line-Item Parser (`Share Receipt`):** Automatically populate clean, meaningful `note` text from both digital transfer receipts (explicit note anchors + 4-tier contextual fallback) and physical POS thermal receipts (`Indomaret`, `Alfamart`, etc.) to dramatically improve `AutoCategorizeEngine` accuracy.
4. **Internal Transfer Destination Auto-Match:** Detect when a shared transfer receipt's destination account number matches one of the user's own `Accounts` (including masked receipt numbers like `****7890`) and automatically switch the transaction to `TRANSFER` with `From Account` and `To Account` pre-selected.
5. **Expanded Vector Icon Library (54 Icons):** Expand the pure Compose vector icon catalog across `Accounts`, `Savings`, and `Investments` with category filter tabs and search in `IconPickerSheet`.

---

## 2. Application Version Bump (`1.7.3`) — Standing Release Rule

Synchronize the version string and build numbers across every module and manifest:
1. **`commonMain`:** Update `AppInfo.VERSION_NAME = "1.7.3"` and increment `AppInfo.VERSION_CODE` (`+1`). Ensure `About` renders `"Version ${AppInfo.VERSION_NAME}"` (`Version 1.7.3`).
2. **Gradle (`gradle/libs.versions.toml` / `composeApp/build.gradle.kts`):** Update Android `versionName = "1.7.3"`, increment `versionCode` (`+1`), and update Desktop `nativeDistributions { packageVersion = "1.7.3" }`.
3. **Web PWA (`wasmJsMain` / `jsMain`):** Update `"version": "1.7.3"` in `manifest.json` (and `package.json` if present).

---

## 3. Feature 1: Account Number & Account Holder Name on `Accounts` (`Wallets`)

### 3.1 Additive SQLite Schema Migration (`v1.7.2 -> v1.7.3`)

Add 3 nullable/defaulted columns to the `wallets` table using idempotent `PRAGMA table_info(wallets)` checks (100% additive and compatible with `v1.8.0` Turso Sync):

```sql
ALTER TABLE wallets ADD COLUMN account_number TEXT NULL;
ALTER TABLE wallets ADD COLUMN account_holder_name TEXT NULL;
ALTER TABLE wallets ADD COLUMN is_archived INTEGER NOT NULL DEFAULT 0;
```

### 3.2 Account Number Normalization Utility (`AccountNumberNormalizer` in `commonMain`)

* **Display Storage:** Preserve user-entered formatting in `wallets.account_number` (e.g., `"1234-5678-90"` or `"0812-3456-7890"`).
* **Canonical Comparison Key (`normalizeForMatch(raw: String): String`):**
  1. Strip all non-alphanumeric characters (`spaces`, `-`, `.`, `(`, `)`).
  2. If the resulting digits start with `"62"` and have length `>= 10` (Indonesian mobile number used by E-Wallets or digital banks like Blu/Jago/SeaBank), normalize prefix `"62"` $\rightarrow$ `"0"`.
  3. Return lowercase canonical string for matching.

### 3.3 UI & Privacy Behavior in `WalletsScreen` & Add/Edit Account Form

1. **Adaptive Form Labels (`Add / Edit Account`):**
   * `Bank`: *"Account Number (Optional)"* + *"Account Holder Name (Optional)"*.
   * `E-Wallet`: *"Phone / Account Number (Optional)"* + *"Account Holder Name (Optional)"*.
   * `Credit & PayLater`: *"Card / Account Number (Optional)"* + *"Cardholder Name (Optional)"*.
   * `Cash`: Hide account number and holder name inputs.
2. **Masked Display & 1-Tap Copy on Account Cards:**
   * When `account_number` is non-empty, display masked digits by default (`"•••• 7890"` — last 4 characters) alongside `account_holder_name`.
   * Provide a compact **Eye Toggle** icon button to reveal/hide the full number on the card.
   * Provide a compact **`Copy`** icon button that copies a formatted string (`"${wallet.name} - ${wallet.accountNumber}${holderSuffix}"`, e.g., `"BCA - 1234567890 a.n. Naufal Hakim"`) to the system clipboard and shows a confirmation snackbar (`"Account details copied"`).

---

## 4. Feature 2: Safe Account Deletion & Archival (`Delete Account`)

Because `Current Balance` in BudgetBuddy is ledger-derived (`initial_balance_idr + sum(transactions)`), deleting an account with historical transactions or cross-account transfers must protect ledger integrity.

### 4.1 Deletion Decision Tree (`AccountDeletionUseCase`)

When the user taps **`Delete Account`** in `Edit Account` or the account overflow menu:

1. **Case A — Unused Account (`0` active transactions, `0` active recurring series, `0` active savings pockets):**
   * Show a simple confirmation dialog: *"Delete '${wallet.name}'? This account has no transactions."*
   * Upon confirmation, execute a soft-delete (`deleted_at_epoch = nowEpoch`, `is_dirty = 1` for sync compatibility).
2. **Case B — Account Has Existing History or Linked Schedules (`> 0` transactions, recurring series, or savings pockets):**
   * Present a 3-option modal (**`Manage Account Removal`**):
     * **Option 1: `Archive Account` *(Recommended Badge)*:**
       * Sets `wallets.is_archived = 1` and `include_in_total = 0`.
       * Hides the account from active account lists, transaction account pickers, and `Total Cash Balance`, while preserving 100% of past transactions and historical reports.
       * Include a collapsible **"Archived Accounts (N)"** footer in `WalletsScreen` with a **`Restore`** action.
     * **Option 2: `Move History & Delete`:**
       * Prompts user to select a target active account (`targetWalletId`).
       * Atomically inside one SQLite transaction: reassigns `wallet_id` (and `destination_wallet_id`) on all transactions, recurring series, and savings pockets to `targetWalletId`, soft-deletes the old account, and recalculates `targetWalletId.balance_idr` from its updated ledger.
     * **Option 3: `Delete Account & All Transactions` *(Destructive Danger Action)*:**
       * Requires explicit confirmation (`"Delete Forever"`).
       * Atomically inside one SQLite transaction:
         1. Soft-deletes all transactions belonging solely to `walletId`.
         2. **Cross-Account Transfer Orphan Guard:** Any `TRANSFER` transaction connecting `walletId` and another active account `peerWalletId` is converted on `peerWalletId` into a standalone `INCOME` (if money entered `peerWalletId`) or `EXPENSE` (if money left `peerWalletId`) with note suffix `"(from deleted account ${wallet.name})"` so `peerWalletId.balance_idr` never shifts unexpectedly during ledger reconciliation.
         3. Soft-deletes `walletId`.

---

## 5. Feature 3: Smart Receipt Note Extraction & POS Thermal Receipt Parser (`Share Receipt`)

Upgrade `ReceiptParser` (`commonMain`) so shared receipts automatically generate a clean, structured `note` that feeds directly into `AutoCategorizeEngine`.

### 5.1 Digital Transfer & E-Wallet Receipt Waterfall (`4-Tier Note Extraction`)

Run the following waterfall in strict priority order to populate `ParsedReceipt.note`:

1. **Tier 1 — Explicit Note / Remarks Labels (Highest Priority):**
   * Scan right-side or next-line values adjacent to case-insensitive Indonesian & English anchors:
     `Berita`, `Berita Transfer`, `Catatan`, `Keterangan`, `Pesan`, `Rincian`, `Detail Transaksi`, `Note`, `Remarks`, `Memo`, `Description`.
   * **Boilerplate & Noise Filter:** Discard extracted strings matching empty/placeholder values (`"-"`, `"--"`, `"null"`, `"tidak ada catatan"`, `"tidak ada berita"`, `"transaksi berhasil"`, `"transfer berhasil"`, `"biaya admin rp 0"`) or raw reference codes (`No. Ref`, `ID Transaksi`, `RRN`).
2. **Tier 2 — Biller / Product / POS Line-Item Summary (If Tier 1 is empty):**
   * **Billers & Top-Ups:** Extract product/service descriptors (`Token Listrik / PLN`, `BPJS Kesehatan`, `PDAM`, `Pulsa`, `Paket Data`, `E-Toll / Mandiri e-Money`, `Virtual Account <Merchant>`).
   * **Physical POS Thermal Receipts (`Indomaret`, `Alfamart`, `Superindo`, `FamilyMart`, etc.):** See Section 5.2 below.
3. **Tier 3 — Payment Channel + Destination Institution (If Tier 1 & 2 are empty):**
   * Combine detected channel (`Pembayaran QRIS`, `Transfer BI-FAST`, `Transfer Online`, `Top Up E-Wallet`) with destination bank/wallet name if present (e.g., `"Pembayaran QRIS"` or `"Transfer BI-FAST ke BCA"`).
4. **Tier 4 — Minimal Source App Fallback (If Tier 1–3 are empty):**
   * If a recognized source app header was detected (e.g., `Blu`, `Livin'`, `myBCA`, `BRImo`, `Jago`, `GoPay`, `OVO`, `DANA`, `ShopeePay`), set `"Transaksi via ${sourceAppName}"`; otherwise leave `note = ""`.
* **Length & Hygiene Cap:** Trim whitespace, collapse newlines to `", "`, strip timestamps/reference numbers, and truncate cleanly to **80 characters max**.

### 5.2 Physical POS Thermal Receipt Handling (`Indomaret`, `Alfamart`, etc.)

1. **Store Merchant Normalization (`ParsedReceipt.title`):**
   * Normalize legal entity headers to clean brand names:
     * `"PT. INDOMARCO PRISMATAMA"` / `"INDOMARET ..."` $\rightarrow$ `"Indomaret"`
     * `"PT. SUMBER ALFARIA TRIJAYA"` / `"ALFAMART ..."` $\rightarrow$ `"Alfamart"`
     * `"PT. LION SUPER INDO"` / `"SUPER INDO ..."` $\rightarrow$ `"Super Indo"`
2. **POS Line-Item Zone Extraction (`ParsedReceipt.note`):**
   * Isolate lines between the header separator (`====` / `----` / cashier header line) and summary anchors (`TOTAL`, `HARGA JUAL`, `TUNAI`, `QRIS`, `DEBIT`, `KEMBALI`).
   * Strip trailing quantity/price columns (`2  3,500  7,000` or `1 x 6.500`), ignore non-product lines (`DISKON`, `POTONGAN`, `HEMAT`, `VOUCHER`, `PPN`, `DPP`, `KANTONG PLASTIK`, `POINKU`, `PONTA`), and skip garbled thermal OCR lines (lines where non-alphanumeric symbol ratio `> 30%` or containing `< 3` letters).
   * Format up to **3 product names** in Title Case with remainder count:
     * Example: `"Aqua Air Mineral 600ml, Ultra Milk Coklat 250ml (+4 item lainnya)"`.
3. **POS Amount & Payment Method Guards:**
   * Anchor total amount extraction strictly on `TOTAL BELANJA` / `TOTAL BAYAR` / `TOTAL` (explicitly excluding `TUNAI` and `KEMBALI` lines so cash tendered or change is never parsed as the expense amount).
   * Detect footer payment labels (`QRIS`, `DEBIT BCA`, `GOPAY`, `OVO`, `DANA`, `SHOPEEPAY`) to pre-select a matching source account in `Wallets`.

### 5.3 Upgraded `AutoCategorizeEngine` Precedence (`title` + `note`)

Evaluate user keyword rules against both `title` and `note` using context-aware priority:
1. **POS Specific Item Match (`note` Tier 2 on retail stores):** If `title` is a general store (`Indomaret`, `Alfamart`, `Super Indo`, etc.) and `note` matches a specific item rule (e.g., `"PLN"` $\rightarrow$ *Bills*, `"Pulsa"` $\rightarrow$ *Phone*, `"Whiskas"` $\rightarrow$ *Pet Care*), the specific item rule wins.
2. **Merchant / Recipient Match (`title`):** Evaluate rules against `title` (e.g., `"Pertamina"` $\rightarrow$ *Transport*, `"Indomaret"` $\rightarrow$ *Groceries*).
3. **Explicit Note Match (`note` Tier 1):** Evaluate rules against user transfer remarks (e.g., `"Patungan makan siang"` $\rightarrow$ *Food & Dining*).
4. **Generic Channel Fallback (`note` Tier 3–4):** Evaluate generic channel rules (e.g., `"Pembayaran QRIS"`) last so generic channel rules never override specific merchants.

---

## 6. Feature 4: Internal Transfer Destination Auto-Match (`Share Receipt`)

When a user shares a transfer receipt between two of their own accounts, BudgetBuddy automatically detects the internal transfer instead of logging a false expense:

### 6.1 Source vs. Destination Account Extraction

1. **Directional Zone Parsing:** Separate extracted account numbers into:
   * **`sourceAccountCandidate`:** Numbers appearing near source labels (`Dari`, `Sumber Dana`, `Rekening Asal`, `From`).
   * **`destinationAccountCandidate`:** Numbers appearing near destination labels (`Ke`, `Tujuan`, `Penerima`, `Nomor Tujuan`, `To`, `Beneficiary`).
2. **Exact & Masked Number Matching (`AccountMatcher`):**
   * Normalize both receipt candidate and `wallets.account_number` using `AccountNumberNormalizer`.
   * **Exact Match:** `normalizedCandidate == normalizedWalletNumber`.
   * **Masked Receipt Match (`****7890` / `1234****7890`):** Many Indonesian banking apps mask middle/leading digits on receipts. Extract the trailing unmasked digits (minimum **4 digits**, e.g., `"7890"`). Match against active wallets whose normalized `account_number` ends with those digits. If multiple wallets share the same last 4 digits, disambiguate using fuzzy token overlap between the receipt recipient name and `wallets.account_holder_name`.

### 6.2 Auto-Configuring the Review & Confirm Screen

* **When `destinationAccountCandidate` matches an active user `Wallet` (`destWallet`):**
  1. Automatically switch transaction type from `EXPENSE` $\rightarrow$ **`TRANSFER`**.
  2. Pre-select **`To Account` = `destWallet`**.
  3. If `sourceAccountCandidate` (or receipt bank header) also matches a distinct user `Wallet` (`srcWallet`, where `srcWallet.id != destWallet.id`), pre-select **`From Account` = `srcWallet`**.
  4. **Transfer Admin Fee Split (`BI-FAST Rp 2.500` / `RTOL Rp 6.500`):** If the receipt contains a non-zero transfer admin fee (`adminFeeIdr > 0`) alongside an internal transfer, show a pre-checked toggle on the confirmation sheet:
     * `"Record admin fee (${formatIdr(adminFeeIdr)}) as separate expense"`
     * When confirmed, atomically insert the `TRANSFER` for the principal transfer amount (`amountIdr`) **plus** an `EXPENSE` transaction for `adminFeeIdr` on `From Account` (auto-categorized under *Bank Fees / Admin*) so both source and destination balances reconcile accurately.
* **External Recipient Memory Bonus (When destination is NOT one of the user's accounts):**
  * Persist a lightweight local mapping `(normalizedDestinationNumber -> lastUsedTitle, lastUsedCategoryId)` upon save so future transfers to the same external account number auto-fill the recipient name and category even when the bank receipt masks the recipient's name.

---

## 7. Feature 5: Expanded Vector Icon Library (`Accounts`, `Savings`, `Investments`)

Expand the pure Compose vector icon registry (`BudgetBuddyIcons` in `commonMain`, built with `ImageVector.Builder` / Lucide-style strokes—zero external image assets) to **54 icons** organized into 3 domain groups:

1. **`Accounts` (18 Icons):**
   * `wallet`, `bank`, `credit_card`, `cash_banknote`, `coins`, `smartphone_ewallet`, `qr_code`, `vault_safe`, `storefront_business`, `briefcase`, `family_joint`, `piggy_bank`, `landmark`, `receipt`, `globe_international`, `shield_check`, `sparkles`, `star`.
2. **`Savings` (20 Icons):**
   * `home_house`, `car`, `motorcycle`, `airplane_travel`, `graduation_cap`, `shield_emergency`, `heart_medical`, `ring_wedding`, `baby_stroller`, `laptop_gadget`, `smartphone_upgrade`, `mosque_pilgrimage`, `gift_box`, `umbrella_rainy_day`, `pet_paw`, `camera_hobby`, `sofa_furniture`, `tools_renovation`, `tree_nature`, `target_goal`.
3. **`Investments` (16 Icons):**
   * `trending_up_stocks`, `gold_bars`, `pie_chart_mutual_fund`, `building_real_estate`, `certificate_bonds`, `percent_dividend`, `bar_chart`, `gem_precious`, `cpu_crypto`, `layers_etf`, `scale_balanced`, `compass_strategy`, `trophy_milestone`, `rocket_growth`, `anchor_fixed_income`, `briefcase_portfolio`.

### `IconPickerSheet` UX Enhancements
* **Context-Aware Default Tab:** Opening `IconPickerSheet` from `Accounts`, `Savings`, or `Investments` automatically selects the matching category filter chip first, while allowing users to switch tabs or select **`All (54)`**.
* **Instant Keyword Filter:** Include a compact search input at the top of `IconPickerSheet` matching icon tags (e.g., typing `"rumah"` or `"house"` highlights `home_house`; typing `"emas"` or `"gold"` highlights `gold_bars`).

---

## 8. Verification (`commonTest` & Multi-Platform Build)

1. **Unit Tests (`commonTest`):**
   * Assert `AppInfo.VERSION_NAME == "1.7.3"`.
   * **Account Number Normalization & Masked Matching:** Verify `"0812-3456-7890"` matches `"+6281234567890"`, and `"****7890"` matches `"1234567890"` (including disambiguation via `account_holder_name`).
   * **Safe Account Deletion:** Verify archiving hides an account from active total balance; verify moving history updates `targetWallet.balance_idr` accurately; verify deleting an account with a cross-account transfer converts the peer leg cleanly without corrupting `peerWallet.balance_idr`.
   * **Waterfall Receipt Note & POS Parser:** Verify Tier 1 explicit `Berita`/`Catatan` extraction, boilerplate filtering (`"-"` skipped), Tier 2 POS thermal item extraction for `Indomaret`/`Alfamart` (`"Aqua Air Mineral 600ml, Ultra Milk Coklat 250ml (+4 item lainnya)"`), Tier 3–4 fallback, and `AutoCategorizeEngine` precedence (`POS item` > `Title` > `Explicit Note` > `Channel`).
   * **Internal Transfer Auto-Match & Fee Split:** Verify matching destination account auto-switches receipt to `TRANSFER`, pre-selects `From Account` + `To Account`, and splits `adminFeeIdr` into a separate `EXPENSE`.
   * **Icon Registry:** Assert all 54 icons resolve non-null `ImageVector` instances across `Accounts`, `Savings`, and `Investments`.
2. **Multi-Platform Build & Regression Check:**
   * Compile `commonMain`, `androidMain`, `jvmMain`, and `wasmJsMain`/`jsMain` and run `./gradlew testDebugUnitTest` / `jvmTest` to confirm zero build or test regressions.