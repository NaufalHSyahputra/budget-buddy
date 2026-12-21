# BudgetBuddy v2.1.5 — Feature Specification Document
## Core Experience & Feature Modularity

Status: approved product scope; implementation pending.  
Primary user: the BudgetBuddy owner; public distribution through GitHub is secondary.  
Target platforms: Android 14+ (primarily Android 16), Windows/Linux desktop and Web. iOS packaging is outside this release.  
Visual direction: Calm Finance + Friendly Identity. Keep the existing bear mascot, theme, components and responsive patterns.

## 1. Problem statement and goals

During the v2.1.4 review, the owner found notification permission setup difficult to locate, inconsistent feature flags, financial settings that did not restore on a new device, missing transaction entry context and inconsistent management screens.

New installations should have a small set of essential features. Optional features should work independently where possible, financial preferences should remain consistent across devices, and Safe-to-Spend should provide useful information immediately. The release does not aim to increase the overall number of features or make users record transactions more frequently.

**Principle:** Feature visibility is configurable. Financial data integrity is not.

## 2. The 27 approved GrillMe decisions

| Q | Decision |
|---|---|
| Q1 | Same Core Features across all platforms |
| Q2 | Hide disabled feature information except essential financial data |
| Q3 | Direct toggle; clicking the feature name opens information |
| Q4 | Inline notification setup |
| Q5 | Device-specific feature flags |
| Q6 | Budget-based and Available Cash |
| Q7 | Favorite wallets on Home and in the Wallet Selector |
| Q8 | Transaction entry context from Wallet, Category and Merchant |
| Q9 | Context-aware dependencies; no implicit dependency activation |
| Q10 | Suspend feature operations, preserve data |
| Q11 | Derived availability state and a simple toggle |
| Q12 | Last Write Wins (LWW) per configuration key |
| Q13 | Wallet type defaults and user override for spending eligibility |
| Q14 | Automatically identify recorded obligations |
| Q15 | Calendar month fallback |
| Q16 | Daily amount and expandable breakdown |
| Q17 | Explicit favorites with an empty state |
| Q18 | Local suspension and global business entity status |
| Q19 | Financial calculations follow synced financial settings |
| Q20 | Net remaining budget, excluding overlapping budgets |
| Q21 | Cash-constrained Budget |
| Q22 | Known commitments only, with incomplete-data warnings |
| Q23 | Recalculate financial cycles and preview changes before saving |
| Q24 | One-time recommendation based on existing data on a new device |
| Q25 | First-device initialization and explicit handling of unresolved legacy conflicts |
| Q26 | User selection > entry context > template defaults > suggestions > app defaults |
| Q27 | One release with several internal phases |

Q18 and Q19 clarify Q10 and Q15. Disabling a feature locally does not cancel global schedules, change financial rules or invalidate a correct balance. Use the calendar month fallback only when no valid payday rule is configured or selected, not whenever the payday menu is hidden.

## 3. Feature scope

### A. Feature Management (P0)

| ID | Requirement |
|---|---|
| F01 | On a fresh installation, enable only Income/Expense, Wallets, Transfers, Categories, Transaction History, Basic Home, Backup/Restore and Sync Configuration. Core features cannot be disabled; connecting to sync remains optional. Optional and advanced features start disabled. Upgrades retain the user's existing effective preferences. After syncing a new device, offer a one-time recommendation based on existing data without automatically enabling anything. |
| F02 | Centralize feature availability using the existing architecture. Use one policy for preferences, platform/build capability, dependencies, setup/permissions and local operations. A feature registry does not require a new Gradle module. |
| F03 | When a feature is disabled, hide its menus, settings, inputs, shortcuts, Home cards and nonessential historical details. Stop feature-specific local processing, jobs and reminders. Preserve records, references, sync, ledger totals and essential financial facts. Explicit global actions remain separate from local toggles. |
| F04 | In Manage Features, clicking the feature name opens information about its purpose, prerequisites, platform support and the effect of disabling it. The toggle remains directly accessible. Reuse existing components; avoid long descriptions on every row or duplicate settings. |
| F05 | Resolve dependencies for each operation. A feature can use available capabilities; block only the action that needs a missing dependency, explain why and offer a shortcut where appropriate. Never enable dependencies automatically. Financial calculations may still use shared settings and data from a locally hidden feature without exposing its management UI. |
| F06 | Derive Disabled / Setup required / Ready / Unavailable states; internal names may vary. Distinguish user intent, permission, connectivity, capability and setup. Suspend local work safely, preserve drafts/schedules, warn before disabling with active or pending work, and avoid automatic backfill when re-enabled. |

Optional features to verify during discovery: Budgets, Savings Goals, Borrow & Lend, Recurring, Investments, Merchants, Reports, Payday Cycle, Daily Safe-to-Spend, Pinned Templates, Receipt OCR, Widgets, Notification Automation, Auto-Categorize, Draft Review, Financial Intelligence/Timeline, Assistant, Voice, Local Qwen/Whisper, URI Automation, Statement Import and any other capabilities that actually exist. Do not create flags for nonexistent features. Draft Review must remain available when capture requires it and capture is enabled. After disabling capture, preserve drafts and keep them accessible through another enabled review feature or by re-enabling capture. Warn the user when drafts are pending; never force their deletion.

### B. Notification Automation (P0)

| ID | Requirement |
|---|---|
| F07 | Hide the Payment Notifications panel when local Notification Automation is disabled. Invalid routes and deep links must not bypass this restriction. |
| F08 | Inline setup explains sensitive access and review-only capture. Open Android Settings takes the user to notification listener access settings. Check access again on resume. Show permission, listener connection, selected sources, last eligible outcome and pending count as supported by the existing diagnostics. Process only selected sources after OS permission and local consent. Do not report successful setup before the listener connects. |

Keep explicit confirmation, duplicate protection, privacy masking and Android Play Protect. Never post captured transactions automatically. Disabling capture stops ingestion on that device, even if OS permission remains granted. Explain how to revoke it in Android Settings where relevant. Shared diagnostics must not store sensitive notification content.

### C. Preference Sync (P0)

| ID | Requirement |
|---|---|
| F09 | Sync payday date (for example, 28), the Previous Friday weekend rule, financial cycle rules, default currency, budget calculation preferences, Safe-to-Spend method, wallet eligibility, favorites and default transaction wallet. Preserve E2EE and the existing conflict model where possible. |
| F10 | Keep feature flags, layout/theme, permissions, biometrics, local model settings, listener status and device reminder access local. Different local UI visibility must not change financial calculations for the same snapshot. |
| F11 | Find the root cause of the payday restore issue. Pull remote settings before uploading defaults. Initialize from the first device only when remote values are confirmed absent. Ask the user to resolve indeterminate legacy conflicts. Recommend optional features once on a newly linked device; allow skipping and never auto-enable them. Preserve unknown/newer fields during mixed-version sync. |

### D. Daily Safe-to-Spend (P1, mandatory)

| ID | Requirement |
|---|---|
| F12 | Support Available Cash (independent of Budgets) and Budget-based (cash-constrained) modes. Show a compact Home card with a daily amount and expandable breakdown only when enabled. Show setup inputs only where needed. Use the synced financial cycle or the calendar month if no cycle has been configured. Preview the period affected by a payday change; applying it must not edit historical transactions. |
| F13 | Spending eligibility is independent of favorite and include-in-total status. Derive defaults from existing wallet types and allow overrides only for valid liquid wallets. Exclude archived wallets, noncash assets, credit limits, investments and receivables. Do not automatically include emergency or earmarked funds. Sync eligibility. |
| F14 | Available Cash equals eligible balance minus known unpaid commitments in the period. Include confirmed recurring bills, installments, credit card amounts due and scheduled debt payments where supported by recorded data. Deduplicate schedules, invoices and ledger records. Count only the amount remaining after partial payments, and never count paid items again. Do not guess due amounts or include future income or pending drafts. Clamp a negative daily estimate to zero, show the deficit and disclose incomplete data. |

Budget-based mode uses the net remaining amount for a valid, non-overlapping budget scope and period. Overspending in a category affects the net amount. Cap the allowance by Available Cash. If required data is missing, report the limitation rather than showing a misleading estimate. The technical specification defines the calculation rules.

### E. Favorite Wallets (P1, mandatory)

| ID | Requirement |
|---|---|
| F15 | Add an explicit favorite toggle to existing wallet management. Sync it globally, retain it when a wallet is archived, and hide the wallet from active favorites while archived. |
| F16 | Home My Wallets displays only valid favorites, regardless of include-in-total status. Provide an empty state with one Manage Wallets action. The Wallet Selector lists favorites first, then other valid wallets using the existing sort order. Favoriting a wallet does not change its balance, default wallet, eligibility or totals. |

### F. Effortless Transaction Entry (P1, mandatory)

| ID | Requirement |
|---|---|
| F17 | Add from Wallet, Category or Merchant Detail opens the same shared form with entry context. Validate ID, archive status, transaction type and feature capability. Users can edit prefilled values; context must not carry over to later transactions. Explicit user selection > context > template defaults > suggestions > defaults. Make field replacements from an explicitly chosen template visible and editable; never overwrite silently. When editing unrelated fields, preserve existing hidden metadata. |

### G. Management UI (P1/P2, mandatory)

| ID | Requirement |
|---|---|
| F18 | Follow New Category for New Merchant, Category List for Merchant List, and Category Detail for Merchant Detail. Show filtered transaction history and Add Transaction on the detail screen. Remove Hide Amounts from the list if it displays no amounts; use global masking where amounts are relevant. If the action remains necessary, use an icon with an accessible label. Preserve merchant aliases, history and existing functionality. |
| F19 | Reports & Analysis has a Back button consistent with the navigation stack, including entry from Manage and a fallback for direct navigation. |
| F20 | Pinned Templates has one primary Add action in the empty state and one in the populated state. A filtered-empty state offers a relevant action; a read-only state has no Add action. Reuse existing patterns without redesigning unrelated screens. |

## 4. Traceability to the owner's concerns

| Concern | F |
|---|---|
| 1 Android notification access | F08 |
| 2 hidden Payment Notifications | F03/F07 |
| 3 payday sync | F09/F10/F11 |
| 4 minimal default | F01 |
| 5 feature info | F04 |
| 6 hide feature surfaces preserve data | F02/F03/F05/F06 |
| 7 independent daily allowance | F12/F13/F14 |
| 8 favorite wallets | F15/F16 |
| 9 wallet prefill | F17 |
| 10 category prefill | F17 |
| 11 New Merchant form | F18 |
| 12 Merchant Detail | F18 |
| 13 Merchant List | F18 |
| 14 redundant Hide Amounts | F18 |
| 15 Reports Back | F19 |
| 16 pinned Add duplication | F20 |

## 5. Non-functional requirements and scope limits

Preserve exact ledger values, E2EE, backup/restore, existing architecture, privacy masking, immediate OCR review, widgets and existing capabilities. Prioritize Android 14+ (primarily Android 16), Windows/Linux and Web.

Do not add dependencies, change schema/protocol, create build flavors or change package ID/signing unless the need is established and the owner approves material changes. Leave the larger v2.2 roadmap unchanged. Gamification, bank APIs, new AI models, a new Home builder, investment features, a historical payday configuration engine and iOS packaging are outside this release. Compare performance and APK size against an equivalent baseline; claim improvements only when measured.

## 6. Development phases and owner acceptance

Phase 0: discovery. Phase 1: F01–F06. Phase 2: F07–F11. Phase 3: F12–F14. Phase 4: F15–F17. Phase 5: F18–F20. Phase 6: integration, tests and packaging. Phase 7: implementation freeze and reporting.

All items are mandatory. Priority determines their implementation order, not whether they can be omitted. The owner carries out manual acceptance on Android, Windows and Linux once after the freeze. Report the actual status of Web staging, hosted CI, Turso and signing verification. Emulator results do not establish those outcomes.
