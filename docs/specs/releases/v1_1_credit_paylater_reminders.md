# Credit & PayLater Expansion + Bill Reminders (v1.1)

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Module:** Wallets & Accounts, Home Dashboard & Notifications
- **Version:** 1.1
- **Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`)
- **Architecture:** Local-First SQLite + Cross-Platform Notification & In-App Alert Engine (`expect`/`actual`)

---

## 1. Overview & Problem Statement

Alongside traditional credit cards, Indonesian users actively manage digital credit lines such as **SPayLater, GoPayLater, and Kredivo**, each carrying distinct monthly billing cut-offs and due dates. Missing a due date results in steep late fees.

This feature expands the existing `Credit Card` account group into **Credit & PayLater** and adds automated, local-first **Bill Due Date Reminders** across Android, Desktop, and Web without relying on cloud servers.

---

## 2. Database Schema & Backward Compatibility

### 2.1 Account Group Enum Compatibility

* Preserves the underlying SQLite string value `'CREDIT_CARD'` in `accounts.account_group` for 100% backward compatibility with v1 databases and `.db` backups.
* Maps `'CREDIT_CARD'` across all UI surfaces to the display label **`Credit & PayLater`**.

### 2.2 `accounts` Table Extensions

* `reminder_enabled` (`INTEGER NOT NULL DEFAULT 1`): Enables or disables due-date alerts for this `Credit & PayLater` account.
* `reminder_days_before` (`INTEGER NOT NULL DEFAULT 3`): Primary lead-time trigger in days before `due_day` (supported options: `1`, `3`, `5`, `7` days).

---

## 3. Due Date Calculation & Notification Rules

### 3.1 Safe Next Upcoming Due Date Calculation (Short-Month Clamping)

For an account with `account_group = 'CREDIT_CARD'` and `due_day` ($1\text{–}31$):
1. Clamp `due_day` safely to the target calendar month's actual length (`min(due_day, yearMonth.lengthOfMonth())`) so `due_day = 31` never throws an exception in February (`28`/`29`) or 30-day months.
2. If the candidate due date is in the past relative to `today`, advance to the clamped `due_day` of the following calendar month.

### 3.2 Trigger Conditions & Already-Paid Cycle Guard

Notifications/alerts are triggered **only** when all conditions are met:
1. `account.account_group == 'CREDIT_CARD'`
2. `account.reminder_enabled == true`
3. `account.due_day != null`
4. `account.balance < 0` (meaning there is an active unpaid debt; if `balance >= 0`, pending reminders are automatically cancelled).
5. **Already-Paid Current Cycle Guard:** Before firing an `H-1` urgency alert, verify that no incoming `TRANSFER` (*Pay Bill*) was already recorded to this account within the last `7 days` preceding `nextDueDate` (prevents false alerts when the user already paid this month's statement early and only has new charges for next month's cycle).

* **Notification Timestamps:**
  * **Primary Lead Reminder:** `nextDueDate - reminder_days_before` at **09:00 local time** (e.g., H-3).
  * **Final Urgency Reminder (if `reminder_days_before > 1`):** `nextDueDate - 1 day` at **09:00 local time** (H-1).
* **Notification Payload & Deep Link:**
  * **Title:** `"[Account Name] Bill Due Soon"`
  * **Body:** `"Unpaid balance: Rp [abs(balance)] · Due on [DD MMM YYYY]"`
  * **Tap / Click Action:** Opens **BudgetBuddy** directly to `WalletDetailsScreen(accountId)` where the **`Pay Bill`** transfer shortcut (with optional **Admin Fee** support) is immediately accessible.

---

## 4. Platform-Specific Notification Delivery (`expect` / `actual`)

* **Android (`androidMain`):**
  * Schedules single-next-trigger exact/inexact alarms via `AlarmManager` + `NotificationCompat` (`CHANNEL_BILL_REMINDERS`), paired with a `BOOT_COMPLETED` `BroadcastReceiver` to restore schedules after device reboot.
* **Desktop (`jvmMain`):**
  * Runs a lightweight coroutine timer while the app is open or minimized to `java.awt.SystemTray`, displaying native OS desktop notifications (`TrayIcon.displayMessage`).
  * Evaluates overdue/upcoming reminders immediately on app launch if the desktop app was closed during the scheduled 09:00 window.
* **Web (`wasmJsMain` / `jsMain`):**
  * Triggers HTML5 Web `Notification` API alerts when the browser tab is open and permission is granted, and always surfaces the **Home Dashboard Alert Banner** upon page load/refresh for any bill due within `7 days`.

---

## 5. UI & UX Specifications

### 5.1 Wallets & Accounts List & Form

* **Account Group Selector (`New / Edit Wallet`):** Displays **`Credit & PayLater`** as the 5th group pill.
* **Credit & PayLater Settings Card:**
  * `Credit Limit` (IDR)
  * `Statement Day` (`1–31`) & `Due Day` (`1–31`)
  * **`Exclude from Total Balance`** toggle locked ON with badge `"Required for Credit & PayLater"`
  * **`Due Date Reminder`** toggle switch (default ON) + lead-time selector chips (`1d`, `3d`, `5d`, `7d` before due date).

### 5.2 Home Dashboard Alert Banner & Wallet Detail

* **Home Dashboard Alert Banner:** Displays an amber alert card (`warningContainer`) across Android, Desktop, and Web whenever any `Credit & PayLater` account has unpaid debt (`balance < 0`) due within `7 days`, showing account name, due countdown (`"Due in 3 days"`), unpaid amount, and a 1-tap **`Pay`** button.
* **Wallet Detail Screen:** Displays credit limit utilization bar ($\frac{|\text{balance}|}{\text{credit\_limit}}$), billing/due day summary, active reminder status badge, and primary **`Pay Bill`** CTA.
