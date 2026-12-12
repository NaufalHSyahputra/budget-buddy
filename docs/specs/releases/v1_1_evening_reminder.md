# Smart Daily Evening Reminder (v1.1)

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Module:** More / Settings & Cross-Platform Notifications
- **Version:** 1.1
- **Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`)
- **Architecture:** Local-First SQLite (`app_settings`) + Cross-Platform Scheduler (`expect`/`actual`)

---

## 1. Overview & Problem Statement

Because **BudgetBuddy** is 100% offline and manual-entry-first (no automated bank scraping), the #1 habit-retention risk for Indonesian users is forgetting to log daily QRIS payments, street food, or cash expenses at the end of the day.

The **Smart Daily Evening Reminder** sends a gentle, customizable local nudge in the evening across Android, Desktop, and Web—while intelligently skipping the alert if the user has already logged at least one transaction that day.

---

## 2. Database Schema Extensions

### 2.1 `app_settings` Table Updates

* `daily_reminder_enabled` (`INTEGER NOT NULL DEFAULT 1`): Master toggle for the daily evening reminder.
* `daily_reminder_hour` (`INTEGER NOT NULL DEFAULT 20`): Reminder hour in 24-hour local time (`0–23`, defaults to `20` / 8:00 PM).
* `daily_reminder_minute` (`INTEGER NOT NULL DEFAULT 30`): Reminder minute (`0–59`, defaults to `30` / 8:30 PM).
* `daily_reminder_skip_if_logged` (`INTEGER NOT NULL DEFAULT 1`): Smart suppression flag (`1` = automatically skip today's notification if a non-system transaction was logged today).

---

## 3. Smart Scheduling & Suppression Rules

### 3.1 Single-Next-Trigger Calculation

When scheduling or rescheduling the daily reminder:
1. If `daily_reminder_enabled == false`, cancel all scheduled daily reminder alarms/timers.
2. Check whether `daily_reminder_skip_if_logged == true` AND the user has recorded $\ge 1$ non-system transaction (`is_system = 0`) whose `transaction_at` falls on `today` (local calendar date):
   * **If YES (already logged today):** Schedule the next trigger for **tomorrow** at `daily_reminder_hour:daily_reminder_minute`.
   * **If NO (nothing logged today):** Schedule the trigger for **today** at `daily_reminder_hour:daily_reminder_minute` (or **tomorrow** if today's reminder time has already passed).

### 3.2 Lifecycle & Event Hooks

The scheduler re-evaluates and updates the pending trigger whenever:
* The user finishes **Onboarding** (`Finish Setup`).
* The user creates, edits, or deletes any transaction.
* The user toggles `daily_reminder_enabled`, changes `Reminder Time`, or toggles `daily_reminder_skip_if_logged` in **More / Settings**.
* The device reboots (Android `BOOT_COMPLETED`) or the app starts/resumes.

### 3.3 Notification Payload & Deep Link

* **Title:** `"BudgetBuddy"`
* **Body:** `"Sudah catat transaksi & QRIS hari ini? Tap to log in 5 seconds."`
* **Tap / Click Action:** Opens **BudgetBuddy** directly into the **Add Transaction** bottom sheet (`Expense` tab active, amount input ready).

---

## 4. Platform-Specific Delivery (`expect` / `actual`)

* **Android (`androidMain`):**
  * Uses `AlarmManager` single-next-trigger scheduling + `NotificationCompat` (`CHANNEL_DAILY_REMINDERS`) + `BOOT_COMPLETED` receiver.
  * Requests `POST_NOTIFICATIONS` runtime permission on Android 13+ (API 33+) when enabled; if denied, displays a non-blocking inline helper banner in `More -> Settings` with an **`Open System Settings`** button.
* **Desktop (`jvmMain`):**
  * Schedules a background coroutine timer while the desktop window or `SystemTray` icon is active, firing a native OS desktop notification at `daily_reminder_hour:daily_reminder_minute`.
* **Web (`wasmJsMain` / `jsMain`):**
  * Uses the browser `Notification` API (`Notification.requestPermission()`) when the tab is open at the scheduled time, and displays a dismissible **Evening Logging Nudge Banner** on the Home Dashboard if the user opens the web app after `daily_reminder_hour:daily_reminder_minute` with `0` transactions logged today.

---

## 5. UI Specifications (`More -> Settings`)

### 5.1 "Reminders & Notifications" Settings Card

Placed inside **More / Settings** between `Appearance & Privacy` and `Data Management`:
1. **Daily Evening Reminder** (`Switch`, default ON): Master toggle with subtitle `"Gentle evening nudge to log daily spending"`.
2. **Reminder Time** (Tappable row, enabled when master toggle is ON): Displays formatted time (`"20:30"`) and opens a Material 3 `TimePickerDialog` to update `daily_reminder_hour` and `daily_reminder_minute`.
3. **Skip if Already Logged Today** (`Switch`, default ON, enabled when master toggle is ON): Subtitle `"Don't notify if you've already recorded a transaction today"`.
