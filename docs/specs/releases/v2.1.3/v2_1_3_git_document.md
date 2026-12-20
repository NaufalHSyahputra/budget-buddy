# BudgetBuddy v2.1.3 — Git & Release Materials

**Status:** Proposed. Do not publish these materials as factual release claims until implementation and owner acceptance.

## 1. Branch name

`feat/v2.1.3-effortless-money-management`

Base: verify the actual released and owner-accepted v2.1.2 tag/commit, including the eleven UI fixes. Do not guess a tag prefix or base SHA. Follow existing repository conventions if different.

## 2. Commit message

Proposed squash commit, after scope is verified:

```text
feat: streamline transaction recording and review for v2.1.3

- simplify manual and receipt-based transaction entry
- improve assisted notification capture and draft review
- strengthen duplicate detection and financial classification
- surface relevant financial feedback and quick capture actions
- preserve platform preferences, privacy and existing financial data
- document regression evidence and Kotlin Multiplatform learning notes
```

Remove bullets for work not implemented; if changes are primarily verification/bug fixes rather than features, adapt conventional commit type to project convention. For individual phase commits, use examples only where corresponding diffs exist:
- feat(transactions): streamline shared transaction entry
- fix(automation): validate captured payment candidates before review
- fix(transactions): guard against duplicate confirmation and misclassification
- feat(home): surface pending reviews and financial feedback
- feat(widget): improve direct transaction capture routes
- docs: document v2.1.3 verification and KMP learning notes
- chore(release): prepare v2.1.3 metadata

No commit is authorized merely by this document.

## 3. Pull request title

`feat: BudgetBuddy v2.1.3 — Effortless Money Management`

## 4. Pull request description (draft)

```markdown
## Summary

BudgetBuddy v2.1.3 focuses on reducing the effort of everyday financial recording while preserving financial accuracy and user control.

The release follows the owner's personal usage audit: fewer manual input steps, less recording backlog, comfortable review of captured digital payments, and immediate financial feedback.

## Changes

> Keep only implemented and verified items. Mark existing unchanged capabilities as verified, not new.

- [ ] F01: Simplify the shared transaction form and preserve manual/OCR consistency.
- [ ] F02: Reuse or improve recent/frequent shortcuts (conditional).
- [ ] F03: Audit and improve existing notification-based capture where needed.
- [ ] F04: Simplify opt-in payment source and wallet mapping setup.
- [ ] F05: Surface pending transaction review and explicit confirmation.
- [ ] F06: Verify cross-source deduplication and safe retry.
- [ ] F07: Verify transfers, top-ups, credit-card transactions and refunds.
- [ ] F08: Provide relevant financial feedback after confirmed saves.
- [ ] F09: Refine mobile Home without resetting preferences.
- [ ] F10: Improve existing widget shortcuts where needed.
- [ ] F11: Make resuming recording after a break easier.
- [ ] F12/F13: Optional check-in/mascot changes only if approved; otherwise deferred.

## Financial integrity & privacy

- Notification capture is opt-in and every captured transaction requires explicit user confirmation.
- Existing local processing, permission boundaries and privacy masking are preserved.
- No automatic ledger posting or duplicate suppression by amount/time alone.
- No production financial data or credentials were used for technical tests.
- Version/build: [verified values]
- SQLite schema: [verified unchanged or approved change]
- Sync protocol: [verified unchanged or approved change]
- Dependencies/Android packaging/signing: [verified changes or unchanged]

## Supported capture sources

| Source | Evidence | Status / limitations |
|---|---|---|
| Livin' by Mandiri | [fixture / owner check / none] | [result] |
| myBCA | [evidence] | [result] |
| GoPay | [evidence] | [result] |
| ShopeePay | [evidence] | [result] |
| wondr by BNI | [evidence] | [result] |
| blu by BCA Digital | [evidence] | [result] |
| Credit card issuer/source | [evidence] | [result] |
| Shopee | [evidence] | [result] |

Do not claim real notification compatibility from synthetic samples alone.

## Verification

- Baseline/base SHA: [actual]
- Automated checks: [commands, actual pass/fail/skip/not-run counts]
- Financial fixtures and ledger assertions: [actual]
- Migration/sync compatibility: [actual]
- Packaging/ABI/alignment/native lazy-init verification: [actual]
- APK size/startup comparison: [matched baseline, candidate, method, actual]
- Candidate artifact location, SHA-256 and signing status: [actual]
- Hosted CI: [actual status/link, or pending]

## Owner acceptance

Final manual acceptance belongs to the owner, not the coding agent.

- [ ] Android physical ARM64, Android 16 primary; signed upgrade, backup and data preservation.
- [ ] Actual payment capture coverage and confirmation; duplicates, transfers, card and refund flows.
- [ ] Manual/OCR entry, wallet/category changes, privacy, Home and widgets.
- [ ] Windows and Linux daily workflow regression.
- [ ] Web staging if applicable.
- [ ] Hosted mixed-version Turso/E2EE, device performance and accessibility as applicable.
- [ ] Production signing, published artifact checks and release decision.

## Documentation

- [Actual discovery report path]
- [Actual implementation/verification report path]
- [Actual Kotlin Multiplatform learning walkthrough path]
- [Actual owner QA checklist / release materials path]

## Deferred and known limitations

[List optional/conditional work not implemented, unsupported sources, incomplete environments and remaining checks. Do not hide blockers.]

## Release status

IMPLEMENTATION_FREEZE — PENDING_OWNER_ACCEPTANCE
Publication remains on hold until the owner approves the verified release candidate.
```

## 5. Release title

`BudgetBuddy v2.1.3 — Effortless Money Management`

Proposed tag: `v2.1.3` (verify tag convention and availability; no tag until owner approval).

## 6. Release description (draft; publish only after acceptance)

```markdown
## Effortless Money Management

BudgetBuddy v2.1.3 makes everyday financial recording easier, so you can spend less time entering transactions and more time understanding your money.

### Simpler daily recording

- Faster access to essential transaction fields, with additional details available when needed.
- Consistent manual and receipt-based entry.
- Easier access to frequently used transactions and capture shortcuts, where implemented.

### Assisted transaction capture

- Improved setup and review of locally captured payment notifications.
- Pending transactions can be reviewed before being added to the ledger.
- Stronger safeguards for duplicate payments, transfers and credit-card-related activity.

Automatic capture is optional. BudgetBuddy does not automatically post detected transactions in this release: you remain in control of what gets recorded.

### More useful daily feedback

- Relevant financial feedback after recording a transaction.
- Refined mobile Home experience and quick capture access.
- Easier ways to resume recording after taking a break.

### Compatibility and privacy

- Android 14+ support; Android 16 is the primary target.
- Existing Windows, Linux and Web functionality is preserved within verified project support.
- User feature preferences and privacy masking are respected.
- [Add verified migration/sync and package performance statements only if supported by evidence.]

### Verified changes and known limitations

[Replace with precise tested sources, supported platforms, feature deferrals, results and caveats. Delete any suggested bullet that was not implemented. Do not promise universal banking support, real-device performance gains or perfect capture. Report unsupported/unverified payment sources.]

### Downloads

[Insert actual platform artifact names, hashes and signing status according to existing release convention. ARM64 primary/universal companion only if candidate packaging and owner approval support this. Do not link unsigned artifacts as production-ready.]

For upgrades, follow the existing backup and upgrade guidance.
```

## 7. Publication checklist (owner-controlled)

- [ ] Confirm F requirements and approved deferrals against final diff.
- [ ] Verify actual version build (22 only if published build 21 is latest); tag and metadata consistent.
- [ ] Confirm applicable automated regression, migration/sync and CI checks; record unknowns.
- [ ] Confirm actual Android, Windows and Linux manual acceptance; optional Web as applicable.
- [ ] Verify transaction integrity and supported sources; unresolved incorrect ledger or data loss -> hold.
- [ ] Verify signing, install/upgrade, artifact variants, hashes and release descriptions.
- [ ] Resolve placeholders; delete unimplemented/unverified claims.
- [ ] Owner explicitly authorizes commit/PR/tag/publish operations as appropriate.
- [ ] Preserve actual release audit and known limitations.

No Git or publishing action is authorized by this file alone. If a gate is unavailable, identify it and obtain the owner's explicit decision. Do not treat a technical candidate as final acceptance.
