# BudgetBuddy v2.1.3 — Effortless Money Management

**Document:** Feature and implementation specification  
**Status:** Proposed scope for owner approval and repository discovery  
**Baseline:** Released, owner-accepted v2.1.2, including the 11 UI/UX corrections from manual testing  
**Release:** v2.1.3; build number to be verified from repository history (22 only if 21 is the latest published build)  
**Primary platform:** Android 14+; Android 16 is the primary device target  
**Secondary platforms:** Windows, Linux and Web where supported by the current project  
**iOS:** Preserve shared-code compatibility where practical; no iOS packaging or manual acceptance requirement.

## 1. Product intent

Less recording, more awareness. Reduce the effort of recording money movements without reducing ledger accuracy, user control, privacy, or the simplicity and packaging gains of v2.1.2.

The owner identified seven problems: too many input steps, forgotten transactions, backlog, repetitive manual input, delayed benefits, visual boredom and fatigue; digital payments make assisted recording particularly valuable. Notification Automation has not yet been meaningfully used by the owner. Its existing capabilities therefore must be investigated, not assumed broken.

Mobile is for capture and review; desktop/Web are for planning and analysis as well as normal recording. This is a personal-first app, not a growth or engagement product. Prefer existing capabilities over additional modules.

## 2. Baseline and scope boundary

Before implementing, establish that the v2.1.2 corrections are included and accepted by the owner: consistent Manage icons; compact mobile Filters, Wallets and Customize actions; consistent manual/OCR Merchant/Payee; nonduplicated creation actions in budgets, recurring and rules; Installments label; responsive full-width report periods; icon-only Actions on Rules; Home Layout outside Payday settings; Review defaults near the top of Manage Features with preview before applying.

If any prerequisite is missing, report it and stop for owner direction. Do not silently fix v2.1.2 issues on the v2.1.3 branch. The agent reported schema 17 and build 21 for the v2.1.2 candidate; verify the actual release, schema, sync protocol, tests and platform configuration from the checkout. No claim of current repository state is implied.

Out of scope:
- Automatic saving of captured notifications, including trusted sources. Every capture requires explicit review and confirmation.
- New banking APIs, scraping banking apps, new SMS/email pipelines, reading credentials or OTPs, cloud notification parsing, mandatory LLM inference.
- New AI models, native libraries, parallel transaction engines or repositories, whole-app redesign, broad performance refactors, new feature modules unrelated to recording.
- Gamification currencies, streak penalties, engagement tracking services, mandatory daily check-ins.
- Supporting every Indonesian bank or payment application, new iOS packaging, Android legacy compatibility work.
- Unapproved schema, sync protocol, signing, target/min SDK or dependency changes. Preserve existing behavior and support boundaries; report a demonstrated need before seeking approval.

## 3. Requirements index

P0 = integrity/core release gate; P1 = important release scope; P2 = optional, not a release gate. Mandatory means the capability must meet the criteria; existing behavior can satisfy it without a code change. Conditional work requires an evidence-backed gap and owner approval at the indicated phase.

| ID | Requirement | Priority | Commitment | Phase |
|---|---|---|---|---|
| F01 | Quick Transaction Experience | P0 | Mandatory | 1 |
| F02 | Recent & Frequent Transactions | P1 | Conditional | 1 |
| F03 | Automatic Capture Audit & Improvements | P0 | Mandatory | 0/2 |
| F04 | Simplified Automation Setup | P0 | Mandatory | 2 |
| F05 | Smart Transaction Review | P0 | Mandatory | 2 |
| F06 | Cross-source Duplicate Detection | P0 | Mandatory | 2 |
| F07 | Transfer & Credit Card Awareness | P0 | Mandatory | 2 |
| F08 | Instant Financial Feedback | P1 | Mandatory | 3 |
| F09 | Mobile Home Experience Refinement | P1 | Mandatory | 3 |
| F10 | Widget Quick Capture Improvements | P1 | Mandatory | 3 |
| F11 | Welcome Back & Catch-up | P1 | Mandatory | 4 |
| F12 | Daily Financial Check-in | P2 | Optional, approval only | 4 |
| F13 | Gentle Mascot Engagement | P2 | Optional, approval only | 4 |

## 4. Functional detail

### F01 — Quick Transaction Experience

Adapt the existing transaction form, rather than adding a third form. Manual, OCR and any draft-derived review must use the same appropriate transaction state, validation and persistence path; their input sources may differ. A compact initial state foregrounds amount, type, wallet and category (or destination for transfers); date defaults to the user's current local date. Show recent valid wallet/category choices; retain explicit user choices over suggestions. Merchant/Payee (where applicable), date editing, notes, attachments and all currently supported details remain reachable via progressive disclosure. OCR prefill remains visible and editable; never discard OCR data or skip its existing review. Detailed editing and existing transaction types remain supported.

Acceptance:
- Amount focused when appropriate on mobile, accessible keyboard; no forced keyboard or focus that obstructs existing receipt and desktop flows.
- Last-used wallet/category cannot reference an archived/deleted/invalid selection; use a valid fallback or prompt. Do not silently pick an incorrect wallet, currency, or category. Preserve current validation for transfers, multi-currency and other supported types.
- Manual and OCR expose the same relevant fields, including optional Merchant/Payee. Transfer does not require expense category if current model does not require it.
- Save uses existing business rules, exactly once even under double tap/cancellation/retry; back, edit, cancel and errors preserve appropriate state and never create unsolicited records.
- Target: simple expense with valid defaults in at most three primary actions beyond typing amount, from visible capture entry point to save. About five seconds is an owner UX target, not a verified benchmark.
- Fewer visible controls, not fewer accessible capabilities; no new required configuration.

### F02 — Recent & Frequent Transactions (conditional)

First evaluate Pinned Templates, existing category suggestions and merchant rules. Only extend them if F01 cannot efficiently handle frequent entries. Derive local shortcuts from deterministic recency/frequency, reuse existing data and query patterns. No LLM, telemetry or template engine. Show a small set (proposal: up to three on compact mobile), no empty placeholder section; honor feature flags and privacy masking. Opening a shortcut prefills a reviewable form, never writes directly. Do not reuse archived wallets, deleted entities, stale dates, attachments or external reference IDs. Keep explicit pinned/user choices authoritative. Verify predictable ordering, empty/sparse history, invalidated entities, editable prefill and no unintended saves. Owner approves any new visible Home surface.

### F03 — Automatic Capture Audit & Improvements

Investigate current Android notification automation on the supported OS baseline first. Goal: capture eligible financial events locally as reviewable drafts while the UI is closed, subject to platform permission, OS delivery and listener availability. No promise to capture historical or all future notifications.

Owner's actual payment sources:

| Source | Priority | Discovery requirement |
|---|---|---|
| Livin' by Mandiri | P0 | Confirm current support and sanitized incoming/outgoing examples |
| myBCA | P0 | Same; distinguish account/card sources if observable |
| GoPay | P0 | Same; distinguish payment and top-up |
| ShopeePay | P0 | Same; distinguish payment and refund |
| wondr by BNI | P0 | Confirm actual notification support |
| blu by BCA Digital | P0 | Confirm actual notification support |
| Credit card | P0 | Resolve issuer and actual transmitting app; not itself a package identifier |
| Shopee | P1 | Distinguish order status from completed payment; duplicate with payment app |

All are investigation targets, not promises of parser coverage. Record per-source state: existing verified fixture / existing unverified / unsupported / unavailable evidence / owner-validated. Do not guess package IDs, wording, locale, payment direction, account IDs or bank semantics. Use actual existing source mappings and owner-provided redacted examples; synthetic fixtures prove logic only, not real source compatibility. Ask for minimal sanitized examples when required; never request full notification history, OTP, account/card number, credentials or production access.

Classify success, incoming payment, refund and candidate transfer through existing supported record types. Failed, pending, OTP, promo, bill availability, shipment-only and irrelevant events cannot create final ledger entries. Unknown financial candidates may be shown as incomplete drafts only if clearly eligible and safely reviewable; unrelated text is discarded. Amount, direction, source, date, currency and wallet must be validated before confirmation; never infer certainty from absent fields.

Opt-in; process only allowlisted applications and necessary fields. No raw notification text in logs, analytics, crash reports, exported docs, fixtures or external AI. Minimize local persistence per existing retention/privacy policy; document any unavoidable stored evidence. Maintain permission-denied/revoked, disconnected listener and disabled-source behavior; do not poll or start new always-on services. Do not automatically grant access, prompt repeatedly, or change Android permissions without demonstrated need and approval.

Acceptance: synthetic success/failure/pending/refund/unknown/localized currency examples, notification update/redelivery, disabled source, revoked permission and cold/no UI state follow documented current architecture. Capture creates drafts only; unsupported sources safely abstain. Actual delivery/coverage remains pending owner tests on physical Android; source gaps explicitly listed and owner-approved if deferred.

### F04 — Simplified Automation Setup

Reuse existing permissions, source controls and mappings. Explain capture-before-review and local processing in concise language. Optional setup flow: grant permission via existing platform screen, select specific sources, optionally suggest or select existing wallet mappings. Never automatically enable permission or sources after upgrade; preserve explicit existing settings. Do not imply supported parsing without evidence; show relevant unsupported/needs sample states without clutter.

Source-to-wallet is a suggestion, not a guarantee: apps may represent several wallets/cards; only trust existing verified mapping context. Ambiguous or stale mappings require a choice at review. Existing custom rules remain reachable through advanced settings; no new configuration unless necessary.

Acceptance: permission denied/revoked, empty wallet list, multiple wallets, archived mapping, source disabled, explicit opt-out and existing upgraded preferences all remain usable. Setup is discoverable without interrupting ordinary startup and has a clear disable path. No auto-record switch or mode is introduced.

### F05 — Smart Transaction Review

Reuse existing draft storage/flows. Show a compact Home pending-review entry only when eligible actionable drafts exist; no persistent empty card or new primary navigation. Keep existing draft access, including shared receipts/OCR, regardless of a hidden optional review feature if necessary to finish pending work. Show source, amount/currency, direction/type, proposed wallet/category, date and uncertainty as needed. Respect masking both Home and review. Actions: edit, confirm, dismiss; existing detailed review available. Confirmation revalidates state and candidate duplicates immediately before saving. Dismiss removes/hides pending item per existing safe lifecycle (not a ledger delete); avoid reappearing after redelivery according to existing dedupe identity.

Acceptance: no unsaved draft changes balances/reports; double confirm or retry saves at most once; cancellation/restart/reload does not lose pending drafts or create partial records. Edit/dismiss does not delete a posted transaction. Review counts accurate within existing visibility/sync boundaries. No bulk auto-confirm; if existing batch action retained, explicit reviewed selection, per-item validation and clear results required. No new batch feature required. Desktop/Web only show available drafts under existing storage/sync model; do not introduce cross-device draft sync.

### F06 — Cross-source Duplicate Detection

Use existing identity, references, normalization and transaction lookup. Distinguish exact replay of the same event from a possible economic duplicate. Replays must not duplicate drafts or final entries. Compare reliable reference where available and normalized source, amount, currency, direction, wallet, merchant, time window, payment context; matching amount/time alone is insufficient for irreversible merging. Candidate matches can be surfaced for explicit resolution (existing record / distinct payment / defer). Preserve legitimate separate equal-value payments. Recheck against existing ledger and pending drafts at confirmation, including sync/parallel changes and manual/OCR entries. Never delete/merge posted records automatically or suppress a legitimate transaction based only on a heuristic. Keep dedupe evidence local and privacy-safe.

Acceptance: replay/update, two identical same-day payments, notification vs notification (marketplace plus wallet), OCR vs notification, manual vs notification, cross-source pending drafts, reversed/refunded transaction and concurrent confirmation fixture tests. Preserve existing exact ledger values and independent transaction identities. For mixed-device races use existing guarantees; report residual limits rather than claiming global exactly-once semantics.

### F07 — Transfer & Credit Card Awareness

Map candidates to supported existing accounting semantics, not new financial models. Own-wallet transfer and top-up must not inflate income/expense totals; destination/source required where current model requires them. External payments with missing ownership context must remain editable/uncertain, not forced into transfer. Credit-card purchases use current expense/liability model; settlement must not double count purchase expenses. Refund follows current reconciliation/reversal model and is not silently ordinary income. Fees follow existing behavior and must not be lost; do not create inferred fees. If necessary account/card identity or original payment cannot be established, require review; abstain or defer unsupported scenarios. Never infer ownership from merchant names or create new wallets automatically.

Acceptance: exact-balance and income/spending fixtures for transfer, top-up, purchase, settlement, fee if supported, refund, failed payment, ambiguous direction and both sides of a transfer observed; assert no double accounting, no silent balance adjustments and current reporting/budget semantics. Any missing model capability is documented and owner-gated, not invented.

### F08 — Instant Financial Feedback

After successful save, provide concise feedback using the existing reactive state and masking behavior: one or two relevant facts (today's recorded spending, updated wallet balance, related budget remainder) rather than a new dialog, AI analysis or report. Only show values supported by the current model and current selected wallet/currency context. No configured budget -> no fake budget or onboarding CTA; transfer/refund/credit-card feedback follows applicable semantics. No stale values presented as freshly calculated, no blocking Home or expensive inference, no motivational judgment. Preserve accessibility announcements and existing error/undo behavior; do not add an unsafe undo mechanism.

Acceptance: saved/failed/cancelled/double submit, no budget, masking, transfer, multi-currency and delayed reactive update all yield appropriate truthful feedback. Financial totals agree with repository fixtures; no full intelligence recomputation on save.

### F09 — Mobile Home Experience Refinement

Adapt current Home layout, not a redesign. Prioritize current financial context, quick manual/OCR capture, actionable pending reviews and recent transactions. Respect user-configured card order, visibility and feature flags; do not reset preferences. Only change defaults for new/unset choices where approved. No new permanent statistics card if existing components answer the question; reuse safe-to-spend if already configured, never imply unrecorded activity is zero. Preserve daily OCR access and existing navigation. Desktop/Web adapt only where shared UI would regress or owner-approved improvement is needed.

Acceptance: empty/populated data, hidden optional features, configured layouts, pending/no pending, masked values, compact width and enlarged fonts, keyboard/desktop, offline and initial/loading state. No layout clipping; no duplicated CTA; no new Home startup work for hidden features. Retain v2.1.2 lazy AI behavior.

### F10 — Widget Quick Capture Improvements

Audit existing Android widget actions. Reuse supported deep link/routing and widget infrastructure for direct manual expense/income and scan receipt when supported. A shortcut opens the appropriate input/review screen; never saves without user action or opens behind a lock/privacy boundary. No duplicated widget or new background scheduler. Respect masked widget data, feature flags, permission state, cold/warm launch, stale/disabled routes and navigation back. No receipt scan initialization until invoked.

Acceptance: route/unit fixtures for valid/invalid paths and feature gating, no accidental save; physical widget launch/lock/privacy behavior verified by owner. If a requested shortcut is already implemented, retain and document it.

### F11 — Welcome Back & Catch-up

Make returning after a gap easy without requiring historical backfill. Use existing evidence of pending activity or inactivity only if available; do not infer no spending or missing records from lack of entries. Offer continuing today, reviewing existing pending drafts, adding past transactions and existing reconciliation where supported. No forced modal, no persistent guilt card, no automatic balance adjustment or fabricated transactions. Reconciliation requires explicit review and correct accounting classification, not hidden income/expense. If completeness is unknown, state that reports reflect recorded data; do not invent a completeness score or schema.

Acceptance: empty history, gap, pending drafts, no evidence of a gap, dismissed prompt, masked values and archived wallet. Continue today does not alter history, date ranges, totals or drafts. Reuse current reconciliation only; if unavailable, direct to existing manual workflow and report limitation. No new background reminders/storage without approval.

### F12 — Daily Financial Check-in (optional)

Only after core phases and explicit owner approval. Lightweight review using existing visible drafts and recorded transactions. No requirement to create a transaction, no assumption of a no-spend day, no streak reset. Reminder off by default, opt-in, user-selected timing only if existing scheduler safely supports it. No persistent checklist/history database required. Verify dismissal, disabled flag, masking and no repeated notifications. Defer if it adds bloat or requires new infrastructure.

### F13 — Gentle Mascot Engagement (optional)

Only after owner approval: reuse existing mascot/illustrations and neutral positive copy where it helps review completion or return. No new art pack/native animation engine, no rewards for spending or number of records, no shame, no persistent clutter. Reuse current preference/layout mechanism if required; disable or defer if no clean integration. Verify accessibility and no startup/APK regression.

## 5. Platform / feature behavior

| Capability | Android | Windows/Linux/Web |
|---|---|---|
| Quick input, feedback | Core; existing shared flow | Shared where supported |
| Recent/frequent | On when implemented and relevant; no new flag by default | Same |
| Capture notification | Off until explicit opt-in, preserve existing choices | Android capture not applicable |
| Review | Show only available pending work | Existing local/synced draft model only |
| Home | Main focus, preserve customization | Preserve power tools; avoid unnecessary redesign |
| Widget | Existing Android widget | Not applicable |
| Daily check-in/reminder, mascot | Optional, off by default if newly introduced | Optional only if approved |

Do not create flags for correctness (validation/dedup/accounting). Do not change existing feature defaults, sync preferences, stored data, or platform capabilities unless specifically required by an approved requirement. Turning off capture stops new captures; it does not destroy existing drafts or transactions. Existing pending work must remain reachable.

## 6. Technical constraints and learning

- Inspect actual module, Compose state, dependency injection, SQLDelight queries and repository conventions. Prefer small cohesive changes. Share business logic where current KMP design supports it; platform adapters for notification/widget behavior. No speculative class names, architectural rewrite, extra inheritance/DI framework or duplicate state/persistence.
- Immutable UI state and unidirectional flow where consistent with existing design; lifecycle-aware coroutine/Flow collection, cancellation-safe idempotent writes, no blocking main thread. Respect existing platform constraints, error reporting and i18n resources.
- Keep schema/sync protocol compatible with baseline; use deterministic synthetic fixtures and verify upgrade/restore where existing tools allow. Do not touch production Turso or signing keys. No secrets/raw notification content in commits or logs.
- Maintain v2.1.2 APK native stripping/ABI/alignment and lazy Qwen/Whisper initialization; no new dependencies unless owner-approved with measured necessity. Startup before/after matched methodology; no claim of improvement without comparable evidence.
- Learning walkthrough per changed area: actual path/symbol, before/after state flow, Kotlin concept, rationale and trade-off, focused exercise. Explain to an engineer familiar with PHP, Go, JS but new to Kotlin. Connect StateFlow/Compose to reactive UI; sealed models to explicit state/Go tagged domain types; platform boundaries to interfaces/adapters; SQLDelight to typed SQL/repository; coroutines to cancellation/lifecycle (not a claim of equivalence to goroutines). Keep learning docs separate from production code and avoid filler comments.

## 7. Delivery phases and gates

| Phase | Work | Exit |
|---|---|---|
| 0 | Read instructions, confirm baseline, audit F01–F13, capture evidence, parser capability matrix, baseline tests/build/performance as available | Report only; owner approves exact plan before production edits |
| 1 | F01, F02 if approved | Focused tests, evidence, no form duplication |
| 2 | F03–F07 | Financial integrity and privacy/permission tests; unsupported sources reported |
| 3 | F08–F10 | UX/state/route tests, matched performance and artifact checks as available |
| 4 | F11; evaluate F12/F13 | Optional items need explicit owner approval; defer by default |
| 5 | Version metadata, technical regression, release docs, artifact handoff | Implementation freeze pending owner manual acceptance |

After Phase 0, work through approved phases; report each phase and stop at blockers or a scope-changing decision. No destructive or speculative fixes, no commit/push/tag/release without owner authorization. Use small reviewable diffs.

## 8. Verification and owner acceptance

Technical verification (coding agent): actual repository test commands, changed behavior fixtures, common/platform compilation as available, migration and sync compatibility checks, deterministic ledger assertions, packaging/alignment/hash verification, matched baseline measurements, CI configuration check and candidate CI status if available and authorized. Synthetic fixtures only. Report commands, exit codes, executed/skipped/failed counts separately, environment and limitations. Failure is a failure; do not reduce test coverage/silence warnings or call unavailable checks passed.

Owner-only final manual review: Android physical ARM64 (primary Android 16; Android 14+ support), Windows, Linux; Web optional/staging if owner wants. No AI impersonation of a user, emulator/UI run presented as owner testing, or further final manual testing by agent. Automated regression is allowed during implementation; final handoff is read-only unless owner requests changes. Native desktop/manual platform coverage and production signing/upgrade, actual mixed-version hosted Turso, accessibility/device timing and hosted CI status must be honestly recorded; do not grant agent production credentials or execute against personal ledger. Owner decides release after reviewing remaining gates; data-loss/duplicate/incorrect-accounting blockers not silently waived.

Owner checks:
- [ ] Back up data; verify signed upgrade using safe copy/appropriate release artifact and existing settings.
- [ ] Quick entry, manual/OCR Merchant/Payee, income/expense/transfers, error/cancel and repeated confirmation.
- [ ] Enable selected apps; exercise real payment notifications using normal activity (no purchase required just for testing). Record redacted source coverage, missed/incorrect captures, review/edit/dismiss, permission revocation and disabled source.
- [ ] Top-ups, own-wallet transfer, credit purchase and settlement/refund when applicable; compare actual recorded balances, avoid duplicated Shopee/payment and OCR/manual.
- [ ] Daily feedback, Home customization and privacy, pending/no pending, widgets, welcome-back.
- [ ] Windows/Linux existing daily workflows, offline/load, safe sync with test data and upgraded version where applicable.
- [ ] Review startup, size and responsiveness on own device; compare like-for-like baseline.
- [ ] Seven-day personal experiment if convenient: note friction, missed/false captures, duplicates, review time, real usefulness; no external telemetry.
- [ ] Owner explicit release acceptance and final release metadata/CI review.

Targets (aspirations, not promises): simple entry ~5 s; correct prefilled draft review ~1–3 s; ordinary daily review <1 min; majority of supported-source eligible notifications captured in observed sample, report numerator/denominator, false positives/misses separately; zero duplicates in verified fixtures; no material startup or APK regression and unchanged financial correctness. Make measurements comparable; use owner-defined tolerance if materiality is disputed. Baseline v2.1.2 report cited unsigned universal ~99.17 MB and ARM64 ~58.91 MB, not current signed artifact sizes. Do not compare unlike ABIs/signing/build settings.

## 9. Definition of done

- Mandatory requirements pass or are explicitly identified as unsupported/deferred by owner without compromising financial integrity; conditional and optional work documented as implemented or deferred.
- All applicable regression checks have evidence; release blockers unresolved => hold publication.
- No new dependency/schema/sync/signing changes without explicit approval, and no loss, silent duplicate or misclassification in verified cases.
- Version/build verified against actual prior tag; release notes describe actual verified changes only.
- Implementation report traces F01–F13, files, tests, metrics, remaining limitations and learning notes. Candidate artifacts/commands/hashes and manual checklist supplied.
- Final status: IMPLEMENTATION_FREEZE — PENDING_OWNER_ACCEPTANCE until owner explicitly accepts release.

## 10. Decisions and assumptions

The specification is derived from the owner's two personal audits and prior discussion, not a fresh code audit. Source coverage, current version/build, parser quality, actual notification formats, existing reconciliation/draft sync capabilities and measured improvements remain unverified. F12/F13 are deferred by default; no auto-record. The previous 11 UI fixes remain a v2.1.2 prerequisite, not a hidden v2.1.3 scope. Owner may approve smaller conditional scope after discovery.
