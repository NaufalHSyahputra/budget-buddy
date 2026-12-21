# BudgetBuddy v2.1.5 — Git & Release Materials

**Draft:** The owner has approved the scope; implementation and verification are pending. Fill in placeholders using candidate evidence. Commit, push, merge, tag, publish or upload artifacts only after separate authorization from the owner following acceptance. Include any outstanding checks and report actual results.

## 1. Branch name

```text
feat/v2.1.5-core-experience-feature-modularity
```

Base the branch on the verified, accepted v2.1.4 source or an owner-approved equivalent. Record the branch, commit, tag/release and working-tree status. Preserve user work. If repository conventions require a different branch, record the actual name and reason.

## 2. Commit message

```text
feat: simplify core experience and modularize optional features

- preserve existing preferences while minimizing fresh-install defaults
- centralize feature availability, visibility and local lifecycle
- guide notification access setup and retain review-only capture
- synchronize global financial preferences independently of local flags
- calculate daily safe-to-spend from eligible cash and known commitments
- support cash-constrained budgets and favorite wallets
- prefill shared transaction entry from wallet, category and merchant context
- align merchant management, reports navigation and template actions
- add regression coverage, verification notes and KMP learning walkthrough

Prepare BudgetBuddy v2.1.5 for owner acceptance.
```

Keep only lines supported by actual changes. If multiple atomic commits are owner-approved, preserve project conventions; otherwise use the proposed consolidated message after review.

## 3. PR title

```text
feat: BudgetBuddy v2.1.5 — Core Experience & Feature Modularity
```

## 4. PR description (copyable draft)

### Summary
BudgetBuddy v2.1.5 aims to keep the default experience simple, preserve optional tools, sync financial preferences and reduce the steps needed to record a transaction. The visual direction remains Calm Finance + Friendly Identity.

### Changes
- **F01–F06:** Minimal core defaults for new installations, centralized feature availability, complete visibility gating, contextual help/dependencies, local suspension without data loss.
- **F07–F08:** Inline Android notification access setup and conditional payment notification UI, preserving explicit review and confirmation.
- **F09–F11:** Global financial preferences synchronized independently of device-local flags, safe bootstrap and legacy conflict handling.
- **F12–F14:** Available Cash and cash-constrained Budget-based Safe-to-Spend using eligible wallet balances and known unpaid obligations; compact expandable breakdown.
- **F15–F16:** Explicit synced favorite wallets on Home and prioritized wallet selection.
- **F17:** Context-aware shared transaction entry from Wallet, Category and Merchant detail.
- **F18–F20:** Merchant management consistency, Reports back navigation and single primary Pinned Templates add action.

### Compatibility
- Candidate version/build: 2.1.5 / [verified monotonic build].
- Base commit/tag: [verified reference].
- SQLite schema and sync protocol: [actual before/after; migration/compatibility evidence if changed].
- App ID/min/target SDK/signing channel: [verified values; Android 14+ policy, focus Android 16].
- Existing financial data, references, exact monetary calculations, E2EE and privacy boundaries: [evidence, or limitation].
- Existing users retain effective feature preferences; new linked devices keep local flags independent of synced financial settings.

### Verification

| Check | Result/evidence |
|---|---|
| Focused F01–F20 acceptance tests | [actual AC/ST evidence] |
| Regression suites | [commands; pass/fail/skip/not run counts] |
| Migration/synthetic upgrade and restore | [actual evidence] |
| Sync and E2EE / mixed-version | [actual evidence; hosted vs synthetic] |
| Android capture controls | [synthetic evidence; no inferred bank-source coverage] |
| Android/Linux/Windows/Web packaging | [actual build status; mark not run] |
| APK size and startup | [matched baseline/candidate, ABI, fixture, limits] |
| Signer, artifact integrity/hashes | [public fingerprints, signed status, hashes] |
| Hosted CI | [run link or open] |

### Owner QA
- [ ] Physical Android 14+ (primary Android 16) upgrade/install with intended signing identity and Play Protect enabled; data continuity.
- [ ] Real payment notification sources and review-only confirmation.
- [ ] New-device restore of payday 28 / Previous Friday, feature visibility, global/local separation.
- [ ] Both spending modes, favorites, context-aware entry and UI improvements.
- [ ] Native Windows and Linux manual acceptance; Web staging if in scope.
- [ ] Remaining production signing/CI/authorized hosted Turso E2EE/performance gates reviewed.
- [ ] Owner acceptance and explicit merge/release authorization.

### Documentation
[Implementation report], [actual verification/artifact manifest], [KMP walkthrough], [remaining gate checklist].

### Risks / known limitations
[Use actual evidence. List unverified real payment delivery, physical install, performance, hosted CI, mixed-version compatibility, staging or any incomplete scope. No fake success claims.]

**Do not merge or publish solely from this draft.**

## 5. Release title

```text
BudgetBuddy v2.1.5 — Core Experience & Feature Modularity
```

Proposed tag: v2.1.5 (verify no existing conflicting tag, create only after owner authorization).

## 6. Release description (copyable draft; publish only after verified acceptance)

### Simple by default. Powerful by choice.

BudgetBuddy v2.1.5 keeps essential finance tools available by default. Turn on optional features when you need them.

#### A simpler experience
- New installations start with essential income, expense, wallet, transfer and category management.
- Optional features can be enabled individually, with explanations in Manage Features.
- When you disable a feature, its related navigation, forms and settings are hidden. Your existing financial data stays intact.

#### Better financial awareness
- Daily Safe-to-Spend offers Available Cash and Budget-based estimates, with an expandable calculation breakdown.
- Choose which liquid wallets contribute to spending estimates.
- Estimates include known unpaid commitments, avoid counting settled payments twice and flag incomplete information.

#### Easier daily workflows
- Favorite wallets appear on Home and first in wallet selection.
- Start transactions directly from Wallet, Category or Merchant detail, with relevant fields prefilled.
- Merchant screens follow the Category management patterns. Reports has a consistent Back action, and Pinned Templates has one primary Add action.

#### Setup and synchronization
- Notification Automation guides you through Android notification access setup. You still review and confirm detected payments.
- Synced financial preferences are separate from device-local feature choices, so your financial rules can stay consistent across devices.
- Upgrades preserve existing preferences and data. A newly linked device can recommend optional features based on restored data.

#### Upgrade and availability
- Android: Android 14 or later, with Android 16 as the primary target. [Verified actual supported packages.]
- Desktop/Web: [verified available builds only].
- Existing users: back up before upgrading; use the artifact matching your established signing channel. Do not uninstall to resolve signing mismatch or disable Play Protect.
- [Insert verified schema/migration, compatibility and known issues.]
- [Insert actual test/performance evidence if useful; no unverified counts or speed claims.]
- [Link verified artifacts and checksums.]

Safe-to-Spend is an estimate based on recorded financial information; missing bills, balances or currency data may limit accuracy.

## 7. Pre-publication gate

Record candidate commit, versionCode, schema/protocol, output filenames, byte sizes, SHA-256 hashes, public signing certificates, supported platforms/ABIs and known limitations. Ensure release assets are the verified intended distribution artifacts, not unsigned or disposable QA builds. Confirm prior signing compatibility and physical upgrade with Play Protect enabled. Do not publish debug/unsigned outputs as production artifacts. If existing users have an app signed with the historical debug identity, obtain the owner’s decision before changing it and preserve their data. Never expose private signing credentials.

Only after manual owner acceptance and explicit authorization: follow repository PR/merge/tag/release convention; re-verify built artifacts match approved revision. If candidate changes post-freeze, re-run affected checks and obtain acceptance for changed behavior. Until then: IMPLEMENTATION_FREEZE — PENDING_OWNER_ACCEPTANCE (only if warranted) and HOLD PUBLICATION.
