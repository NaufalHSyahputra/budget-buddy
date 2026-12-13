# Transactions

[Docs index](../../INDEX.md) · [Core specs](../../INDEX.md#core-specs)

> **Status:** Extended by [v1.1 Transfer Admin Fee](../releases/v1_1_transfer_admin_fee.md), [v1.2 Receipt OCR Parsing](../releases/v1_2_receipt_ocr_parsing.md), [v1.3 Smart Categorization](../releases/v1_3_smart_categorization.md), [v1.7.3 Smart Receipt & Transfer Auto-Match](../releases/v1_7_3_account_details_smart_receipt.md), and [v2.0.0 Automation Inbox](../releases/feature_spec_v2_0_staging_inbox_deterministic_rule_engine.md).

## 1. Overview & Design Principles

The **Transactions** feature is the core data-entry and record-keeping module of **BudgetBuddy**. Tailored to Indonesian daily payment habits—such as frequent QRIS micropayments, multi-wallet ecosystems, and inter-wallet top-up fees—it prioritizes sub-5-second entry speed and offline reliability over complex double-entry accounting.

* **Flat Ledger Model:** Every financial movement is recorded as a single, straightforward entry under one of three standard types: **Expense**, **Income**, or **Transfer**.
* **Whole-Rupiah Currency:** All monetary values are handled strictly as whole Indonesian Rupiah (IDR) numbers without decimal places.
* **UTC Storage with Local Presentation:** All timestamps are stored universally in **UTC** while being entered, grouped, and displayed in the user's local device time zone.
* **Chronological-First Feed:** The primary view is a reverse-chronological list of transactions ordered by transaction date and time. Any calendar view acts strictly as a visual date filter rather than a running-balance calculation engine.
* **Local-First Reliability:** All transaction creation, editing, deletion, and filtering happen instantaneously on the local device with zero network dependency.

---

## 2. Transaction Data Structure

Each transaction entry consists of strictly defined required inputs, a single optional text field, and automatic system metadata—without a separate *Payee* entity.

### 2.1 Required Attributes

* **Transaction Type:** Defines how the entry affects wallet balances (**Expense**, **Income**, or **Transfer**).
* **Amount:** The monetary value in whole Rupiah, which must be greater than zero.
* **Wallet / Account:** A single source wallet for **Expense** and **Income**; requires both a **Source Wallet** and a **Destination Wallet** for **Transfer**.
* **Category:** Mandatory for **Expense** and **Income** to drive monthly budget tracking and spending reports; left empty for **Transfer**.
* **Transaction Date & Time:** The exact date and time the transaction occurred (defaulting to the current local date and time), stored in **UTC** to preserve accurate intra-day chronological ordering.

### 2.2 Optional Attributes

* **Description:** A free-text note used to record merchant names, purchased items, or personal context. This single field replaces a dedicated *Payee* master list to avoid friction on informal Indonesian daily spending (such as parking, street food, or shared meals), supported by autocomplete suggestions from past descriptions.

### 2.3 System Metadata (Automatic)

* **Transaction ID:** A unique, chronologically sortable identifier generated automatically upon creation.
* **System Timestamps:** Automatic **Created At** and **Last Updated At** timestamps stored in **UTC** to maintain deterministic sorting for same-timestamp entries and track record modifications.

---

## 3. Core Capabilities & Business Rules

### 3.1 Transaction Types

* **Expense:** Deducts the entered amount from a single selected wallet. Requires a spending category and does not use a destination wallet.
* **Income:** Adds the entered amount to a single selected wallet. Requires an income category and does not use a destination wallet.
* **Transfer:** Moves the entered amount from a **Source Wallet** to a **Destination Wallet**. Both wallets must be different, and no spending or income category is attached to the transfer itself.

### 3.2 Optional Transfer Admin Fee Shortcut

* When recording a **Transfer**, users are presented with an optional **Include Admin Fee** checkbox.
* **Unchecked or Zero Fee:** The system records a single **Transfer** transaction moving the principal amount between the two wallets.
* **Checked with a Positive Fee:** The system atomically creates **two separate, independent transactions** in a single action:
  1. A **Transfer** transaction for the principal amount from the Source Wallet to the Destination Wallet.
  2. An **Expense** transaction for the admin fee deducted from the Source Wallet, assigned to an admin fee category (with an automatic default description if left blank).
* Once saved, both transactions appear individually in the transaction history and can be edited or deleted separately without affecting one another.

### 3.3 Context-Aware Wallet Memory

* To reduce repetitive taps across multiple banks and e-wallets, the entry form automatically pre-selects the most relevant wallet:
  1. When a user selects a **Category**, the form defaults to the wallet most recently used for that specific category.
  2. If the selected category has no prior history—or before a category is chosen—the form defaults to the wallet most recently used across the app.

### 3.4 1-Tap Transaction Templates

* Users can save frequent, repetitive transactions (such as daily commuter fares, office parking, or routine meals) as pinned **Transaction Templates**.
* A template stores the transaction type, wallet(s), category, optional description, and an optional preset amount.
* **Fixed-Amount Templates:** Tapping a template with a saved amount can either pre-fill the form or log the transaction immediately in one tap.
* **Variable-Amount Templates:** Tapping a template without a saved amount pre-fills all wallets, categories, and descriptions, leaving only the amount to be typed in.

### 3.5 UTC Storage & Local Time Zone Handling

* **Universal UTC Normalization:** Every transaction timestamp and system metadata timestamp is converted to **UTC** prior to local persistence, ensuring chronological order remains intact even when traveling across time zones.
* **Local Entry & Display:** Users always view and pick dates and times in their current local time zone.
* **Accurate Local Day Boundaries:** Daily transaction grouping, monthly budget calculations, and calendar date filters translate local start-of-day (`00:00:00`) and end-of-day (`23:59:59`) boundaries into UTC ranges so early-morning local transactions never shift onto the previous calendar day.

---

## 4. User Experience & Input Flow

### 4.1 Quick-Entry Form

* **Mode Switcher:** A segmented toggle at the top of the entry sheet allows instant switching between **Expense**, **Income**, and **Transfer** (defaulting to **Expense**).
* **Pinned Template Strip:** A horizontal scrollable bar near the top displays saved templates for rapid autofill.
* **Contextual Fields:**
  * **Expense & Income:** Displays the amount readout, wallet selector, category picker, local date and time selector (defaulting to now), and the optional description field with history-based autocomplete.
  * **Transfer:** Displays the amount readout, **From Wallet** selector, **To Wallet** selector (with a one-tap swap button), local date and time selector, optional description field, and the collapsible **Include Admin Fee** option.

### 4.2 IDR-Native Calculator Numpad

* **Live Thousand Formatting:** Automatically formats digits with dot thousand separators as the user types (for example, entering `25000` displays as `25.000`).
* **Rapid Rupiah Keys:** Provides standard digits `0–9`, a dedicated `000` shortcut key for fast Rupiah entry, and a backspace key.
* **Inline Receipt Calculation:** Includes basic arithmetic operators (`+`, `−`, `×`, `÷`) inside the numpad so users can add up multiple receipt items directly in the amount field before saving. Calculated results are rounded to the nearest whole Rupiah.

### 4.3 Transaction History & Filtering

* **Daily Grouped List:** Displays transactions grouped under sticky local date headers (such as *Today*, *Yesterday*, or specific calendar dates) alongside daily inflow and outflow summaries.
* **Search & Filters:** Users can filter the transaction list by date range (including selecting a specific day from a calendar view), wallet, category, transaction type, or keyword search within transaction descriptions.

---

## 5. Validation & Edge Cases

* **Positive Amounts Only:** Zero and negative amounts are blocked both during calculator evaluation and upon saving.
* **Self-Transfer Prevention:** The Destination Wallet picker prevents selecting the same wallet currently chosen as the Source Wallet.
* **Blank Admin Fee Handling:** If the user checks **Include Admin Fee** on a transfer but leaves the fee field empty or at zero, the system ignores the fee and saves only the primary transfer.
* **Wallet Deletion Protection:** Wallets that already have recorded transactions cannot be permanently deleted to preserve historical accuracy; users must archive or hide them instead.
