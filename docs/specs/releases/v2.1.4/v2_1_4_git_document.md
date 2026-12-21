# BudgetBuddy v2.1.4 — Git & Release Materials

**Release direction:** Financial Awareness & Daily Experience / Calm Finance + Friendly Identity.  
**Status:** Draft only. Evidence, version and owner approval required. No Git write or publication authorized by this document.

## 1. Branch name

`feat/v2.1.4-financial-awareness`

Base: the actual owner-approved v2.1.3 revision. Confirm tag, commit, publication and worktree state before branching. If v2.1.3 is still a frozen local candidate, request explicit baseline direction; do not alter history or silently include prior changes.

## 2. Commit message

Proposed squash commit:

```text
feat: refine financial awareness and daily experience

- improve evidence-backed notification capture reliability and diagnostics
- simplify Home around payday, spending and budget awareness
- refine shared visual components and contextual save feedback
- integrate existing mascot assets in relevant contexts
- preserve transaction integrity, privacy and user preferences
- document technical verification and Kotlin Multiplatform learning notes
```

Delete unimplemented bullets and adapt type to repo convention. For individual approved changes only:
- fix(automation): improve capture diagnostics and verified delivery gaps
- feat(home): consolidate payday and spending awareness
- style(ui): refine shared Home theme and visual hierarchy
- feat(home): improve contextual feedback and mascot identity
- test(finance): cover cycle metrics and capture integrity
- docs: record v2.1.4 verification and KMP learning
- chore(release): prepare v2.1.4 metadata

## 3. Pull request title

`feat: BudgetBuddy v2.1.4 — Financial Awareness & Daily Experience`

## 4. Pull request description (draft)

```markdown
## Summary

BudgetBuddy v2.1.4 focuses on making recorded financial information more useful at a glance while reducing the burden of daily recording. The owner selected Calm Finance + Friendly Identity after the v2.1.3 experience evaluation.

## Scope and approvals

- [ ] Phase 0 plan approved: [actual decision/evidence]
- [ ] Phase 2 visual proposal approved before Home implementation: [actual decision/evidence]
- [ ] F01: Automatic Capture reliability and local diagnostic status
- [ ] F02: Financial Awareness Home
- [ ] F03: Payday-centric Financial Overview
- [ ] F04: Contextual Financial Feedback
- [ ] F05: Calm Finance Visual Refinement
- [ ] F06: Limited friendly mascot identity using original assets
- [ ] F07: Useful recorded spending/budget visualizations
- [ ] F08: Adaptive Home layout and contextual visibility

Mark each as existing, implemented, deferred or blocked with evidence. Remove misleading claims. Preserve manual/OCR flow, layout preferences, existing themes and platform flags. No check-in or gamification engine.

## Capture investigation

| Source | Evidence (actual path/fixture/owner test) | Status / limitation |
|---|---|---|
| Livin' by Mandiri | [actual] | [actual] |
| myBCA | [actual] | [actual] |
| GoPay | [actual] | [actual] |
| ShopeePay | [actual] | [actual] |
| wondr by BNI | [actual] | [actual] |
| blu by BCA Digital | [actual] | [actual] |
| Credit card actual issuer/source | [actual] | [actual] |
| Shopee | [actual] | [actual] |

Root cause(s): [confirmed evidence, hypotheses marked separately].
Diagnostics distinguish permission/delivery/parsing/draft visibility where verified. Synthetic fixtures do not establish actual provider compatibility. Do not publish raw notification samples or sensitive details.

## Financial integrity and privacy

- Captured notifications require explicit user confirmation; no legacy auto-post bypass.
- Existing local duplicate detection, transfer/card/refund semantics and actual sync limitations preserved.
- Home uses existing financial calculations and recorded activity; no invented totals or guaranteed safe-to-spend.
- Sensitive financial labels and revealing chart geometry respect masking.
- Data/prefs/feature flags/currency and accounting model preserved.
- Version/build: [actual]
- SQLite schema / sync protocol / dependencies / SDK: [actual unchanged or approved changes]
- Baseline commit and owner acceptance: [actual]

## Technical verification

- Baseline and candidate automated checks: [commands/counts/pass/fail/skip/not run]
- Exact financial regression and migration/upgrade evidence: [actual]
- Notification/draft privacy and deduplication fixtures: [actual]
- Home defaults/custom layout, responsive, theme and masking checks: [actual]
- Lint and newly introduced warnings: [actual]
- Packaging/ABI/native alignment and stripping/lazy initialization: [actual]
- Comparable APK bytes and startup performance: [actual environment/method/results/limits]
- Hosted CI: [actual status/link or pending]
- Artifacts: [actual names/paths/bytes/ABI/SHA-256/signing]

## Owner acceptance (manual)

- [ ] Physical Android ARM64, Android 16 primary: compatible signed upgrade and backup, actual provider delivery/capture/duplicates/review, privacy and existing widget/OCR flows.
- [ ] Home/payday/spending/budgets, custom and default layouts, themes/enlarged fonts, masked and empty states, feedback and mascot dismissal.
- [ ] Windows and Linux daily workflows, offline/restore/reports/settings; Web staging if applicable.
- [ ] Production signer/upgrade, hosted CI, authorized disposable mixed-version Turso/E2EE, representative device performance/accessibility.
- [ ] Personal experience evaluation: actual manual/capture/feedback/Home/willingness scores; report comparison with prior 3.0/5 mean (target 4.0/5).
- [ ] Owner confirms release or explicitly documented deferrals; unresolved financial integrity/privacy issues block publication.

## Documentation

- [Actual discovery report and visual approval record]
- [Actual implementation and verification report]
- [Actual Kotlin Multiplatform walkthrough]
- [Actual release materials and owner checklist]

## Limitations

[Unverified/unsupported sources, refund abstention if still applicable, cross-device dedup limits, pending host checks, deferred items. No unsupported performance or source claims.]

## Status

IMPLEMENTATION_FREEZE — PENDING_OWNER_ACCEPTANCE
HOLD PUBLICATION until required gates are resolved and owner authorizes release.
```

## 5. Release title and tag

Release title: `BudgetBuddy v2.1.4 — Financial Awareness & Daily Experience`

Proposed tag: `v2.1.4` (verify actual convention and availability). Proposed build: 23 only if prior latest build is 22.

## 6. Release description (draft — publish only verified items)

```markdown
## Financial Awareness & Daily Experience

This release focuses on a calmer, friendlier daily finance experience, with less effort spent recording transactions and more useful context when opening BudgetBuddy.

### Assisted recording

- Easier visibility into the status of optional Android notification capture.
- Evidence-backed fixes to supported capture and review scenarios.
- Captured transactions still require your confirmation before they affect the ledger.

### A calmer Home

- A more focused overview of recorded spending, financial cycle and configured budgets.
- Relevant payday context and existing safe-to-spend information when available.
- Compact spending visualizations, clearer hierarchy and fewer redundant surfaces.
- Original BudgetBuddy mascot used in relevant, lightweight contexts.
- Routine transaction feedback stays simple, with useful financial context on Home.

### Compatibility and privacy

- Existing manual and receipt-based transaction workflows remain available.
- Android 14+; Android 16 is the primary target. Windows, Linux and Web availability follows verified platform builds.
- Existing user customization and financial privacy are respected.
- [Verified database, sync, dependency, upgrade and performance statements only.]

### Capture coverage and known limitations

[Actual supported and unverified sources based on evidence. Clearly distinguish fixture checks from real-device behavior. State any remaining refund or cross-device deduplication limitations; no claim of full automatic financial coverage.]

### Downloads

[Platform artifact names, ABI variants, SHA-256, signing status and actual verified compatibility. No unsigned artifact marked production-ready.]

Follow existing backup and upgrade guidance.
```

Delete draft bullets where no work was performed or verified. Don't claim experience improvement from automated tests alone or universal payment support.

## 7. Publication checklist

- [ ] Confirm baseline and both approval gates.
- [ ] Trace F requirements against real diff; document deferrals.
- [ ] Resolve version/build metadata and tag convention.
- [ ] Verify automated checks, migration, exact accounting, privacy and packaging; record limitations.
- [ ] Owner manual acceptance on Android, Windows and Linux; Web as applicable.
- [ ] Validate actual notification source reliability and report denominators/misses/unknowns.
- [ ] Production signer and safe upgrade, hashes, hosted CI, disposable mixed-version sync checks as applicable.
- [ ] Remove placeholders, unverified claims and private information.
- [ ] Owner explicitly authorizes commit, push/PR, tag and publication separately as needed.

If integrity, privacy, or unauthorized posting remains unresolved, hold publication. Personal score is a product target, not a substitute for technical and owner acceptance.
