# Home Screen Widgets, Tray Quick Menu & App Shortcuts (v1.2)

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Module:** Quick Entry Launchers, Desktop System Tray, Web PWA Shortcuts & Deep Link Routing
- **Version:** 1.2
- **Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`)
- **Architecture:** Local-First (`Jetpack Glance` on Android + `java.awt.SystemTray` & Keyboard Shortcuts on Desktop + `PWA Manifest Shortcuts` & URL Query Routing on Web)

---

## 1. Overview & Problem Statement

Logging everyday cash outflows (coffee, parking, QRIS meals, e-wallet top-ups) requires minimal friction; every extra click or tap between unlocking a device and typing the IDR amount increases the chance a transaction is forgotten.

The **Home Screen Widgets, Tray Quick Menu & App Shortcuts** module brings 1-tap / 1-click entry points directly onto **Android**, **Desktop**, and **Web**, allowing immediate launch into **New Expense**, **New Income**, **New Transfer**, **Scan / Paste Receipt (OCR)**, or **Pinned Transaction Templates** while strictly honoring the active **Catppuccin Latte/Mocha** theme and **Default Privacy Mask** setting.

---

## 2. Platform Launcher Surfaces

### 2.1 Android Home Screen Widgets (`androidMain` — Jetpack Glance)

Implemented via `androidx.glance:glance-appwidget` with two resizeable widget layouts styled in Catppuccin Latte (`#EFF1F5` / `#FFFFFF`) and Mocha (`#1E1E2E` / `#313244`):

1. **Small Widget (`2×2` — Quick Action Grid):**
   * `16.dp` corner radius container with `2×2` semantic action tiles (`14.dp` radius, `8.dp` gap):
     * **Expense** (`#D20F39` Crimson / `#F38BA8` Dark) → `budgetbuddy://transaction/new?type=expense`
     * **Income** (`#40A02B` Emerald / `#A6E3A1` Dark) → `budgetbuddy://transaction/new?type=income`
     * **Transfer** (`#1E66F5` Sapphire / `#89B4FA` Dark) → `budgetbuddy://transaction/new?type=transfer`
     * **Scan** (`#4F63D8` Indigo / `#B4BEFE` Dark) → `budgetbuddy://transaction/scan`
2. **Medium Widget (`4×2` — Quick Actions + Pinned Templates):**
   * **Header Strip:** BudgetBuddy mascot + `"BudgetBuddy"` title on left; compact `"Scan"` pill button on right.
   * **Primary Action Row:** 3 equal-width rounded pills (`+ Expense`, `+ Income`, `⇄ Transfer`).
   * **Pinned Templates Row (Bottom Strip):** Displays up to **3 top-ordered pinned templates** (`ORDER BY sort_order ASC LIMIT 3`), showing template icon dot, truncated name, and `tabular-nums` IDR amount (masked as `"Rp •••••"` when `privacy_mask_default == true`).
3. **Android Launcher App Icon Shortcuts (`res/xml/shortcuts.xml`):**
   * Long-pressing the **BudgetBuddy** launcher icon exposes **New Expense**, **New Income**, **New Transfer**, and **Scan Receipt**.

### 2.2 Desktop System Tray Quick Menu & Keyboard Shortcuts (`jvmMain`)

1. **System Tray Menu (`java.awt.SystemTray`):**
   * Displays the **BudgetBuddy** mascot icon in the OS system tray / menu bar with instant menu items:
     * `New Expense (Ctrl+1)`
     * `New Income (Ctrl+2)`
     * `New Transfer (Ctrl+3)`
     * `Paste Receipt from Clipboard (Ctrl+V)`
     * Separator + Top **3 Pinned Templates** (dynamically updated on template changes, respecting `privacy_mask_default`)
     * `Open BudgetBuddy` / `Quit`
   * Selecting any quick action brings the main Compose window to the foreground (`toFront()`) and opens the target transaction sheet immediately.
2. **In-App Desktop Keyboard Shortcuts:**
   * `Ctrl+N` / `Alt+1`: Open **New Expense**
   * `Alt+2`: Open **New Income**
   * `Alt+3`: Open **New Transfer**
   * `Ctrl+V`: Parse clipboard receipt image via OCR

### 2.3 Web PWA App Shortcuts & URL Deep Links (`wasmJsMain` / `jsMain`)

1. **Web App Manifest Shortcuts (`manifest.json`):**
   * Defines `shortcuts` array for installed Progressive Web Apps (right-click dock/taskbar icon on Chrome/Edge):
     * **New Expense** (`/?route=transaction/new&type=expense`)
     * **New Income** (`/?route=transaction/new&type=income`)
     * **New Transfer** (`/?route=transaction/new&type=transfer`)
     * **Scan Receipt** (`/?route=transaction/scan`)
2. **URL Query Parameter Routing & Keyboard Shortcuts:**
   * Supports both URI deep links (`budgetbuddy://...`) and browser query parameters (`?action=new&type=expense`, `?action=template&id={id}`) on initial page load, plus `Alt+1/2/3` and `Ctrl+V` clipboard receipt paste.

---

## 3. Unified Deep Link & Route Contract (`commonMain`)

| Route Intent | Target Screen & Pre-Selected State |
| :--- | :--- |
| `transaction/new?type=expense` | Opens **Add Transaction (Step 1)** with `Expense` tab active and numeric input ready. |
| `transaction/new?type=income` | Opens **Add Transaction (Step 1)** with `Income` tab active. |
| `transaction/new?type=transfer` | Opens **Add Transaction (Step 1)** with `Transfer` tab active (`From Wallet` & `To Wallet` auto-defaulted). |
| `transaction/template/{templateId}` | Jumps directly to **Add Transaction (Step 2)** pre-filled with template type, amount, wallets, admin fee, category, and note. |
| `transaction/scan` | Opens **Add Transaction** and immediately triggers the platform Receipt Image Picker. |
| `templates` | Navigates to **More -> Transaction Templates** manager. |

### 3.1 Lifecycle & Edge-Case Guards

* **Onboarding Guard:** If `onboarding_completed == false`, incoming deep link routes are queued in memory and executed automatically immediately after the user finishes Step 3 of Onboarding.
* **Warm-Start Sheet Replacement:** If the app is already open with an active modal bottom sheet, receiving a quick-action route dismisses the existing modal cleanly before presenting the requested transaction sheet—preventing stacked modals.
* **Deleted Template Guard:** If a user triggers a pinned template shortcut whose ID was deleted before the launcher refreshed, fall back gracefully to `transaction/new?type=expense` with a subtle snackbar: `"Template no longer exists"`.

---

## 4. Event-Driven Snapshot Sync (`commonMain`)

```kotlin
data class WidgetTemplateItem(
    val id: String,
    val name: String,
    val type: TransactionType, // EXPENSE, INCOME, TRANSFER
    val amount: Long,
    val iconKey: String,
    val colorHex: String
)

data class WidgetSnapshot(
    val themeMode: ThemeMode, // LIGHT, DARK, SYSTEM
    val privacyMaskEnabled: Boolean,
    val pinnedTemplates: List<WidgetTemplateItem> // Max 3 items
)

interface QuickLauncherSyncService {
    suspend fun pushSnapshot(snapshot: WidgetSnapshot)
}
```

* **`androidMain` Implementation:** Serializes `WidgetSnapshot` to SharedPreferences/DataStore and calls `GlanceAppWidget.updateAll(context)` for both `SmallQuickActionWidget` and `MediumQuickActionWidget`.
* **`jvmMain` Implementation:** Rebuilds the `java.awt.PopupMenu` items on the `TrayIcon` dynamically whenever `pushSnapshot` is invoked.
* **`wasmJsMain` / `jsMain` Implementation:** Updates document theme attributes and cached shortcut metadata in `localStorage`.
* **Event-Driven Triggers (Zero Background Polling):** Called strictly on app startup, onboarding completion, `transaction_templates` mutations, `theme_mode` / `privacy_mask_default` changes, and SQLite backup restores.
