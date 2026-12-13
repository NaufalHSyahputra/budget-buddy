# Smart Categorization & Auto-Categorize Rules (v1.3)

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Module:** Transactions, Receipt OCR Integration & Rule Engine
- **Version:** 1.3
- **Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`)
- **Architecture:** Local-First Deterministic 3-Tier Rule Engine (`My Rules` > `Learned Rules` > `System Merchant Lexicon`) in `commonMain`

---

## 1. Overview & Problem Statement

When users share banking or e-wallet receipts via OCR (v1.2) or type manual expense/income entries, manually selecting a category on every transaction slows down daily logging. Existing keyword matching breaks down in three common Indonesian scenarios:
1. **OCR Merchant vs. User Note Mismatch:** OCR reads raw legal/QRIS merchant names (e.g., `"PT SUMBER ALFARIA TRIJAYA"` or `"WARUNG MAKAN BU SITI ID10293"`), while users edit the `Note` field to `"Beli minum"` or `"Nasi Padang"`, erasing the original merchant signal for future visits.
2. **Dynamic User Categories:** Users rename or customize their categories (e.g., `"Jajan & Kopi"` instead of `"Food & Drinks"`), making hardcoded English category names unreliable.
3. **Personal Transfers & Multi-Purpose Merchants:** Paying local vendors via BI-FAST to personal names (`"BUDI SANTOSO"`) or shopping at minimarkets (`Indomaret` for snacks vs. monthly groceries) requires user-controlled overrides.

The **Smart Categorization & Auto-Categorize Rules** engine solves this 100% offline in `< 10 ms` by combining explicit user-defined rules (`My Rules`), automatic local learning from both OCR receipts and manual notes (`Learned Rules`), and an Indonesian merchant lexicon (`System Lexicon`).

---

## 2. Rule Priority Hierarchy (Deterministic Evaluation)

Every incoming transaction (from Receipt OCR or manual entry) is evaluated top-to-bottom through three strictly ordered priority tiers:

1. **Tier 1 — `My Rules` (Highest Priority, User-Owned):**
   * Rules explicitly created, duplicated, or edited by the user.
   * **Absolute Override:** Always wins over Tier 2 and Tier 3, and is **never** modified or overwritten by automatic learning.
   * Supports optional secondary conditions (specific `Wallet` or `IDR Amount Range`).
2. **Tier 2 — `Learned Rules` (Read-Only System Memory):**
   * Automatically generated and reinforced locally when the user confirms categories from OCR receipts or consistent manual notes.
   * **Read-Only Protection:** Users cannot directly edit a `Learned Rule`. To customize it, users tap **`Duplicate`**, which copies the rule into **`My Rules` (Tier 1)** while leaving the original `Learned Rule` untouched.
   * **Forget Guard (Option A):** Users may tap **`Forget`** on a `Learned Rule` to remove it and block that normalized keyword from being auto-learned again.
3. **Tier 3 — `System Merchant Lexicon` (Cold-Start Fallback):**
   * Built-in Indonesian merchant & utility dictionary (e.g., `PERTAMINA`, `SHELL`, `PLN`, `PDAM`, `BPJS`, `INDOMARET`, `ALFAMART`, `APOTEK`, `KAI`, `GOJEK`, `GRAB`, `TOKOPEDIA`, `SHOPEE`).
   * Maps dynamically to the user's existing SQLite categories via `icon_key` and multilingual category aliases (`"Fuel"` / `"Bensin"`, `"Bills"` / `"Tagihan"`, `"Health"` / `"Kesehatan"`).

---

## 3. Database Schema Extensions (SQLite)

### 3.1 `transactions` Table Extension

* `raw_merchant TEXT NULL`: Stores the normalized merchant/recipient string extracted by Receipt OCR independently of the user-editable `note` column so merchant memory persists even when the user rewrites `note`.

### 3.2 `user_category_rules` Table (Tier 1 — `My Rules`)
```sql
CREATE TABLE user_category_rules (
    id TEXT PRIMARY KEY,
    keyword TEXT NOT NULL,
    keyword_normalized TEXT NOT NULL,
    match_type TEXT NOT NULL DEFAULT 'CONTAINS', -- 'CONTAINS' | 'EXACT'
    transaction_type TEXT NULL,                  -- 'EXPENSE' | 'INCOME' | NULL (Any)
    category_id TEXT NOT NULL REFERENCES categories(id) ON DELETE CASCADE,
    wallet_id TEXT NULL REFERENCES accounts(id) ON DELETE SET NULL,
    min_amount INTEGER NULL,                     -- Optional IDR lower bound (inclusive)
    max_amount INTEGER NULL,                     -- Optional IDR upper bound (inclusive)
    is_enabled INTEGER NOT NULL DEFAULT 1,
    priority_order INTEGER NOT NULL DEFAULT 0,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);
CREATE INDEX idx_user_rules_enabled ON user_category_rules(is_enabled, priority_order);
```

### 3.3 `learned_category_rules` Table (Tier 2 — `Learned Rules`)
```sql
CREATE TABLE learned_category_rules (
    id TEXT PRIMARY KEY,
    keyword_display TEXT NOT NULL,
    keyword_normalized TEXT NOT NULL UNIQUE,
    source_type TEXT NOT NULL,                   -- 'OCR_MERCHANT' | 'MANUAL_NOTE'
    transaction_type TEXT NOT NULL,              -- 'EXPENSE' | 'INCOME'
    category_id TEXT NOT NULL REFERENCES categories(id) ON DELETE CASCADE,
    confirmation_count INTEGER NOT NULL DEFAULT 1,
    is_forgotten INTEGER NOT NULL DEFAULT 0,     -- 1 = User tapped 'Forget'; never re-learn
    last_matched_at INTEGER NOT NULL,
    created_at INTEGER NOT NULL
);
CREATE INDEX idx_learned_rules_lookup ON learned_category_rules(keyword_normalized, is_forgotten);
```

---

## 4. Auto-Learning & Anti-Pollution Rules

### 4.1 Keyword Normalization Pipeline

Before storing or matching any `raw_merchant` or manual `note`:
1. Convert to lowercase, trim whitespace, and strip QRIS/POS noise tokens (e.g., `ID1029384...`, `NMID`, `PT `, `CV `, `TBK`, trailing branch codes/numbers).
2. Reject strings shorter than `4 characters` or purely numeric strings.

### 4.2 Learning Thresholds by Source

* **OCR Merchant (`source_type = 'OCR_MERCHANT'`):**
  * Promoted to `learned_category_rules` after **1 confirmation** when the user saves an OCR-parsed transaction (unless `keyword_normalized` is marked `is_forgotten = 1`).
  * If the user later selects a different category for the same merchant, update `category_id` and reset `confirmation_count = 1` (unless overridden by a Tier 1 `My Rule`).
* **Manual Note (`source_type = 'MANUAL_NOTE'`):**
  * Filtered against a built-in **Indonesian & English Stop-Word List** (`"bayar"`, `"beli"`, `"makan"`, `"minum"`, `"jajan"`, `"transfer"`, `"titip"`, `"admin"`, `"pay"`, `"buy"`, `"food"`, `"cash"`).
  * Requires **2 consistent confirmations** (`confirmation_count >= 2`) with the same `(keyword_normalized, transaction_type, category_id)` before becoming active in Tier 2—preventing one-off generic notes from polluting auto-categorization.

---

## 5. Minimalist UI & Plain-English UX Specifications

### 5.1 New / Edit Transaction (`Step 2` — Smart Category Strip)

1. **Auto-Selected Category + Reason Caption:**
   * When a rule matches, pre-fill `Category` automatically and show a subtle 1-line caption beneath the field:
     * Tier 1 match: `"Matched your rule"`
     * Tier 2 match: `"Learned from past entries"`
     * Tier 3 match: `"Suggested from merchant"`
2. **Top 3 Quick-Switch Candidate Chips:**
   * Display up to **3 compact candidate category chips** (`FlowRow`, `maxLines = 1`) directly below the `Category` row so the user can switch categories in **1 tap** without opening the full category picker.
3. **1-Tap `+ Add <Category>` Chip (Missing Category Cold-Start):**
   * When a **high-confidence Tier 3 Lexicon** keyword matches (e.g., `"APOTEK K-24"` → `Health`, `"SPBU PERTAMINA"` → `Fuel`, `"KAI"` → `Transport`) and the user has **no matching category** in SQLite, render a 1-tap dashed/tinted chip: **`+ Add Health`** (or `+ Add Fuel`).
   * Tapping **`+ Add <Category>`** creates the category immediately using its preset Catppuccin color and Phosphor icon and selects it for the active transaction.
4. **1-Tap Rule Promotion Banner:**
   * When the user manually changes an auto-suggested category on a transaction with a valid merchant/keyword, show a compact inline action pill: **`Always use <Category> for "<Keyword>"`**, which saves a Tier 1 `My Rule` immediately.

### 5.2 `More -> Auto-Categorize Rules` Management Screen

* **Segmented Header (`My Rules` | `Learned`):**
  * **`My Rules` Tab (Tier 1):**
    * Lists active/paused user rules inside `18.dp` white cards (`#FFFFFF`, `1.dp #DCE0E8` border) showing keyword badge (`Contains` / `Exact`), target category pill, optional condition summary (e.g., `"BCA · Over Rp 100.000"`), an `"Overrides learned rule"` subtitle when shadowing a Tier 2 rule, and an active `Switch`.
    * Primary CTA at bottom: **`+ Add Rule`** (`48.dp`, `#4F63D8`).
  * **`Learned` Tab (Tier 2 — Read-Only):**
    * Helper subtitle at top: `"Learned automatically from receipts and notes. Duplicate a rule to customize it."`
    * Each read-only row displays the learned keyword, target category pill, match counter (`"Matched 4 times"`), and two compact inline actions: **`Duplicate`** (opens `New Rule` sheet pre-filled with the keyword and category, saving to `My Rules` without altering the original learned rule) and **`Forget`** (removes and blocks re-learning).

### 5.3 Add / Edit Rule Bottom Sheet (Progressive Disclosure)

* **Core Fields (Always Visible):**
  1. `Keyword` text input (`placeholder: "e.g. Indomaret, Token listrik"`) + match mode pills (`Contains` | `Exact`).
  2. `Category` selector (`Expense` or `Income` categories).
* **Optional Conditions (`+ Add condition` Progressive Disclosure):**
  * Collapsed by default to keep the sheet minimalist; tapping **`+ Add condition`** reveals optional `Wallet` filter and `Amount range` (`Min Rp` / `Max Rp`).

---

## 6. Automated Verification (`commonTest`)

1. **Priority Hierarchy Test:** Verify `My Rules` (Tier 1) overrides `Learned Rules` (Tier 2) and `System Lexicon` (Tier 3), and deleting the Tier 1 override cleanly restores Tier 2 fallback.
2. **Duplicate & Forget Isolation Test:** Verify duplicating a `Learned Rule` creates an independent `My Rule` without mutating the source `Learned Rule`, and tapping `Forget` blocks re-learning on subsequent transactions.
3. **Anti-Pollution & Cold-Start Test:** Verify manual stop-words (`"bayar"`, `"makan"`) are ignored, manual notes require 2 consistent confirmations, OCR merchants learn after 1 confirmation via `raw_merchant`, and missing high-confidence lexicon categories surface the `+ Add <Category>` chip.
