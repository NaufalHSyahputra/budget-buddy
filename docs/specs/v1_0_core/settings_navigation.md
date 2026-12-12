# Settings & Navigation (v1)

[Docs index](../../INDEX.md) · [Core specs](../../INDEX.md#core-specs)

> **Status:** Partially superseded by [v1.4.0 Reports & Analytics](../releases/v1_4_0_reports_analytics.md), [v1.7.0 Desktop & Web Workspace](../releases/v1_7_0_desktop_web_keyboard.md), [v1.7.1 Grouped More Hub & Unified Settings](../releases/v1_7_1_grouped_more_hub.md), and [v2.0.0 Automation & AI](../releases/automation_v2_0_master_index_architecture_overview.md).

## 1. Overview & Design Principles

The **Settings & Navigation** module defines the global application shell of **BudgetBuddy**, unifying primary navigation across mobile and desktop form factors alongside global financial preferences, master-data access, and local-first SQLite data management.

* **Ergonomic 4-Tab + Quick-Entry Shell:** Centers the primary mobile navigation bar around daily workflows (**Home · Transactions · `[ + ]` · Budgets · More**), keeping quick transaction logging one tap away from any screen.
* **Unified `More` Hub:** Consolidates master-data management (**Wallets & Accounts**, **Categories**, **Pinned Templates**) and global system settings into a single structured screen so users never dig through nested sub-menus.
* **Cross-Platform Responsive Adaptation:** Seamlessly adapts from a thumb-friendly bottom navigation bar on mobile devices to a persistent left sidebar on wider desktop viewports.
* **Local-First Data Ownership:** Uses raw SQLite database backups (`.db` / `.sqlite`) and CSV exports to give users 100% offline portability without cloud accounts or external servers.
* **v1 Scope Boundary:** Excludes in-app PIN/biometric locks (relying on OS-level device security) and dedicated analytics/reporting screens in v1, leaving clean room for future expansion inside the **More** hub.

---

## 2. Primary Navigation Architecture

### 2.1 Mobile Bottom Navigation Bar

On narrow/mobile screens, the persistent bottom bar contains five slots arranged horizontally:
1. **Home:** Opens the **Dashboard / Home Overview** screen.
2. **Transactions:** Opens the full chronological **Transactions History** and search/filter screen.
3. **`[ + ]` (Center Action Button):** Prominently styled primary action button that opens the **Quick-Entry Transaction Sheet** from anywhere in the app.
4. **Budgets:** Opens the **Budgets Overview** screen (active and expired budgets).
5. **More:** Opens the unified **More & Settings Hub**.

### 2.2 Desktop Sidebar Adaptation (Tauri Desktop)

On wide desktop viewports, the navigation shell transitions into a persistent **Left Sidebar** containing:
* Primary **+ New Transaction** button pinned at the top.
* Direct navigation links for **Home**, **Transactions**, **Wallets**, **Budgets**, **Categories**, **Pinned Templates**, and **Settings**.

### 2.3 Cross-Screen Wallet Access

* Although **Wallets** resides inside the **More** hub rather than occupying a dedicated mobile bottom tab, wallet balances remain immediately accessible on the **Home** screen via the **Horizontal Wallet Strip** (with a direct link to the full **Wallets & Accounts** screen).

---

## 3. Unified `More` & Settings Screen Structure

Tapping **More** opens a single, cleanly sectioned scrollable screen organized into four functional blocks:

### 3.1 Master Data Management

Provides direct one-tap entry into the application's core configuration lists:
* **Wallets & Accounts:** Opens the **Wallets & Accounts** management screen (account groups, balance corrections, credit card limits/cycles, and display ordering).
* **Categories:** Opens the **Categories** management screen (Expense/Income tabs, custom ordering, and *Reassign & Delete* workflows).
* **Pinned Templates:** Opens the **Pinned Templates** management screen to inspect, edit, reorder, or delete saved 1-tap transaction templates.

### 3.2 Financial Cycle (Global Payday Settings)

Serves as the single source of truth for monthly payday boundaries across **Dashboard** cashflow summaries and default **Payday** budget creation:
* **Global Payday Day:** Integer selector (`1–31`, defaulting to `1`).
* **Weekend Adjustment Rule:** Selector controlling how paydays falling on Saturday or Sunday are shifted:
  1. **Exact Date (Default):** No date shift regardless of weekday.
  2. **Previous Friday:** Shifts Saturday (`-1 day`) and Sunday (`-2 days`) backward to the preceding Friday.
  3. **Next Monday:** Shifts Saturday (`+2 days`) and Sunday (`+1 day`) forward to the following Monday.

### 3.3 Appearance & Behavior Preferences

* **Theme Mode:** Selector supporting **System** (follows OS theme), **Light**, and **Dark**.
* **Default Privacy Mask:** Boolean toggle (`false` by default). When enabled, the Dashboard automatically starts with all monetary amounts masked (`Rp ••••••`) every time the app launches until the user taps the eye icon.

### 3.4 Data Management (Local-First SQLite)

* **Backup Database:** Exports a complete, consistent snapshot of the local SQLite database file (`budgetbuddy_backup_YYYYMMDD.db`) via the native OS file-save dialog.
* **Restore Database:** Allows the user to select an existing `.db` / `.sqlite` backup file, validates schema integrity before replacing local storage, and reloads the application state after explicit confirmation.
* **Export Transactions to CSV:** Exports filtered or all historical transactions into a standard `.csv` file with local timestamps, wallet names, categories, amounts, and descriptions for external spreadsheet analysis.
* **Reset All Data (Danger Zone):** Permanently wipes all user accounts, transactions, budgets, templates, and custom categories after a two-step confirmation dialog, re-initializing the database to a clean first-launch state with default presets.

### 3.5 App Information

* Displays the application name (**BudgetBuddy**), version number (`v1.0.0`), and a brief local-only storage indicator.

---

## 4. Validation & Edge Cases

* **Safe SQLite Backup & Restore:** Database backups must execute a clean SQLite checkpoint/vacuum-into snapshot so WAL (Write-Ahead Logging) journal changes are never omitted from the exported `.db` file. Before overwriting active data during a restore, the system validates that the selected file is a valid **BudgetBuddy** SQLite database.
* **Graceful Empty States:** Resetting all data immediately re-seeds the default English categories (including protected system categories `Initial Balance`, `Balance Correction`, and `Admin Fee`) and resets global payday preferences to default values (`day = 1`, `weekend_rule = exact`).
* **v1 Security Boundary:** In-app PIN or biometric authentication is intentionally omitted in v1; users rely on native device screen locks to protect local device access.
