# BudgetBuddy v2.1.4 — Financial Awareness & Daily Experience

**Visual direction:** Calm Finance + Friendly Identity  
**Purpose:** Record less. Understand more. Feel in control.  
**Status:** Owner-selected product direction; implementation plan and visual composition require approval.  
**Baseline:** Verify the actual owner-accepted v2.1.3 revision before development. Do not assume release/tag/acceptance merely from candidate reports.  
**Version:** 2.1.4; proposed build 23 only if 22 is the latest relevant build.  
**Platforms:** Android 14+ (Android 16 primary), Windows, Linux, existing Web. Preserve shared iOS compatibility where practical; no iOS packaging or new legacy Android support.

## 1. Product evidence and goals

Owner experience scores for v2.1.3: manual recording 4/5; Automatic Transaction Capture 2/5; feedback 3/5; visual/Home experience 3/5; willingness to continue 3/5 (mean 3.0/5). These are owner-reported scores, not controlled benchmarks.

The owner reported missing notification captures and limited experience with the feature. Root cause is unknown. Wallet balance feedback is not valuable enough and per-save feedback is unwanted; daily spending, remaining budget and outlook until payday matter more. Home is perceived as monotonous, crowded and insufficiently relevant, with weak mascot identity and visualization. Recording still feels like a burden.

Goals:
- Preserve the already comfortable manual/OCR workflow. Reduce avoidable work through reliable assisted capture, not new capture channels.
- Make Home useful without a trip to Reports. Display recorded data, not assumed complete activity.
- Improve visual hierarchy, warmth and readability while reducing persistent content and configuration.
- Keep accounting correctness, review-only capture, local-first privacy and v2.1.2 packaging/lazy initialization gains.
- Develop maintainable Kotlin Multiplatform code and document what the owner can learn from it.

The v2.1.3 implementation report recorded schema 17, build 22, unchanged sync/dependencies, 99,216,167-byte unsigned universal APK, 845 default successful executions plus 2 opt-in and 19 emulator instrumentation executions. These are historical report values, not a verified current baseline. Actual source coverage was unverified; refunds were excluded from automatic capture, cross-device global deduplication was not guaranteed, legacy widget intents and session-local return dismissal were known concerns. Do not reopen unrelated work or represent these limitations as solved.

## 2. Scope index and traceability

| ID | Feature | Priority | Commitment | Phase |
|---|---|---|---|---|
| F01 | Automatic Capture Reliability & Diagnostics | P0 | Mandatory, evidence-led fixes | 1 |
| F02 | Financial Awareness Home | P0 | Mandatory | 2 |
| F03 | Payday-centric Financial Overview | P0 | Mandatory | 2 |
| F04 | Contextual Financial Feedback | P1 | Mandatory | 3 |
| F05 | Calm Finance Visual Refinement | P1 | Mandatory | 2 |
| F06 | Friendly Mascot Identity | P1 | Limited implementation | 3 |
| F07 | Useful Financial Visualizations | P1 | Mandatory | 2 |
| F08 | Adaptive Home Information Architecture | P1 | Mandatory | 2 |

Mandatory means the behavior must be accounted for and verified. Existing satisfactory behavior is retained without pointless changes. F02/F03/F05/F07/F08 are one cohesive Home deliverable, not five frameworks. F06 is intentionally small.

Out of scope: a new transaction form/engine, auto-post, new SMS/email or bank API/scraping, comprehensive parser rewrite, cloud parsing or LLM inference for routine capture, full app redesign, new chart/animation library or mascot artwork pack, gamification/streak/virtual pet, Daily Check-in, unrelated finance features, production data migration or sync expansion, legacy Android support and iOS packaging. No new dependency, permission, database/schema, sync protocol, SDK, signing or background scheduler changes without explicit evidence and approval.

## 3. F01 — Automatic Capture Reliability & Diagnostics

### Functional requirements

Investigate capture failures stage by stage: OS delivery, notification access, listener connectivity/lifecycle, allowlist, classification, parsing, wallet mapping, draft persistence and visibility. Missing draft does not establish which stage failed. Inspect existing implementation and instrumentation before adding anything. No assumption that a provider sends a suitable notification for every transaction.

| Owner source | Discovery expectation |
|---|---|
| Livin' by Mandiri | Inspect actual package/parser/fixture evidence |
| myBCA | Same; distinguish accounts/card where supported |
| GoPay | Payment vs top-up |
| ShopeePay | Payment vs top-up/refund |
| wondr by BNI | Confirm actual sender/format |
| blu by BCA Digital | Confirm actual sender/format |
| Credit card | Ask owner for actual issuer/sending app if needed |
| Shopee | Completed payment vs order-only event; possible payment-source duplicate |

Record source state: code-supported / fixture-tested / owner-verified / unknown / unsupported. Multiple states may apply; synthetic fixtures are not actual provider verification. Request only minimal redacted examples needed to reproduce a gap; never require full notification history, OTP, credentials, complete account/card numbers or real financial ledger. Do not invent package identifiers, sample formats, references or transaction direction.

Expose compact diagnostic status inside existing automation settings, not Home or a new main navigation item. Reuse existing permission/source controls. Where available, show access enabled/disabled, listener connected/disconnected/unknown, source selected, session or existing safe event/draft status, and broad rejection reason (no relevant event observed, unsupported/ambiguous format, permission/source disabled, candidate awaiting review). Distinguish last observed state from live state; no false claim of no notifications or permanent monitoring. Counters/timestamps only when meaningful and already obtainable or through minimal bounded device-local metadata; explain reset/window. If durable diagnostics require new persistence, seek approval. Default to no raw body storage, no new telemetry, no export of personal notification text or account data. Respect masking and opt-out. Never collect unrelated apps or OTPs to debug; do not expand scope of access.

Keep existing capture opt-in, per-source selection, wallet mapping suggestions and explicit individual confirmation. Legacy trusted settings must not bypass review; preserve existing user data/settings. No draft changes confirmed ledger totals until saved through canonical validation/write path. Preserve replay/local dedup/confirmation recheck, uncertain transfer/top-up/card settlement rules and refund abstention unless an approved existing accounting model safely supports a change. Unknown/incomplete candidates require correction or abstention; failed/pending/OTP/promo/bill/order-shipping do not post. Do not create a global cross-device deduplication guarantee that current sync cannot enforce.

### Acceptance criteria
- F01-A: Permission denied/revoked, listener unavailable/disconnected, disabled source, no observed event, recognized draft and safely ignored/unknown event have honest distinguishable states as supported by source. Diagnostic UI does not require enabling capture.
- F01-B: A reproduced gap has red/green fixture or other actual code evidence. If no gap can be reproduced, document limits, request owner evidence, do not change parser speculatively.
- F01-C: Capture remains explicitly opted in; restart, retries and legacy trust cannot post without confirmation. Draft count and wallet/budget/report totals remain correct; preserve equal-value distinct transactions, exact replay protection and possible-duplicate review.
- F01-D: Diagnostic metadata contains no unnecessary sensitive contents; disabled source/permission does not continue capture; no always-on new service/poll/analytics.
- F01-E: Real physical-device provider delivery/coverage remains owner acceptance. Record eligible observed events, captured, correctly parsed, missed, incorrect/irrelevant, duplicate and review time by source. No claims of 100% coverage. Deferred unverified sources require owner acknowledgment, not fabricated passes.

## 4. F02 — Financial Awareness Home

### Functional requirements

Mobile Home should answer: What is my current financial context? How long until payday? What have I recorded today/this cycle? How is my budget? Is there anything actionable to review? How do I record quickly?

Use one compact Home composition. Preserve current navigation and one-tap receipt scan; existing Add/manual/transfer/draft/widget routes remain valid. Avoid adding three permanent shortcuts if existing navigation already makes them redundant: owner decides in visual approval. Prioritize actionable pending review when present, then core awareness; preserve custom widget order/visibility and accessible ways to recover existing pending drafts. No empty review card or setup CTA on Home when not useful. Use current components and reusable state, avoid nested cards. Do not duplicate entire Reports or all desktop tools on mobile.

### Reference layout (illustrative; owner approves before implementation)

```text
┌────────────────────────────────────┐
│ Date / concise greeting    Bear ⚙  │
│ ┌────────────────────────────────┐ │
│ │ Available balance       [eye]  │ │
│ │ Rp 4.250.000                   │ │
│ │ Until payday | Safe-to-spend   │ │
│ │ 8 days       | Rp 185.000      │ │
│ │ [cycle progress]               │ │
│ └────────────────────────────────┘ │
│ [Fast recording / Scan shortcuts]  │
│ [3 transactions to review →]      │ only if actionable
│ Spending              Week / Cycle │
│ Today Rp 85.000 | Period total     │
│ [compact recorded spending bars]   │
│ Budgets                   See all  │ only if configured
│ Food & Drinks     Rp 350.000 left  │
│ [progress]                         │
│ Recent transactions       See all  │
│ [compact list]                     │
│ Home  Transactions  + Wallets Manage│
└────────────────────────────────────┘
```

All values above are fictional mock data, not hardcoded implementation or formulas. Hero balance label must match the actual balance scope (e.g. selected wallets, available balance, net worth) and never relabel net worth/current balance as disposable money. Show date/cycle explicitly when needed; no financial metric is fabricated from absent data. Use subtle separators, not containers around every number. Use mascot existing art, not emoji placeholder.

### Acceptance criteria
- F02-A: Obtain owner approval for actual compact Home composition, empty/populated/masked and custom layout states before editing Home UI. Include dark/light and wide behavior. No screenshot-only claim of owner acceptance.
- F02-B: Information order and navigation match approved layout. No duplicate primary actions, redundant card or permanently empty CTA. One-tap Home Scan preserved where enabled; manual entry remains as fast as v2.1.3.
- F02-C: Existing selected wallets, custom layouts, order, flags, privacy, hidden-feature behavior and draft access survive upgrade; user preferences take precedence over proposed defaults.
- F02-D: Show honest loading, empty, error and no-budget states; no false confidence from missing data. Compact, wide, large-text and keyboard/accessible focus states remain usable.
- F02-E: No new expensive ordinary startup tasks, no eager initialization of Qwen/Whisper, no duplicate aggregation pipeline. Show actual measurements, see section 11.

## 5. F03 — Payday-centric Financial Overview

Use existing cycle/payday rules (including weekend adjustments), safe-to-spend, recurring and budget calculations where appropriate. Inspect exact boundary and inclusion conventions. Show payday countdown to the actual next effective payday; date range label uses correct inclusive/exclusive display convention. Cycle progress must follow existing cycle length, local date/time and safe clamping. Do not assume month length, payday date or weekend adjustment. Respect locale/currency.

Show available financial context in hero: actual balance using correct scope, days until payday and daily safe-to-spend only when valid/configured. Optional relevant upcoming bills or budget context must use existing data and be approved as part of the Home design, not become permanent extra cards. Do not present predicted balances or guaranteed spending capacity. Daily safe-to-spend is based on recorded data/configured rules and may omit unrecorded activity. Handle absent budget, empty ledger and unresolved values neutrally. Never sum mixed currencies without existing supported conversion/aggregation logic.

### Acceptance criteria
- F03-A: Reuse one source of truth for payday selection, current cycle and budget/safe-to-spend. Name actual code paths used in discovery, not guessed symbols.
- F03-B: Tests for configured date, prior/next weekday rules if supported, month/year transitions, short month/leap day as relevant, payday itself, local date/time boundary, invalid or missing configuration and cycle progress.
- F03-C: Exact integer/minor-unit or existing precision semantics; compare totals to existing reports for the same range and wallet scope. Transfers, credit settlement, refunds and fees follow current accounting; no silent formula change or double count.
- F03-D: No budget/no safe-to-spend state does not imply zero spending or guaranteed funds. Negative/over-budget values use existing semantics and accessible text, not silently clamped except decorative progress.
- F03-E: All sensitive figures/derived indicators honor mask; date labels alone are shown only if existing privacy policy permits.

## 6. F04 — Contextual Financial Feedback

Owner does not need wallet-balance feedback after every save. Default to short success confirmation using existing snackbar and accessibility semantics; preserve failure, cancellation, duplicate and undo behavior where supported. Provide relevant persistent daily/cycle spending and remaining budget via Home; refresh from canonical reactive financial state only after committed updates. Reuse existing meaningful budget warnings if applicable rather than creating notification settings or repeated prompts. No modal after ordinary save. Do not calculate new AI insight.

### Acceptance criteria
- F04-A: Routine manual/OCR/draft save shows concise confirmation; no automatic balance pop-up; no success on failure/cancel/retry that did not commit. Preserve correct once-only posting.
- F04-B: Home metrics reflect committed state and correct range/wallet/currency scope. Delayed snapshot cannot be shown as new; loading or last-known status as appropriate.
- F04-C: Contextual budget state only where applicable, nonjudgmental and noninterrupting. No budget/no data does not invent values; transfer does not increase spending.
- F04-D: Masking toggled during visible feedback also hides sensitive details; no leakage via accessibility descriptions or notifications beyond current policy.

## 7. F05 — Calm Finance Visual Refinement

Approved design direction: calm, informative, friendly, effortless. Use existing design system/theme tokens, consistent typography, tabular numerals if supported, semantic income/expense/transfer and warning colors plus textual distinctions, restrained accent surfaces, whitespace and compact separators. No full app reskin. Preserve theme customization, existing navigation, fonts, assets, accessibility and platform layout.

Reference palette (not mandated hardcoded colors; derive/adjust tokens after code audit and contrast review):

| Role | Dark reference | Light reference |
|---|---|---|
| Background | #14141E | #F7F7FB |
| Surface | #20212D | #FFFFFF |
| Elevated | #2B3048 | #EEEEF8 |
| Primary | #B9BCFF | #6166AC |
| Income | #A5D6AC | #347D58 |
| Expense | #EFA2B4 | #B64D68 |
| Warning | #DBB373 | #986B28 |
| Muted | #A0A5BA | #666B80 |

Prefer existing colors if they fit; rationalize only relevant shared tokens with owner approval. No hardcoded per-screen palette, new font/icon family, dependency, heavy shadow/gradient or animation. Respect adaptive font scale, contrast, focus, accessible labels and touch targets; don't rely on color alone. Check affected components in both themes and owner-approved custom theme. Avoid unrelated refactor of screens that use shared components.

Acceptance: visual gate approved; consistent components, no clipping/alignment loss at supported compact widths and enlarged fonts; keyboard/focus preserved on wide/Web; no unwanted global theme reset; no new asset or dependency unless approved.

## 8. F06 — Friendly Mascot Identity (limited)

Use only original mascot assets already in BudgetBuddy. Small greeting or completion acknowledgement, welcome back, fresh cycle, or neutral contextual budget message only where useful; not a card on every screen. Prefer one contextual presence, no permanent space if hidden/dismissed. Preserve existing language/localization and user preferences. No virtual pet, XP, levels, streak, guilt, shame, praise for spending, mandatory check-in, daily tasks, heavy animation or AI-generated motivational text.

Inspect v2.1.3 return prompt session-local dismissal. If repeated prompts after reopen are demonstrably disruptive, fix only with existing preference mechanism/identity and no new schema. Do not infer complete activity/no spending from absent entries. Dismissal does not change ledger or prevent access to real pending draft. No prompts requiring extra daily work.

Acceptance: owner approves small placement/copy; existing assets reused, no startup initialization/asset-pack regression; neutral messages and correct visibility; dismiss/reopen test with already-existing preference if changed; no masking/accessibility regression; no additional feature flag unless existing customization cannot express desired behavior and owner approves.

## 9. F07 — Useful Financial Visualizations

Reuse existing data queries, report aggregations and chart components. Default suggestion: compact recorded spending trend (week or cycle, explicitly labelled), compact remaining budget/progress (active budgets only), and cycle progress integrated into hero. Avoid adding category breakdown by default; accessible in existing Reports or Home customization if already supported. Keep scope small; no independent chart engine or chart dependency.

Show correct date bins (week convention from existing app; cycle boundaries from F03), currency and wallet scope. Label period total accurately; no fabricated illustrative production data. Empty/unrecorded days are not proof of no spending; indicate recorded data. Chart progress must not obscure overspent or negative states; no implying certainty from missing budget. Use semantic text and accessibility descriptions and fallback without color-only encoding. Mask not only labels but sensitive amounts, bars, proportions and derived comparisons where they would reveal protected data. Keep chart data out of accessibility tree while masked.

Acceptance: exact report parity on matching period/scope; fixtures for empty/sparse, transfer/refund, multiple currencies as supported, budget thresholds, negative/zero values, masked and unmasked, enlarged font; charts hidden/disabled do not trigger expensive queries; avoid per-card aggregation recomputes/full ledger scans. If existing chart capabilities cannot support a compact view, propose minimal reuse/alternative or defer with owner approval.

## 10. F08 — Adaptive Home Information Architecture

Proposed defaults for fresh/unset layout only, subject to Phase 2 owner approval:

| Component | Behavior |
|---|---|
| Financial Overview | Visible, preserve existing customization ability |
| Payday context | Integrated when configured |
| Quick Actions | Visible and nonredundant |
| Pending Review | Only when actionable, if allowed by current layout; alternate access always preserved |
| Spending Overview | Visible |
| Budget Overview | Active budgets only |
| Recent Transactions | Compact, link to existing list |
| Savings, Debt, Investments | Optional |
| Financial Intelligence, Timeline | Preserve mobile default OFF and existing explicit overrides |
| Daily Check-in | Deferred |

Respect v2.1.2 platform defaults, feature flags, per-device/user preference semantics; do not override old custom order/visibility on upgrade. Retain essential data even if feature UI hidden. Never remove existing deep link, keyboard shortcut, widget or review recovery just because a Home section disappears. Desktop/Web retain planning and power tools; adapt shared sections where relevant, no mandatory compact mobile layout on wide screens. No new settings surface or feature flag for each subcomponent. If defaults conflict with existing user choices, user choice wins.

Acceptance: test fresh install/unset vs upgrade custom layouts; order/visibility and hidden features/sourced drafts preserved; empty content absent without losing alternate navigation; platform flags respected; accessibility and responsive behavior. Optional features not initialized just because Home loads.

## 11. Nonfunctional requirements and verification

- Keep existing architecture, shared state and persistence. Reuse financial calculations and repository; no duplicate use case, state store or chart system. Lifecycle-aware collection, immutable derived data, avoid blocking UI and recomputing hidden information; platform-specific listener code stays in platform source set.
- Keep schema, dependencies, sync protocol, min/target SDK and packaging baseline unless owner explicitly authorizes demonstrated necessity. Use exact values verified in Phase 0. Preserve v2.1.2 native stripping/ABI/alignment and lazy model initialization. No production credentials or real ledger access.
- Baseline and candidate checks: applicable existing JVM/common/Android debug-release/Wasm tests, migration, compile/package verification, Android instrumentation as automated regression if available, lint and CI config; provide command, exit status, counts and limits. Assess new relevant warnings, do not suppress or churn unrelated ones. Synthetic data only. Test accounting totals exactly and unchanged manual/OCR/transfer/recurring/widgets/sync compatibility. Do not count same common tests across targets as unique business scenarios.
- Performance: compare same ABI/build/signing/toolchain, APK bytes and native payloads; comparable cold/warm first display and usable Home if existing harness supports it; document run order, environment, sample count and variability, no claim of physical speed without owner evidence. Compare hidden/visible chart cost and ordinary AI initialization if measurable. No unapproved material regression; define acceptable tolerance with owner if necessary.
- Privacy: local diagnostics, no sensitive logs or chart exposure, masking of accessibility, no raw capture samples committed. Test exact replay, duplicate confirm, permission revocation and storage integrity. Cross-device sync remains existing guarantee; mixed-version disposable test only with authorization, no production Turso/E2EE.
- KMP learning report separate from production: actual file/symbol, before/after and reason/trade-off, a small exercise and test for each major change. Explain state hoisting/Compose to React/Pinia; data classes to Go structs; theme/composition locals to scoped design tokens; coroutines cancellation/lifecycle to contexts (not identical); typed SQL/Flow to repository/reactive state; platform boundaries to adapters. No teaching-only layers or filler comments.

## 12. Phases and approval gates

| Phase | Work | Gate |
|---|---|---|
| 0 | Verify baseline, read repo instructions, reproduce/investigate F01, inventory Home/state/charts/tokens/mascot, fresh safe baseline tests; report prioritized Keep/Fix/Extend/Defer | STOP — explicit owner approval of plan |
| 1 | F01 diagnosed minimal fixes/status, safety fixtures | Report evidence, ask for sanitized owner samples if needed. Continue only with approved scope; unsupported source may be deferred by owner |
| 2 | Present Home proposal first (layout, all states, adaptive behavior, component reuse, defaults and visual trade-offs); then implement F02/F03/F05/F07/F08 as one deliverable | STOP before any Home visual code — explicit visual approval; then focused tests |
| 3 | F04 and limited F06, preserving existing workflow | Verify feedback/mascot and no new complexity; scope changes owner-gated |
| 4 | Version/build preparation, full applicable automated regression and artifacts, learning docs, release materials | Freeze local candidate; no manual acceptance/publishing by agent |
| 5 | Owner manual Android/Windows/Linux checks, optional Web and remaining hosted gates, personal evaluation | Owner decides release; only owner authorizes changes/release |

If v2.1.3 is not published/accepted or working tree contains uncommitted prior changes, stop and obtain explicit baseline direction; don't silently absorb fixes, edit existing tags or discard owner work. Technical regression before changes; critical failed integrity/migration/persistence gates block further implementation. Do not require actual payment examples to block unrelated work if owner approves source deferral. No commits, push, tag, release, signing or owner device operation without explicit authorization.

## 13. Owner acceptance and success metrics

Owner alone performs final manual review on Android physical ARM64 (Android 16 primary, API 34/35 if available), Windows and Linux; Web staging optional/appropriate. Agent performs automated regression/technical builds during approved implementation, then hands over existing artifacts and commands. Do not operate owner's device or claim manual testing as automated pass.

- [ ] Backup and production-signed upgrade using safe copy and compatible signer; preserve data, settings, custom Home, drafts, category/budget/cycle/sync, exact balances.
- [ ] Actual payment sources: record normal usage, eligible delivered observations when known, correct capture, misses, false candidates, duplicates, time and review usefulness. Identify sender/card issuer and redact examples. No purchases required for testing.
- [ ] Diagnostics truthful for access denied/revoked, disabled source, restart/listener state, unknown parsing and successful draft.
- [ ] Review/edit/dismiss/confirm, duplicate late/manual/OCR, transfer/top-up/card settlement, known refund limitation; privacy and legacy trust remain safe.
- [ ] Home at compact width/enlarged font, light/dark/custom theme, existing and fresh layouts, hidden modules, no budget/empty history, pending/no pending, one-tap OCR and existing widget/keyboard routes.
- [ ] Payday/weekend/boundaries, budget and recorded totals match Reports; chart and feedback masking; no repetitive mascot/return prompt.
- [ ] Normal Android/Windows/Linux workflows/offline, safe restore and authorized disposable mixed-version sync; Web staging, hosted CI, signer/upgrade and actual device startup/performance as applicable.
- [ ] Seven-day experience re-evaluation: manual 4/5 (preserve), capture 4/5, feedback 4/5, Home/visual 4/5, willingness 4/5; target mean 4.0/5 from 3.0. These are proposed goals, not promises, not a substitute for integrity gates.
- [ ] Aim for majority of eligible supported-source observed events correctly captured, under one minute normal daily review, no verified duplicate posts, no material size/startup regression. Report denominators, gaps, environment; if not measurable mark unknown. No external engagement telemetry.

Personal scores inform product direction; owner decides whether to publish if honest limitations remain. Unresolved data corruption, unauthorized posting, privacy exposure or incorrect accounting are blockers. No claims of actual provider support or production readiness without evidence.

## 14. Definition of done

F01–F08 traced to existing/implemented/deferred with tests and evidence; conditional gaps and approved deferrals explicit. Both plan and actual visual gate approved. Version/build verified; no unapproved dependency/schema/sync/SDK or data changes. Implementation/verification report shows base, diff, test counts, commands, benchmark limits, source coverage and warning deltas. Separate KMP walkthrough and release materials include artifacts (paths, hashes, ABI, signing), commands for missing builds and owner checklist. Candidate remains local and uncommitted unless explicitly authorized. End with IMPLEMENTATION_FREEZE — PENDING_OWNER_ACCEPTANCE and HOLD PUBLICATION if gates remain.

This specification is based on owner audit and prior reports, not a fresh source audit. Layout/palette are proposed references, actual keys, APIs, component names, build 23 and baseline require verification. Product direction does not authorize expanding scope or production release.
