# Feature Specification — BudgetBuddy v2.1.6

Smart Card & Seamless Capture | Approved scope

## 1. Context and goals

The owner's personal audit found that Mandiri e-money/e-toll, Flazz, TapCash and BRIZZI are used daily for public transport, tolls, parking and purchases at merchants and minimarkets. None of these transactions were previously recorded. The owner prefers batch review and wants both persistent card binding and manual wallet selection.

BudgetBuddy remains a personal finance app with a simple core and optional power tools. Retain the Calm Finance + Friendly Identity visual direction. Avoid additional primary navigation items or settings that users do not need.

The intended workflow is scan, review, confirm and reconcile, without filling out a separate form for every valid transaction. After seven days, aim for ratings of at least 4/5 for scan ease, batch review, reduction in manual entry, usefulness and willingness to continue using the feature, and 5/5 for balance accuracy. Aim to record at least 80% of valid transactions that were successfully read without an individual form. Do not claim coverage of transactions the scanner cannot read.

## 2. Approved decisions (source of truth)

| ID | Choice | Decision |
|---|---|---|
| Q1 | C | Current balance by default; historical import when evidence is sufficient |
| Q2 | A | One-to-one active card–wallet binding |
| Q3 | A | Uncategorized after confirmation when the category is unknown |
| Q4 | B | Explicit balance adjustment through review |
| Q5 | B | Select a source wallet or classify external funding explicitly |
| Q6 | C | Combined batch confirmation by default; per-card confirmation also available |
| Q7 | C | Wallet Detail, Wallet List and an optional Home shortcut |
| Q8 | B | Capabilities may vary by card; disclose support status at release |
| Q9 | B | Synchronize binding across devices |
| Q10 | C | Stable pseudonymous fingerprint and masked display |
| Q11 | C | Native NFC adapter and shared capture pipeline |
| Q12 | C | Synchronize normalized pending reviews |
| Q13 | B | Partial import with history gap awareness |
| Q14 | C | Confidence-based deduplication |
| Q15 | C | Suggest the scan date for missing dates; require explicit confirmation |
| Q16 | C | Balance adjustment or expense/income based on the confirmed cause |
| Q17 | C | Explicit restore/re-import; do not automatically present records as new |
| Q18 | B | Independent card scan recovery |
| Q19 | C | Offline-first idempotent import; hold ambiguous cases when consistency cannot be guaranteed |
| Q20 | C | Reconcile at the snapshot time and show the current ledger projection |
| Q21 | C | Initialize with awareness of the existing ledger |
| Q22 | C | One logical transaction with multiple evidence sources |
| Q23 | C | Contextual cross-platform review without enabling Draft Inbox |
| Q24 | C | Passive recommendation and optional scheduled reminder |
| Q25 | C | Minimal evidence retention |
| Q26 | C | Minimal safe migration with compatibility assessment |
| Q27 | C | Measured performance budget and lazy initialization |
| Q28 | C | Targeted, incremental refactoring to support learning |
| Q29 | C | Complete all agent phases, then conduct final owner acceptance |

## 3. Feature requirements

F01–F24 are in scope. Mark unproven capabilities as unavailable or partial. Do not substitute mock data in production. See the acceptance criteria for verification requirements.

### A. NFC infrastructure

| ID | Requirement | Behavior and constraints |
|---|---|---|
| F01 | Card Feasibility & Compatibility | Investigate all four providers and card generations available through legitimate access. Record provenance and licenses. Distinguish documentation, fixtures, emulator tests and physical tests. |
| F02 | Native Android NFC Reader | Scan in the foreground at the user's request. Handle NFC disabled/unavailable, settings guidance, waiting, reading, timeout and tag loss. Support cancellation and stop when the app enters the background. No background scanning. |
| F03 | Capability-Based Card Adapters | Use evidence-based provider detection and isolated adapters. Track identity, balance, history, type, time, counter/reference and merchant capabilities by generation. Do not identify an unknown card from its UID alone. |
| F04 | NFC Feature Modularity | Default off and device-specific, using the existing Manage Features screen. Explain what the feature does and its limits. Hide scan UI/settings and stop operations when disabled. Preserve existing financial records. |

### B. Smart wallet management

| ID | Requirement | Behavior and constraints |
|---|---|---|
| F05 | Card-to-Wallet Binding | At first scan, offer linking an existing wallet, explicitly creating a new one or scanning without linking. Allow manual wallet selection for import. Enforce a global one-to-one binding. Unlink or rebind without deleting ledger entries. Do not resolve binding conflicts silently. |
| F06 | Privacy-Preserving Card Identity | Use a stable fingerprint across devices within the sync scope and a masked display. If stability is unproven, do not auto-bind or automatically deduplicate. Never store full raw identifiers or sensitive logs. |
| F07 | Wallet Initialization | For a new wallet, default to current balance with a recorded cutoff; allow historical import if the opening balance can be reconstructed. For existing wallets, match history and preserve the opening balance. The user approves ledger and opening balance changes. |
| F08 | Card Balance Snapshot | Show ledger balance separately from the last scanned balance, with scan time, quality and reconciliation status. Failed scans do not erase valid results. New wallets default to inclusion in total balance and exclusion from Safe-to-Spend, with a user override. Preserve existing wallet settings. |

### C. Seamless transaction capture

| ID | Requirement | Behavior and constraints |
|---|---|---|
| F09 | Single Card Scan | Wallet Detail opens the scanner with wallet context. If the scanned card does not match, ask the user to confirm or select a wallet. Do not import into the wrong wallet. |
| F10 | Batch Card Scan | From Wallet List, scan cards one at a time with retry, skip and done actions. Retain successful reads independently. Repeated tag callbacks do not create duplicate batch entries. Report partial balance and history results separately. |
| F11 | Normalized Transaction Candidates | Preserve amount, currency, direction/type, date precision, provider evidence and uncertainty. Do not guess merchant, time, category or transaction type. |
| F12 | Batch Review & Confirmation | Default to combined review grouped by card; also support per-card review. Allow selection, deselection and bulk category/date editing. Use Uncategorized for unknown categories; review ambiguous or unknown types. Show projected effects and require explicit confirmation with idempotent retry. |
| F13 | Pending Review & History Gap Awareness | Persist pending review across interrupted sessions and synchronize normalized data. Deduplicate rescan results. Distinguish known and possible history gaps. Import reliable transactions without hiding balance differences. |

### D. Financial integrity

| ID | Requirement | Behavior and constraints |
|---|---|---|
| F14 | Confidence-Based Deduplication | Distinguish confirmed duplicate, possible duplicate, confirmed new and insufficient evidence. Use stable issuer references when proven. Equal amounts and times are insufficient evidence. Match against the existing ledger and capture candidates. |
| F15 | Offline-First Idempotent Import | Allow offline confirmation when identity and convergence are proven. Hold ambiguous cases before finalizing if duplicate risk cannot be resolved. Retries and repeated sync must not add ledger entries. |
| F16 | Multi-Source Transaction Evidence | Link matching NFC, notification, OCR and manual evidence to one logical transaction. Do not overwrite existing evidence blindly or merge ambiguous transactions automatically. Reuse relevant capture components. |
| F17 | Top-up & Transfer Matching | A top-up from an owned wallet is a transfer. Match an existing transfer or select the source wallet. For unknown funding sources, require explicit external-funding classification or leave unresolved. Record known fees separately. Do not automatically classify refunds as income. |
| F18 | Time-Aware Reconciliation | Compare the ledger at the snapshot time, including relevant projected imports, and show the current projection separately. Flag ambiguous ordering, missing dates or partial history. |
| F19 | Explicit Adjustment & Re-import | Leave unexplained differences unresolved, record an adjustment, or record expense/income when the cause is known. Maintain the ledger audit trail and preserve provenance on edits. Deleted/rejected records must not automatically reappear as new. Restore or re-import explicitly after checking for duplicates again. |

### E. Synchronization, security and privacy

| ID | Requirement | Behavior and constraints |
|---|---|---|
| F20 | Cross-Device Smart Card State | Synchronize binding, fingerprint, necessary snapshots, pending candidates, evidence, import decisions, wallet settings and confirmed ledger consistently. Keep active sessions, hardware state and preferences local. |
| F21 | Contextual Cross-Platform Review | Windows, Linux and Web cannot scan physical cards but can review from Wallet Detail when review is allowed. Do not automatically enable Draft Inbox or NFC. Hide the relevant UI when the user explicitly disables processing/review. Preserve data. |
| F22 | Minimal Retention & Safe Migration | Keep raw responses in memory temporarily and retain only minimal local diagnostics. Follow the existing E2EE scheme. Make the smallest justified migration and assess mixed-version safety. Refuse unsafe operations when compatibility cannot be maintained. |

### F. Usability, performance and learning

| ID | Requirement | Behavior and constraints |
|---|---|---|
| F23 | Contextual Smart Card Experience | Provide Wallet Detail/List shortcuts, an optional Home shortcut, freshness status, existing auto-categorization rules when available, bulk edits, dismissible passive suggestions and opt-in scheduled reminders. No new top-level menu, streaks or guilt-based messages. |
| F24 | Performance, Maintainability & Learning | Use native APIs, no new models/frameworks, a measured baseline, automated fixtures, targeted reuse/refactoring, a KMP walkthrough and an owner compatibility test harness. |

## 4. User flows

**First scan:** Enable the feature, follow NFC setup guidance, tap the card, and inspect the capability result. Select link, create, manual selection or inspect-only. Preview initialization or review, then confirm explicitly. Inspect-only does not create a wallet or ledger entries or write a balance.

**Daily use:** Open Wallet List and batch scan. Group results by card and success, partial or error status. Review all cards together by default or review per card. Select eligible transactions, preview ledger deltas and unresolved differences, confirm, then reconcile. Retry or skip errors without losing other results. Pending results remain available after closing the app.

**Review:** Show skipped duplicates, missing dates (the scan date is only a suggestion), suggested categories or Uncategorized, unknown types, history gaps, top-up options, and amounts/identity masked according to privacy mode. Refresh and ask for confirmation again if the review is stale, invalid or conflicting. Never adjust the balance silently.

**Feature disabled:** Core wallets, ledger, reports and data remain available. Disabling the scanner removes scanning, shortcuts, reminders and NFC settings. Unsupported hardware does not automatically prevent allowed contextual review. During discovery, map review availability to existing flags without enabling other flags.

## 5. Out of scope

Card top-up or writing, cloning or emulation, debit/credit EMV, brute force or secret extraction, scraping mobile banking, iOS NFC, desktop hardware readers, support for all cards, background NFC, automatic posting, new LLMs, a full capture rewrite, a scan journal, an NFC-specific dashboard, a full wallet redesign and new infrastructure.

## 6. Release and learning

Implement F01–F24 in phases 0–7, followed by owner acceptance. Target Android 14+ (primarily Android 16) and contextual review on Windows, Linux and Web. Ledger accuracy takes priority over the number of supported cards. The acceptance criteria define the performance targets and seven-day evaluation. The KMP specification covers learning modules L01–L12.

Release only from the owner-accepted v2.1.5 baseline. Determine version metadata, schema and actual compatibility during discovery.
