# Desktop & Web Keyboard-First Finance Manager (v1.7.0)

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Module:** Adaptive App Shell (`WindowSizeClass`), Left-Hand Keyboard Shortcut System, Command Palette (`Ctrl/Cmd + K`), Bento Dashboard, Keyboard-First Transactions Workspace, Live Rule Builder & Structured Multi-Column Finance Views
- **Version:** 1.7.0 (Phased Execution: Phase 1 through Phase 4)
- **Depends On:** [design system](../../design_system.md) (v1.5.2/v1.5.3), [v1.5.1 Modular Dashboard Widgets](v1_5_1_modular_dashboard_widgets.md), [v1.6.0 Recurring Transactions](v1_6_0_recurring_transactions.md)\
- **Target Platforms:** Desktop (`jvmMain`) & Web (`wasmJsMain` / `jsMain`) for Expanded/Medium layouts, while preserving Mobile (`androidMain`) Compact thumb-zone ergonomics — *Do not modify or add `iosMain`*
- **Architecture:** 100% Offline Local-First SQLite (`commonMain`), Deterministic Adaptive UI, Sync-Ready UUID + `updated_at` Schema Integrity

---

## 1. Overview & Design Philosophy

**BudgetBuddy v1.7.0** transforms the Desktop (`jvmMain`) and Web (`wasmJsMain`/`jsMain`) experience from a stretched mobile layout into a **Structured, Keyboard-First Personal Finance Manager** without sacrificing the thumb-zone comfort of Android (`< 600.dp`).

### Core Design Principles

1. **Device-Appropriate Ergonomics:**
   - **Mobile (`Compact < 600.dp`):** Retains the 5-slot Floating Bottom Bar, single-column thumb-zone cards, tactile on-screen numeric keypad, and bottom sheets for on-the-go checks and quick entry.
   - **Tablet / Narrow Window (`Medium 600.dp–1023.dp`):** Collapses navigation into a compact `76.dp` Navigation Rail with 2-column content grids.
   - **Desktop & Web (`Expanded >= 1024.dp`):** Renders a structured **Finance Manager Workspace** (`maxWidth = 1440.dp` centered container) featuring a persistent `240.dp` Left Sidebar, crisp `12.dp`–`14.dp` corner radii, dense `44.dp`–`48.dp` table rows with `1.dp` hairline dividers, right-aligned `tabular-nums` IDR columns, zero on-screen numeric keypads, and decorative mascots restricted strictly to empty states.
2. **Browser-Safe, Left-Hand Friendly Keyboard Shortcuts:**
   - Designed for Indonesian everyday users who frequently operate a **mouse/trackpad with their right hand** and type with **1–2 fingers on their left hand** (rather than 10-finger touch typing).
   - Clusters single-key shortcuts on the **left side of the QWERTY keyboard** (`N`, `F`, `R`, `E`) plus universal navigation keys (`↑`, `↓`, `Enter`, `Esc`) and `Ctrl/Cmd + K`—completely avoiding browser-reserved combinations like `Ctrl+N` or `Alt+1..9` that Chrome, Edge, and Firefox block on Web (`wasmJs`).
   - Every shortcut is **discoverable in-context** via subtle keycap badges on buttons (e.g., `+ New Transaction [N]`, `Search [F]`, `Make Rule [R]`).
3. **Sync-Ready Data Discipline (Preparation for v1.8.0+):**
   - All entities continue using deterministic UUID primary keys and `updated_at` epoch timestamps so future synchronization options (e.g., Syncthing file sync, Google Drive backup sync, or Turso/libSQL) can be layered cleanly without schema rewrites.
4. **4-Phase Execution Strategy:**
   - All 4 phases belong to **v1.7.0** and are structured sequentially so an AI coding agent can implement, compile, and verify each phase cleanly without scope bloat.

---

## 2. Adaptive Breakpoints & Left-Hand Keyboard Shortcut System

### 2.1 `WindowSizeClass` Breakpoints (`commonMain`)

| Class | Viewport Width | Navigation Chrome | Modal Presentation | Layout Density |
| :--- | :--- | :--- | :--- | :--- |
| **`Compact`** | `< 600.dp` | 5-slot Floating Bottom Bar (`More` drawer retained) | Bottom Sheet (`ModalBottomSheet`) | Playful Mobile (`18.dp`–`24.dp` card radius, touch keypad enabled) |
| **`Medium`** | `600.dp – 1023.dp` | `76.dp` Left Navigation Rail | Centered Modal Dialog (`520.dp`) | 2-column responsive grid (`14.dp` radius, physical keyboard input) |
| **`Expanded`** | `>= 1024.dp` | `240.dp` Persistent Left Sidebar (all modules 1-click accessible) | Centered Modal Dialog (`520.dp`–`680.dp`) | Structured Finance Manager (`12.dp`–`14.dp` radius, dense tables, split master-detail) |

### 2.2 Global & Contextual Keyboard Shortcuts (`Medium` & `Expanded`)

*Guardrail: Single-letter shortcuts (`N`, `F`, `R`, `E`) and arrow keys (`↑`, `↓`) are automatically suppressed whenever a text input field (`OutlinedTextField` / `BasicTextField`) holds focus.*

| Key / Combo | Scope | Action | Visible UI Keycap Hint |
| :--- | :--- | :--- | :--- |
| **`Ctrl/Cmd + K`** | Global | Open **Command Palette** (instant jump to any screen, wallet, rule, or quick action) | `Jump to... [Ctrl+K]` |
| **`N`** | Global | Open **New Transaction** modal (auto-focuses physical amount input) | `+ New Transaction [N]` |
| **`F`** *(or `/`)* | Screens with search/filter | Focus the search & filter input bar immediately | `Search [F]` |
| **`R`** | `Transactions` (row selected) | Open **Live Rule Builder** pre-filled from selected transaction's merchant & category | `Make Rule [R]` |
| **`E`** | `Transactions`, `Budgets`, `Wallets`, `Recurring` | Edit the currently highlighted transaction, budget cap, wallet, or recurring series | `Edit [E]` |
| **`↑` / `↓`** | Tables & Master-Detail lists | Move active row selection up/down and update the Right Side Inspector | Keyboard row highlight |
| **`Enter`** | Modal Forms & Budget Row | Submit/save active form (or open budget cap editor on highlighted budget row) | `Save [Enter]` |
| **`Ctrl/Cmd + Enter`** | `NewTransactionDialog` | **Save & Add Another** (posts transaction, shows brief toast, clears form & re-focuses amount) | `Save & Next [Ctrl+Enter]` |
| **`Esc`** | Modal / Command Palette / Search | Close active dialog/palette, or clear active search/row selection | `Cancel [Esc]` |

---

## 3. Phased Implementation Plan (v1.7.0)

### Phase 1: Adaptive App Shell, Persistent Left Sidebar, Command Palette & Centered Modal Infrastructure

*Goal: Establish the v1.7.0 version bump, responsive shell, left-hand shortcut dispatcher, and desktop/web modal wrapper across the entire app.*

1. **Version Bump (`1.7.0`):**
   - Update `AppInfo.VERSION_NAME = "1.7.0"`, increment `AppInfo.VERSION_CODE`, Android `versionName` / `versionCode`, Desktop `packageVersion = "1.7.0"`, and Web `manifest.json` `"version": "1.7.0"`.
2. **Persistent Left Sidebar (`Expanded >= 1024.dp`) & Navigation Rail (`Medium`):**
   - Eliminates the hidden `More` menu on wide screens by organizing all destinations into 3 clear 1-click groups:
     - **Top Primary Actions:** Full-width `+ New Transaction [N]` accent button + `Jump to... [Ctrl+K]` search trigger.
     - **Workspace:** `Dashboard`, `Transactions`, `Reports`.
     - **Accounts & Plans:** `Wallets`, `Budgets`, `Recurring` *(with due/suggested badge count)*, `Savings & Investments`, `Borrow & Lend`, `Credit & PayLater`.
     - **Master Data & System:** `Auto-Categorize Rules`, `Categories`, `Pinned Templates`, `Settings`.
   - Displays active Payday Cycle indicator (`"27 Nov – 27 Dec 2026"`) and Light/Dark theme quick toggle in the sidebar footer.
3. **Global Command Palette (`Ctrl/Cmd + K`):**
   - Centered modal (`540.dp` width) with instant fuzzy filtering across:
     - Navigation destinations (`Dashboard`, `Transactions`, `Wallets`, `Budgets`, `Recurring`, `Rules`, `Categories`, `Templates`, `Reports`, `Settings`).
     - Quick Actions (`New Expense`, `New Income`, `New Transfer`, `Create Auto-Categorize Rule`, `Scan Recurring Patterns`, `Export Backup`).
     - Specific Wallets & Active Recurring Series (jumps directly to their detail view).
   - Supports `↑` / `↓` arrow navigation, `Enter` to execute, and `Esc` to dismiss.
4. **Adaptive Sheet-to-Dialog Wrapper (`AdaptiveModalContainer`):**
   - Automatically renders as `ModalBottomSheet` on `Compact` (`< 600.dp`) and as a **Centered Elevated Dialog** (`520.dp`–`640.dp` width, `14.dp` radius, `1.dp` hairline border, `Esc` dismiss support) on `Medium` and `Expanded` viewports across all forms (`NewTransaction`, `AddEditWallet`, `AddEditRecurring`, `ConfirmOccurrence`, `AddSavings`, `AddDebt`, `AddCategory`, `AddTemplate`, `AddRule`).

---

### Phase 2: Widescreen Bento Dashboard & Master-Detail Wallets / Recurring Views

*Goal: Utilize horizontal screen real estate on `Dashboard`, `Wallets`, and `Recurring` so users see broad financial health at a glance.*

1. **`HomeScreen` — Structured Bento Dashboard (`Expanded`):**
   - **Top Executive Row (3 Equal Columns):**
     1. **Safe-to-Spend & Payday Cycle Card:** Hero `tabular-nums` safe-to-spend figure, remaining days until payday, committed recurring bills footnote, and privacy eye toggle.
     2. **Cycle Cashflow Pulse Card:** Side-by-side `Income` vs. `Spending` totals, net surplus/deficit pill, and horizontal spending pace bar.
     3. **Total Net Available Card:** Combined included wallet balance + quick summary of Savings & Investments vs. Liabilities.
   - **Main Asymmetric Grid (`65%` Left Column / `35%` Right Column):**
     - **Left Column:**
       - **My Wallets Multi-Card Grid:** Displays 3–4 `TactileWalletCard` items side-by-side without horizontal scrolling; clicking any card navigates directly to `WalletDetails`.
       - **Recent Transactions Compact Table:** Structured rows showing Date, `PastelIconBubble` + Title, Category pill, Wallet badge, and right-aligned `tabular-nums` IDR amount, plus `See all -> Transactions`.
     - **Right Column:**
       - **Upcoming & Projected (Next 30 Days):** Lists upcoming recurring bills/income, credit due dates, and deposit maturities with inline 1-click **`Confirm`** and **`Skip`** buttons.
       - **Top Category Budgets & Active Savings Goals:** Compact progress rows showing utilization percentages and remaining IDR amounts.
2. **`WalletsScreen` — Master-Detail Split View (`Expanded`):**
   - **Left Pane (`42%` width):** `Available balance` & `Borrow & Lend` summary strip + grid/list of `TactileWalletCard` items with keyboard `↑` / `↓` selection and `+ Add [N]`.
   - **Right Pane (`58%` width):** Live embedded **`WalletDetails` Inspector** for the selected wallet—rendering its full `WalletCardStyle` gradient header, `Transfer` & `Adjust Balance` buttons, `This Payday Cycle` (`Money in` / `Money out`), and filterable wallet transaction ledger without full-page navigation.
3. **`RecurringScreen` — Master-Detail Split View (`Expanded`):**
   - **Left Pane (`45%` width):** Detected Pattern Suggestions banner + segmented tabs (`Bills & Subscriptions`, `Recurring Income`, `Transfers`, `Inactive`) + series list.
   - **Right Pane (`55%` width):** Selected series schedule details, execution mode badge (`1-Tap Confirm` vs. `Auto-Record`), upcoming projected dates, historical `PAID` / `SKIPPED` occurrence log, and quick `Edit [E]` / `Pause` controls.

---

### Phase 3: Keyboard-First Transactions Workspace & Live Rule Builder

*Goal: Deliver ultra-fast keyboard transaction entry, batch reconciliation, and instant auto-categorization rule creation.*

1. **`TransactionScreen` — 3-Zone Keyboard Ledger (`Expanded`):**
   - **Top Filter & Live Summary Toolbar:**
     - Search input (`Search [F]`), Payday Cycle selector, Wallet filter dropdown, Category filter dropdown, and segmented type pills (`All` | `Expenses` | `Income` | `Transfers` | `Projected`).
     - **Real-Time Filter Summary Strip:** Right-aligned summary badges showing **`Count`**, **`Total In`**, **`Total Out`**, and **`Net`** calculated live from the currently filtered rows.
   - **Center Data Table (`66%` width):**
     - Collapsible **`Projected (Next 14 Days)`** strip at the top with inline **`Confirm`** / **`Skip`** actions.
     - Crisp multi-column table (`46.dp` row height, `1.dp` hairline dividers, hover highlight):
       1. Selection checkbox (supports `Shift + Click` range select & bulk category/delete toolbar)
       2. **Date & Time** (`tabular-nums`)
       3. **Transaction / Merchant** (`PastelIconBubble`, title, and `Recurring` / `Auto-Categorized` badge)
       4. **Category** (pastel pill)
       5. **Wallet** (tinted wallet dot + name)
       6. **Amount** (right-aligned `tabular-nums` IDR)
     - Full keyboard row navigation via **`↑` / `↓`**, **`R`** to create a rule from the focused row, and **`E`** to edit.
   - **Right Side Inspector (`34%` width):**
     - Displays full details of the focused row (`↑` / `↓` or click): editable Amount, Category picker, Wallet picker, Date, Notes, **`Make Rule [R]`**, **`Duplicate`**, **`Make Recurring`**, and **`Delete`**.
     - When a **`Projected`** occurrence is selected, displays **`Confirm & Pay`** (with the v1.6.0 2-option scope selector: *This occurrence only* vs. *This & future occurrences*) and **`Skip`**.
2. **Zero-Keypad Keyboard Transaction Form (`NewTransactionDialog` on `Medium`/`Expanded`):**
   - **Hide Touch Keypad:** Automatically hides the mobile on-screen numeric keypad on `Medium` and `Expanded` viewports so the dialog stays compact (`540.dp` width) and ergonomic for physical keyboards.
   - **Deterministic `Tab` Order & Auto-Focus:**
     1. Auto-focuses the **Amount (IDR)** physical text field immediately upon opening (`N`), formatting digits live with thousand separators (`45000` → `45.000`).
     2. `Tab` → **Title / Merchant** (triggers real-time `AutoCategorizeRules` matching as the user types).
     3. `Tab` → **Category** (keyboard-searchable dropdown).
     4. `Tab` → **Wallet** (keyboard-searchable dropdown; plus Destination Wallet for `Transfer`).
     5. `Tab` → **Date & Notes**.
     6. **`Enter`** saves and closes; **`Ctrl/Cmd + Enter`** (**Save & Add Another**) posts the transaction, displays a brief confirmation banner (`"Saved Rp 45.000 · Ready for next"`), resets Amount/Title/Notes, and keeps focus in the Amount field for rapid receipt batch entry.
3. **Live Auto-Categorize Rule Builder (`AutoCategorizeRulesScreen` & `[R]` Shortcut):**
   - **1-Key Launch from Transactions (`[R]`):** Pressing `R` on a highlighted transaction opens the Rule Builder pre-populated with the normalized merchant keyword (`Contains`), transaction type, and target category.
   - **Split-Pane Live Match Preview (`680.dp` Dialog):**
     - **Left Side (Rule Configuration):** Match Type (`Contains`, `Starts With`, `Exact`), Keyword input, Target Category (`PastelIconBubble`), optional Target Wallet filter, and Active toggle.
     - **Right Side (Real-Time Historical Match Preview):** Queries local SQLite transactions live as the keyword is edited, showing matching count (`"Matches 14 past transactions"`) and a scrollable preview list of matched transactions, paired with a 1-click **`Save & Apply to 14 Past Transactions`** button.
   - **Rules Management Table (`More -> Auto-Categorize Rules`):** Displays priority order (reorderable via buttons or `Alt + ↑ / ↓`), keyword pattern, target category pill, matched transaction count, and active switch.

---

### Phase 4: Structured Finance Manager Views (`Budgets`, `Reports`, `Assets`, `Debts` & `Master Data`)

*Goal: Upgrade all remaining analytical and master-data screens into clean, multi-column desktop/web finance manager workspaces.*

1. **`BudgetsScreen` — Structured Allocation Table + Summary Side Panel (`Expanded`):**
   - **Left Allocation Table (`68%` width):** Lists all expense categories in a clean table (`Category`, `Spent`, `Budget Cap`, `Remaining`, `Daily Safe Pace`, `Utilization Bar`).
   - **Keyboard Cap Editing:** Highlight a category row with `↑` / `↓` and press **`Enter`** or **`E`** to edit its budget cap in a focused numeric popover/dialog (`Enter` saves immediately), plus a header **`Copy Previous Cycle`** action.
   - **Right Summary Panel (`32%` width):** Displays `Total Budgeted` vs. `Total Spent`, `Unbudgeted Spending`, cycle days remaining, and top over-pace warnings.
2. **`ReportsScreen` — Side-by-Side Analytics Dashboard (`Expanded`):**
   - **Top Control Strip:** Segmented view tabs (`Overview` | `Net Balance` | `Trends`), Payday Cycle selector chips, and Wallet filter.
   - **`Overview` 2-Column Layout:** Left card renders the Catppuccin pastel **Category Donut Chart**; Right card renders the full **Category Breakdown Table** (`Category`, `Transactions`, `% Share`, `Amount`) where clicking a category filters/highlights its slice.
   - **`Net Balance` & `Trends`:** Side-by-side Asset vs. Liability breakdown cards and full-width multi-cycle cashflow trend chart with hover tooltips.
3. **`SavingsScreen`, `InvestmentsScreen`, `BorrowLendScreen` & `CreditPayLaterScreen` (`Expanded`):**
   - **`Savings` & `Investments`:** Top 3-column portfolio KPI strip (`Total Savings`, `Time Deposits & Projected Interest`, `Gold / Unit Assets & Gain/Loss`) above a 2-column asset card grid and right-hand mutation/maturity history panel.
   - **`Borrow & Lend` & `Credit & PayLater`:** Side-by-side 2-column ledger (`Owed to You` on the left, `You Owe` on the right) with quick **`Record Payment [E]`** action.
4. **Master Data Management (`CategoriesScreen` & `PinnedTemplatesScreen` on `Expanded`):**
   - **`CategoriesScreen`:** 2-column split layout (**Expense Categories** on the left, **Income Categories** on the right) with `Search [F]`, `+ Add Category [N]` (arrow-key navigable icon & Catppuccin color grid), and category usage count.
   - **`PinnedTemplatesScreen`:** Multi-column template grid displaying category `PastelIconBubble`, wallet badge, preset amount, and 1-click **`Use Template`** action.

---

## 4. Automated Verification (`commonTest` & Multi-Platform Build)

1. **Adaptive Breakpoint & Shortcut Guard Tests (`commonTest`):**
   - Verify `WindowSizeClass` classification for `Compact` (`360.dp`, `412.dp`), `Medium` (`768.dp`), and `Expanded` (`1280.dp`, `1440.dp`).
   - Verify single-key shortcuts (`N`, `F`, `R`, `E`, `↑`, `↓`) fire when no text field is focused and are strictly suppressed when `isTextInputFocused == true`.
2. **Transactions Summary & Live Rule Preview Tests (`commonTest`):**
   - Verify real-time filtered summary calculations (`count`, `totalIn`, `totalOut`, `net`) match displayed table rows.
   - Verify Live Rule Builder matcher accurately counts and filters historical transactions for `Contains`, `Starts With`, and `Exact` rules and batch-updates matching transactions cleanly.
3. **Multi-Platform Compilation & Regression Suite:**
   - Verify `AppInfo.VERSION_NAME == "1.7.0"`, compile `commonMain`, `androidMain`, `jvmMain`, and `wasmJsMain`/`jsMain`, and run `./gradlew testDebugUnitTest` / `jvmTest` after each phase.
