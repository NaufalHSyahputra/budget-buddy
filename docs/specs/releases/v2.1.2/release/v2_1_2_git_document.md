# Git & release document — BudgetBuddy v2.1.2

**Status:** Draft; proposed language only. Update to match implementation, measured evidence and owner approval before use. No Git operations or publication are authorized by this document.

## Branch name

`feat/v2.1.2-simplicity-performance`

Base: verified integration branch containing released v2.1.1. Inspect actual tag/HEAD and working tree; preserve unrelated work. Confirm branch conventions. No destructive checkout, merge or push without owner approval.

## Commit message

Suggested single summary if the owner prefers a squashed change:

```text
feat: simplify BudgetBuddy and optimize startup and Android distribution
```

Suggested coherent Conventional Commits (use only completed changes; split or combine as appropriate):

- `docs(performance): record startup and APK size baseline`
- `feat(features): add platform defaults and preserve existing preferences`
- `perf(startup): defer optional feature initialization`
- `fix(lifecycle): preserve sync, widgets and financial obligations when toggling features`
- `refactor(navigation): simplify mobile and feature-aware workspace navigation`
- `feat(ocr): expose receipt capture as a primary transaction action`
- `refactor(settings): group preferences and feature controls`
- `perf(android): optimize release artifact packaging`
- `test(regression): verify feature lifecycle and upgrade compatibility`
- `refactor(kotlin): clarify affected component responsibilities and state ownership`
- `docs(learning): explain BudgetBuddy KMP architecture and workflows`
- `docs(release): record v2.1.2 verification and limitations`

Do not claim an improvement that was not measured. Version metadata changes only at approved release preparation.

## PR title

`feat: BudgetBuddy v2.1.2 — Simplicity & Performance Update`

## PR description (draft)

### Summary

Makes BudgetBuddy easier and faster to use for daily personal finance while keeping optional power tools available. Mobile starts with a focused finance experience; Desktop/Web provide a richer customizable workspace. Reuses existing feature controls, preserves local-first financial data and makes optional processing demand-driven.

### Planned changes

- Platform-specific recommended feature defaults and per-installation customization, preserving existing effective preferences and integration consent on upgrade.
- Feature-aware navigation, grouped Settings and easier access to manual entry and receipt capture. Existing review and financial validation remain intact.
- Startup critical-path reductions and safe optional resource lifecycle; configured sync, active reminders and installed widgets continue to work independently of Home.
- Evidence-based Android packaging optimization, including ABI-specific distribution where appropriate, without removing supported optional native features.
- Regression tests for feature dependencies, preference migration, financial invariants, privacy and daily workflows.

- Targeted readability, coroutine ownership and Compose state improvements where justified; source-grounded architecture and learning walkthroughs.
- Comparable performance budget, APK size reporting and daily-workflow regression evidence.

### Evidence (replace with actual results)

| Measurement | v2.1.1 baseline | v2.1.2 candidate | Notes |
|---|---|---|---|
| Cold initial display / interactive Home | Pending | Pending | Same device/release build; median/p95 |
| Warm startup | Pending | Pending | Same device |
| First OCR launch / review | Pending | Pending | Same input and device |
| Same-ABI release APK | Pending | Pending | Compressed bytes, same conditions |
| Primary distribution APK | Pending | Pending | Separate ABI packaging effect |
| Native models and installed footprint | Pending | Pending | Separate from APK |
| Daily profile action latency and taps | Pending | Pending | Four profiles where available |
| Idle resource and storage footprint | Pending | Pending | Same window/conditions |
| Regression tests | Pending | Pending | Exact commands, passed/failed/skipped |

### Verification checklist

- [ ] F01–F17 traceability and owner-approved deferrals recorded.
- [ ] Fresh defaults, explicit preferences, legacy upgrade and reset verified.
- [ ] Feature disabling does not change financial totals, lose data or silently stop obligations.
- [ ] OCR/manual capture, draft recovery, Assistant and enabled integrations remain safe.
- [ ] Configured Turso sync and widget freshness/privacy verified; hosted mixed-version E2EE checked if material sync changes, or explicit owner gate decision recorded.
- [ ] Matched startup traces and APK size comparison attached; actual outcomes versus objectives explained.
- [ ] Android 16 primary workflow and release-mode smoke; Android 14–15 compatibility checks proportional to change.
- [ ] APK/AAB manifests, ABI, native runtime and 16 KiB alignment verified; intended signing and upgrade path checked before distribution.
- [ ] Linux/Web primary builds and affected flows pass; Windows verification where relevant; actual limitations recorded.
- [ ] Core financial regression and changed-platform suites pass; CI passes on candidate commit.
- [ ] Schema and sync protocol confirmed unchanged, or separately approved changes documented.
- [ ] No secrets, generated binaries, accidental data, unrelated changes or v2.2 scope.
- [ ] Code quality review and actual source walkthroughs delivered; no speculative refactor or new runtime learning feature.
- [ ] Owner review and publication authorization obtained.

### Risk and rollout

Preference migration, feature dependencies, background service lifecycle, shrinking/JNI, and release ABI packaging are the principal risks. Preserve previous effective settings on upgrade and retain a safe backup path. Existing users can explicitly apply recommended defaults. Do not imply downgrades are safe without verification. State actual unsupported capabilities, external gates and distribution requirements. Android 14+ remains the support policy; Android 16 primary. iOS packaging/runtime is out of scope for this patch. Do not claim hosted CI, physical device or signed upgrade success without evidence.

## Release title

`BudgetBuddy v2.1.2 — Simplicity & Performance Update`

## Release description (draft; publish only verified claims)

BudgetBuddy v2.1.2 focuses on the everyday finance experience: recording transactions, scanning receipts, monitoring balances and choosing the tools you actually need. Mobile stays focused on daily finance while Desktop and Web offer a richer workspace. Your financial data remains local-first, with optional synchronization.

### Highlights (retain only completed items)

- **Customize your experience:** Recommended feature defaults differ by platform, and supported optional features can be enabled or disabled individually.
- **Simpler navigation and Settings:** Daily actions are easier to find, with less clutter from unused tools.
- **Receipt-first capture:** Launch receipt scanning directly from Home when enabled, with existing review and validation safeguards.
- **Faster startup:** Optional analytics, AI and other work are initialized only when needed. Insert verified device-specific results if available.
- **Smaller Android distribution:** Insert measured size reduction and actual ABI artifact options only after verification.
- **Preserved data and preferences:** Disabling a feature does not delete financial data. Existing configurations are retained on upgrade according to verified migration behavior.

### Upgrade notes

- Android 14 or newer is required; Android 16 is the primary target. No new legacy OS or iOS support is promised.
- Back up data before updating. Use the artifact appropriate for your device ABI and existing signing channel. Do not uninstall a previous app simply to bypass a signing mismatch without first protecting data and verifying restore.
- Existing configured sync, model files and financial obligations should be preserved; confirm actual verified behavior before publishing this statement.
- New installs use platform-specific recommended defaults. Sync and downloadable models still require explicit setup. Optional feature controls do not imply every platform supports every capability.
- SQLite schema and sync protocol: fill in confirmed values. No schema change is planned.

### Performance and verification

Replace this section with actual comparable startup medians/p95, APK bytes and percentage changes, device/build/ABI conditions, test totals and remaining platform limitations. Separate same-ABI savings from universal-to-ARM64 reduction. Do not repeat historical 829 tests as candidate results.

## Version and publication policy

Proposed version: `2.1.2`. Build number: derive from actual released metadata and increment according to repository convention (historical build 20 suggests 21, but verify). Retain existing application ID, Android SDK policy and signing identity. If public compatibility or workflow changes become materially breaking, seek owner decision on patch versus minor/major scope. No automatic v2.2 roadmap change.

PR readiness requires verified local changes, accurate docs and approval to push. Publication readiness requires approved commit, CI and applicable distribution/owner QA gates. Keep release draft unpublished until authorized. No modifications to prior releases or tags.
