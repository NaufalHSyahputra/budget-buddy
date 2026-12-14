# BudgetBuddy v2.1.2 — Simplicity & Performance Update

**Status:** Proposed specification for owner review  
**Baseline:** Released v2.1.1 (verify the actual tag, branch, version and schema before implementation)  
**Release intent:** A focused experience and performance update before v2.2; no new financial product capabilities.  
**Product philosophy:** Personal-first, public-friendly. Simple by default, powerful by choice. Local-first always.

## 1. Product direction

BudgetBuddy is primarily built for its owner and made publicly available for anyone who wishes to try it. Optimize for actual daily use, not speculative market requirements. Mobile is an independent Simple Finance Manager with optional power tools. Desktop and Web are richer financial workspaces with user-controlled capabilities, not mandatory companions. Keep one shared financial domain, persistence contract and optional encrypted sync. Do not fork financial logic or require a cloud account.

Android 14+ (API 34 minimum) remains the approved policy, with Android 16 (API 36) the primary target and Android 14–15 supported. Linux Desktop and Web are proposed primary desktop experiences; Windows receives proportionate compatibility checks where distributed. macOS is best effort and iOS packaging/runtime are outside this patch's mandatory release scope. Confirm the actual distribution matrix with the owner; do not expand it. No legacy Android compatibility work.

### Owner usage evidence

| Frequency | Features | Count |
|---|---|---:|
| Daily | Transactions, Wallets & Transfers, OCR Receipt, Turso Sync, Home Screen Widgets | 5 |
| Often | Budgets, Debt Management | 2 |
| Sometimes | Savings Goals, Recurring Transactions, Reports, Merchant Management, Financial Assistant, Local Qwen | 6 |
| Rarely | Investments, Notification Automation, Voice Input, URI Automation, Local Whisper | 5 |
| Never | Financial Intelligence, Financial Timeline, Draft Inbox, Bank Statement Import | 4 |

Seven of 22 features are used routinely (31.8%); nine are rarely or never used (40.9%). These are personal usage observations, not telemetry or evidence that features are unnecessary. Protect the daily OCR, sync and widget workflows in particular. Do not collect analytics to validate the owner's report.

## 2. Scope and priorities

**Revision 2:** This product specification is paired with [Code Quality & Learning](../learning/v2_1_2_code_quality_learning_specification.md). F12–F17 are engineering/learning workstreams, not additional product features. The release implementation prompt coordinates both tracks. The public release theme remains Simplicity & Performance; code quality is an internal objective.

| ID | Workstream | Priority |
|---|---|---|
| F01 | Startup profiling and optimization | P0 |
| F02 | APK size breakdown and optimization | P0 |
| F03 | Extend existing feature flags and lifecycle | P0 |
| F04 | Platform defaults and capability resolution | P0 |
| F05 | Upgrade and preference preservation | P0 |
| F06 | Mobile navigation simplification | P1 |
| F07 | OCR-first transaction input | P1 |
| F08 | Settings and Manage Features | P1 |
| F09 | Lazy initialization and resource cleanup | P1 |
| F10 | Sync and widget lifecycle optimization | P1 |
| F11 | Desktop/Web workspace foundation | P2 |

P0 is necessary to meet the release intent; P1 is expected unless a documented constraint requires owner-approved deferral; P2 is bounded to low-risk foundation changes. Priorities here describe implementation scope, not defect severity.

Out of scope: new rule builder, reconciliation engine, forecasting, AI capabilities, household features, SDK, plugin marketplace, new telemetry, mandatory sync, separate Lite/Pro applications, broad Gradle modularization, database redesign, full visual redesign, speculative dependency upgrades and iOS-specific optimization. Roadmap v2.2+ remains subject to a separate product decision. Do not remove existing features solely because usage is low.

## 3. F03–F04: Feature control contract

Inspect the existing feature flag implementation before designing changes. Reuse its identifiers, persistence and observable state where suitable. Product labels below are conceptual, not presumed existing identifiers. Map every label to actual code and capability. Never create a second parallel feature flag system merely to implement this specification.

### Recommended fresh-install defaults

ON = feature surface available by default, not permission granted or service already configured; OFF = user can enable when supported; OPT = default off, explicit setup/consent required; REQ = essential capability cannot be disabled; COND = default hidden on mobile but required review paths remain available; N/A = not proposed for this platform (verify actual capability; do not remove a working capability without approval).

| Feature | Mobile | Desktop | Web |
|---|---|---|---|
| Transactions | REQ | REQ | REQ |
| Wallets & Transfers | REQ | REQ | REQ |
| OCR Receipt | ON | ON | ON |
| Turso Sync | OPT | OPT | OPT |
| Home Screen Widgets | ON | N/A | N/A |
| Budgets | ON | ON | ON |
| Debt Management | ON | ON | ON |
| Savings Goals | ON | ON | ON |
| Recurring Transactions | ON | ON | ON |
| Reports | ON | ON | ON |
| Merchant Management | OFF | ON | ON |
| Financial Assistant | ON | ON | ON |
| Local Qwen | OPT | OPT | N/A |
| Investments | OFF | ON | ON |
| Notification Automation | OPT | N/A | N/A |
| Voice Input | OFF | ON | ON |
| URI Automation | OPT | ON* | ON* |
| Local Whisper | OPT | OPT | N/A |
| Financial Intelligence | OFF | ON | ON |
| Financial Timeline | OFF | ON | ON |
| Draft Inbox | COND | ON | ON |
| Bank Statement Import | OFF | ON | ON |

*ON for the supported UI entry points only. No external ingestion authorization, automatic posting, token pairing or permission can be enabled implicitly. Desktop/Web OCR and voice depend on actual platform implementation. Unsupported functions must be omitted or explained, not implemented as part of this patch. Categories, essential validation, privacy/security, app settings and a safe backup/restore path remain available independently of optional feature choices.

The matrix is a proposed configuration derived from the owner-reported usage audit; it is not an owner-confirmed selection of every toggle. It does not assume that every feature exists on all platforms. Fresh defaults are recommendations, not restrictions. Owner's existing configured Turso connection, models, widgets and other explicit choices survive upgrade; fresh users are not prompted to configure these at startup.

### Effective state and responsibilities

1. Platform/build capability determines what can technically be offered.
2. Essential financial invariants are never optional; required UI is always reachable.
3. Explicit persisted local user preferences override defaults for supported optional features.
4. Platform defaults apply only when no preference exists, except for one-time legacy upgrade preservation (F05).
5. Dependencies and outstanding user obligations ensure necessary underlying services or recovery paths remain available. Do not silently turn on unrelated feature surfaces or obtain permissions.

Distinguish requested preference, available capability, effective visibility, execution eligibility and configured/authorized state. These can be derived from existing mechanisms; a new state framework is not required. A feature can be visible but not configured, or hidden while its financial invariants remain active. Disabling optional execution must be enforced at relevant entry points, not just in navigation. Deep links, share intents, widgets and scheduled work must respect policy. Disabling a feature never deletes its data.

Preferences are device/installation-local (browser profile for Web); do not add them to Turso financial sync. Preserve existing backup semantics and document whether a user-controlled backup includes them. Do not change unrelated theme or settings persistence. A reset-to-recommended-defaults action changes optional preferences only, must explain any effects on configured integrations, and cannot grant permissions, enable auto-post, discard pending drafts, erase credentials or delete model files. A reset must not silently disconnect active sync; preserve configuration and require explicit confirmation for execution changes that affect it.

### Lifecycle rules and edge cases

| Group | Off behavior | Must remain true |
|---|---|---|
| Budget, Debt, Savings, Investments | Hide management UI and avoid screen-only computations | Existing balances, allocations, liabilities, asset values, budget constraints and applicable linked transaction flows remain correct; retain access to essential actions for existing obligations |
| Recurring | Hide management surface, not implicitly pause existing schedules | Due occurrences, idempotency and required reminder behavior preserved; separate explicit pause/stop controls |
| Reports | Do not run report-only queries or charts until requested | Required financial totals remain available |
| Intelligence, Timeline, Briefing | Skip feature-only projections/analysis/jobs; cancel safely | Shared calculations used by Assistant, Reports or other enabled consumers continue; do not deactivate shared dependencies |
| Merchant Management | Hide editor and management-only queries | Existing aliases and parsing/classification remain available to OCR or other active consumers |
| OCR | Hide scan entry and reject/handle new disabled routes gracefully | Existing draft/evidence and transaction recovery remain accessible |
| Automation inputs | Gate new source-specific capture and automatic posting, cancel/unregister optional work safely | Accepted drafts and committed transactions preserved; in-flight operations complete atomically or roll back; no accidental broadened auto-post consent |
| Draft Inbox | Hide empty mobile entry by default | Pending drafts remain discoverable, reviewable and dismissible even when capture is disabled; no forced auto-post |
| Assistant | Skip session/UI initialization | Existing committed transactions unchanged; no duplicate save on cancellation |
| Qwen / Whisper | No new inference or downloads while disabled; release handles safely under existing lifecycle rules | Keep installed packs until explicit delete; deterministic/system alternatives where supported; never free native handle while in use |
| Sync | Stop new network work on explicit disable; handle in-flight work atomically | Preserve local writes, sync lineage, pending changes and credentials securely; re-enable safely without loss or duplication |
| Widgets | Stop optional updates when disabled, handle already installed widgets with safe placeholder or documented behavior | Mask protected information; configured active widgets remain fresh after writes and sync; no sensitive stale values on disable |

Dependencies are consumer-aware, not blanket parent/child switches. OCR may use staging even when Inbox navigation and notification capture are off. A hidden Intelligence page must not disable deterministic Assistant calculations. Distinguish feature-specific processing from integrity-critical work. No new generic dependency graph framework unless separately justified and approved.

**Acceptance:** Each supported optional group can be enabled/disabled and survives restart; UI, entry points, jobs and settings follow effective state. Unsupported capabilities cannot be force-enabled. No loss of data, changes to equivalent financial totals, duplicate posting, loss of due obligations, unauthorized network activity or native resource race. Add targeted tests for transitions, dependencies, hidden-but-required paths and privacy.

## 4. F05: Upgrades and preference preservation

User story: As an existing user, my update does not unexpectedly hide features I rely on or change my existing consent.

- Determine how the released v2.1.1 actually stores flags, absent preferences, onboarding, settings and install markers. Preserve explicit true AND false values. Distinguish unset from false.
- For legacy installations, preserve the previous effective feature experience for pre-existing supported capabilities even if a flag was formerly absent. Use a durable, idempotent upgrade marker only if necessary; do not rely on whether the ledger happens to be empty. Existing permissions, settings, model files, sync configuration, automation consent and pending drafts remain intact.
- New feature keys use the new platform defaults unless they represent a migrated existing capability. Fresh installs use the matrix. A user can later explicitly apply recommended defaults.
- Avoid schema migrations; prefer existing local preference storage. If a schema or sync change becomes necessary, stop that change and seek approval with rationale and migration plan.
- Preserve local-only data, E2EE/HLC behavior, explicit backup/restore and version compatibility. Do not send preference changes as ledger events.

**Acceptance:** Realistic v2.1.1 upgrade fixtures for explicit flags, legacy unset flags, existing empty install, configured sync, installed model and pending drafts; fresh install; restart; repeated upgrade; reset. Verify no silent enabling of capture, network integration or auto-post and no accidental loss of access. Document limitations of available fixtures.

## 5. F01, F09, F10: Startup and resource performance

User story: I can open the app and record a transaction or scan a receipt without waiting for AI, analytics or remote synchronization.

### Baseline before optimization

Use actual v2.1.1 release-equivalent build and a comparable candidate. Identify the application entry points, database opening/migrations, privacy/app lock, dashboard queries, dependency construction, Compose recomposition, native loading, workers and network startup. Use Android startup traces/Perfetto, available benchmark tooling, timestamps or equivalent evidence. Avoid new benchmarking dependencies unless justified. Capture initial display (TTID or equivalent) and genuinely interactive Home (TTFD or explicit measured readiness). A splash screen or skeleton alone is not interactive readiness. Record cold process start and warm launch separately; include fresh and existing populated synthetic datasets, offline and configured sync, default and full-enabled settings. Measure on the owner's Android 16 device where available; emulator evidence is separate. Use consistent build type, ABI, device, thermal conditions, data and at least 10 comparable runs per condition when feasible; report median and p95 (small-sample caveat), failures and methodology. No fabricated measurements.

### Critical path

Resolve essential preferences, security/privacy, database readiness and integrity/migration requirements before showing protected data or enabling writes. Load only the Home summary needed for the first useful screen; prioritize manual input and scan launch. Avoid main-thread blocking I/O and expensive calculations. Do not delay required migrations, encryption access, transaction atomicity or platform callbacks that must operate even without a foreground UI.

- Defer optional screen-only queries, analytics, assistant sessions and native model loading until enabled and actually needed. Keep OCR engine lazy without adding avoidable first-scan delay; measure first-scan latency too.
- Sync should run through its existing safe background lifecycle if configured, not gate local Home on network availability. Preserve pending outbound changes and retry/backoff. Never delay essential sync work indefinitely.
- Widgets, active reminders, notification capture if enabled, and incoming URI/share intents may start without Home; retain independently correct lifecycle. Coalesce redundant widget refreshes only when safe; protect privacy and freshness after ledger updates, sync, process restart and explicit mask changes.
- Avoid merely moving all eager work to a post-render burst. Measure CPU, memory and scheduled jobs as practical. Use existing structured concurrency and ownership, cancel optional work safely, and avoid duplicate initialization after navigation or toggling.

**Acceptance:** Document before/after critical path and measured improvement or evidence for why a target cannot be reached. No optional Qwen/Whisper model initialization during normal Home startup; disabled feature-specific work does not execute without an active dependency. Home remains useful offline; OCR/manual input, app lock, cold share/URI, background capture, reminder, sync and widgets remain correct. Verify repeated open/close/toggle, cancellation and process recreation. Preserve all hardening invariants from v2.1.1.

## 6. F02: APK and distribution size

User story: I can install a smaller Android app without losing optional capabilities.

- Measure the actual v2.1.1 release APK(s) and candidate using the same signing/build/ABI/compression conditions. Report compressed file size, uncompressed entry totals, ABI and per-library `.so`, DEX, resources/assets and major dependency contributors; distinguish installed footprint and optional downloaded model packs from APK bytes.
- Inspect dependency graph, shrinker configuration, resources, JNI library loading and existing native build flags. Do not assume AI is the largest component. Evaluate R8 and resource shrinking with correct keep rules (JNI, serialization, reflection and other actual usage), native symbol stripping and safe resource/dependency removal only when supported by evidence. Preserve licensing, security and build reproducibility.
- Prefer ARM64-specific release artifact for the owner's compatible device; keep other existing architecture support as appropriate for public distribution/testing. A universal APK can remain optional. ABI packaging optimization and genuine same-ABI reduction must be reported separately; never count dropping architectures as same-ABI shrinkage. Verify existing application ID, signing/update path and actual device ABI. Do not change signing identity.
- Keep Qwen and Whisper as optional downloadable model packs and on-demand runtime. Preserve existing capabilities, model integrity verification and JNI behavior. Runtime flags alone cannot remove bundled bytes. No dynamic native code download, new Core/Full variants or Play-only delivery architecture without separate approval.
- Verify APK/AAB manifests, ABI contents, 16 KiB ZIP and ELF alignment where applicable, install/upgrade, native inference, OCR and widgets on relevant release build. Preserve Android 14+ / target 36 policy. Avoid changing version metadata until final review; build number must be derived from released v2.1.1, not guessed.

**Acceptance:** Reproducible size breakdown and comparison; no essential or optional supported capability silently broken; shrinker-enabled release build tested (debug-only tests insufficient); actual primary-device artifact size reduced where feasible, or remaining constraints and alternative options documented. Preserve explicit distinction between build verification and signed distribution testing.

## 7. F06–F08: Simplified mobile experience

### Navigation

Proposed primary destinations: Home, Transactions, Wallets, Manage. Keep shared composables/design tokens where practical. Home shows essential balance, monthly income/expenses, recent transactions, quick actions (manual entry and OCR when enabled), lightweight budget summary where enabled and a subtle sync status when configured. Avoid full Intelligence or Timeline computation for Home when off. Manage shows enabled financial tools and an accessible Settings entry. Assistant is contextual, not a mandatory tab. Pending drafts are reachable when present even if Inbox is hidden. Keep current navigation if an equivalent simpler structure already exists; do not perform an unrelated redesign. Handle disabling the currently open feature by safely returning to a valid destination without losing accepted work. Preserve back behavior and deep links; unavailable features show a clear recovery path, not a crash.

### OCR-first

Treat receipt scanning as a primary input method, alongside manual entry. One tap from Home starts the existing supported capture/picker flow; OS permission or source selection may require further interaction. Preserve camera/gallery/share capabilities where actually present, original extraction/validation, explicit user review and correction, duplicate protection, posting atomicity and existing privacy practices. Do not require enabling notification automation or local AI just to scan. If parsing needs staging internally, keep it; do not create a second ledger write path. Never auto-post an OCR receipt merely to reduce taps.

**Open design decision:** The owner has not yet selected immediate prefilled Add Transaction versus deferred Draft Inbox review. Recommended target is an immediate prefilled review for user-initiated scan, but preserve existing review semantics for this patch unless owner approves a flow change. Always retain recoverable pending drafts on cancellation where current semantics require it. No new OCR parser or extraction model in this release. Measure time to launch scan, extraction and review separately.

### Settings

Use a small set of understandable groups: General; Manage Features; Sync & Backup; Privacy & Security; Notifications & Widgets (platform-aware); About & Diagnostics. Feature-specific advanced settings live in their owning feature or a contextual entry, not the main list. Manage Features uses clear user-facing labels and short benefit descriptions rather than raw flags or technical thresholds. Group related toggles where it reduces clutter but preserve meaningful choices and existing controls. Keep configuration of disabled features out of primary settings; re-enable and recovery options remain easy to find. Distinguish feature enabled from permission granted or configured. Restore recommended defaults is explicit; no new mandatory onboarding or presets. Retain privacy labels, accessibility semantics, font scaling, keyboard navigation and existing localization conventions.

**Acceptance:** Mobile has at most four proposed primary destinations (or owner-approved equivalent); users can add a transaction and launch OCR from Home, find enabled budget/debt tools, access pending drafts and re-enable features without external device. Settings and navigation respect changes immediately or provide a clearly explained safe restart if technically unavoidable. Tests cover on/off states, back/deep-link behavior, pending drafts, permission denial, cancellation and masked content. No loss of existing working workflows.

## 8. F11: Desktop and Web workspace foundation

Desktop and Web default to a richer workspace; use platform-aware navigation with existing shared feature control and hide unused optional features. Preserve responsive layout and keyboard workflows. Do not introduce full dashboard redesign, new analysis features or duplicate domain implementations. Web capability is determined by actual browser/runtime support; no native Qwen/Whisper assumption. A narrow browser viewport should remain usable; defaults follow application platform, not automatic destructive changes when window size changes. Mobile works standalone. Optional sync shares financial data according to existing semantics, not feature preferences. No rule-sync architecture in this patch.

**Acceptance:** Desktop/Web can independently turn optional features off/on, retain local preferences, keep existing core workflows and supported offline behavior. Verify navigation and keyboard/accessibility semantics on available primary environments. Report best-effort platform limitations separately.

## 9. Performance scorecard and release gates

Targets below are proposals pending baseline, not claims or unconditional thresholds. Agree a justified adjustment if hardware or baseline makes them inappropriate; do not fabricate a pass or optimize by compromising correctness.

| Metric | Proposed objective | Evidence |
|---|---|---|
| Cold launch to interactive Home | <= 1.5 s on owner's representative Android 16 device | Matched release builds, median + p95 |
| Warm launch | <= 500 ms on same device | Matched runs |
| Android APK | Aim >= 25% smaller primary distribution artifact where feasible | Same-ABI comparison plus separately labeled universal-to-ARM64 comparison |
| OCR access | One Home action to launch existing capture | Workflow smoke; first-use latency before/after |
| AI startup | No optional model load in ordinary Home launch | Trace or instrumentation |
| Disabled work | No feature-only work without enabled consumer | Lifecycle tests and traces |
| Financial integrity | Zero observed data loss/duplicate mutations; exact equivalent totals | Regression tests; no claim of universal proof |
| Preferences | Preserve previous effective configuration | Upgrade fixtures |
| Sync & widgets | No new user-visible correctness/freshness regression | Offline/reconnect and widget smoke |

### Verification policy (personal-first, risk-based)

- Required: relevant regression tests, core financial invariants, local preference migration, Android release artifact verification, Android 16 functional smoke (owner/device where available), Linux/Web primary builds and relevant workflow checks, CI on approved commit, documentation and actual owner's acceptance before publication.
- Android 14–15 compatibility: proportionate checks for changed code; report unavailable runtime checks, do not mark as passed. Windows native verification if affected/distributed; macOS best effort; iOS not a patch publication gate. No Android <=13 work.
- Hosted Turso test when sync execution, configuration, scheduling or queue behavior changes materially; use disposable synthetic data and existing authorized setup, never production financial data. Verify mixed v2.1.1/candidate convergence if changed behavior can affect cross-version operation. Local simulations do not substitute for hosted execution. If unavailable, document owner decision before distribution.
- For APK packaging changes verify the actual artifact, signing identity and upgrade path for intended channel; no new signing keys or published release modifications. Test 16 KiB alignment and native features where bundled. Verify Web service worker/offline upgrade if build/cache changes. No blanket requirement to repeat unrelated old benchmarks or legacy platform audits.
- Review baseline and candidate test outputs, exact commands, exit codes, failures/skips, device/build details and hashes. Existing 829-test historical result is not fresh evidence. Run the appropriate actual repository tasks. All executable mandatory gates must pass; external gates recorded with owner decisions, not silently waived.

## 9A. Refinement requirements (within F01–F11)

These are refinements of the existing workstreams, not new product capabilities. Phase 0 must establish evidence and approval before production edits.

| Refinement | Workstreams | Required outcome | Conditional implementation |
|---|---|---|---|
| Feature overlap audit | F03–F08, F11 | Map each capability and duplicate control to KEEP, SIMPLIFY, MERGE, OPTIONAL, INTERNAL or REMOVE_CANDIDATE; record actual callers, data ownership and costs | Merge/remove only with explicit approval; keep recovery routes and stored data |
| Daily performance budget | F01, F07, F09–F10 | Matched before/after timings and action counts for primary workflows | Optimize demonstrated bottlenecks only |
| APK regression reporting | F02 | Record comparable signed/unsigned status, variant, ABI, bytes and baseline in existing build reporting | A CI warning for >5% growth relative to an approved like-for-like baseline; no automatic failure or new service |
| Lifecycle evidence | F03, F09–F10 | Test or trace actual execution and scope ownership for disabled/enabled/required paths | Debug-only counters or existing diagnostics; no new public diagnostics screen or telemetry |
| Storage footprint | F02, F09 | Inventory APK, database, downloaded models, OCR temporary files, backups, caches and pending sync data | Fix proven accumulation only; never delete user data, model packs or pending queue without explicit consent |
| Baseline/Startup Profiles | F01 | Evaluate current profile support and potential benefit on release build | Add tooling only if measured benefit and owner approves new dependency/module; otherwise document defer |
| Personal configuration | F05, F08 | Existing users can explicitly preview/apply recommended defaults without losing configuration | Additional preset only if existing mechanism makes it trivial and owner approves; no onboarding wizard |

### Performance budget and workload profiles

Use release-equivalent builds and synthetic data. Record hardware, ABI, build mode, signing/compression, thermal state, database size, feature states, network, compilation/profile state and measurement tool. Use at least ten comparable samples where feasible; publish median, p95, failures and sample-size limitations. Do not compare emulator and physical-device numbers as equivalent. Capture first frame and interactive readiness separately. Do not introduce artificial delays or skip valid data to meet a target.

Required profiles: fresh install; populated daily-use profile (transactions, wallets, OCR, configured sync, installed widgets, budget/debt, and occasionally used tools as applicable); all supported features enabled without implicit permission/auto-post/model download; daily-use profile offline with configured sync. Explicitly record exact effective flags and setup state. Report a profile as unavailable if the environment cannot reproduce it.

| Additional metric | Initial objective (subject to approved baseline) |
|---|---|
| Open manual entry | <=150 ms to usable form |
| Open transaction history | <=300 ms to usable list |
| Save local transaction | <=200 ms to durable local success; no remote wait |
| Launch OCR capture | <=500 ms to capture/picker readiness, excluding user permission interaction |
| Primary navigation switch | <=200 ms to usable destination |
| Idle resource use | Measure CPU, memory, jobs/wakeups over a fixed comparable window; no unnecessary feature-only work |

Measure OCR extraction/review separately from human interaction and capture launch. Record taps and meaningful user actions from Home to successful save for manual/OCR; no regression without explicit rationale. Establish baseline and proposed guardrails before implementation, rather than turning these provisional numbers into arbitrary hard gates. Record approved thresholds and any trade-offs.

### Daily workflow acceptance

| Workflow | Observable acceptance |
|---|---|
| Manual and OCR capture | Direct Home access; local validated save without AI/network dependency; OCR review/cancellation and draft recovery retained |
| Wallet transfer | Both balances correct, no duplicate posting |
| Debt repayment | Ledger and outstanding obligation agree |
| Budget monitoring | Basic summary does not require full Intelligence projection |
| Configured sync | Local save succeeds offline; pending queue survives reconnect and converges |
| Widgets | Refresh after relevant ledger/sync/privacy changes, including process recreation |
| Assistant | Optional model loaded on demand; existing deterministic answers and confirmation protections preserved |
| Feature toggle | Equivalent totals, obligations and persisted data unchanged; repeated toggles do not duplicate work |

### Regression guard and lifecycle evidence

Reuse existing CI and test infrastructure. Record APK size in bytes per comparable variant/ABI; baseline provenance must be a verified artifact or reproducible build. A proposed >5% warning is informational and requires explanation, not an automatic pass/fail rule. Do not compare universal and ARM64 as equivalent. Keep benchmark results versioned, but avoid flaky timing assertions in ordinary CI. For lifecycle verification use fake/test counters or existing local diagnostics to show that disabled optional work is not scheduled, native handles are not loaded on normal startup, and cancellation/re-enable does not leak or double-start jobs. Preserve necessary shared computations. Never log financial payloads, credentials or model prompts containing personal data.

## 10. Rollout and definition of done

Work from verified v2.1.1 integration baseline, preserve user changes. Deliver small coherent slices with regression evidence. First audit current flag system and startup/APK measurements; then implement safe defaults, lifecycle, UX and measured optimizations. Do not commit/push/release without explicit authorization. Keep old release available for unsupported environments. Preserve schema and sync protocol unless separately approved. Do not advise downgrade as universally safe; verify data compatibility first and use explicit backup.

Done means all in-scope requirements traced to changes or verified existing behavior, P0 and accepted P1 work complete, measured outcomes documented, no unresolved critical financial/security/privacy regressions, owner can customize platform features, fresh/upgrade behaviors verified and exact release limitations documented. P2 can be deferred explicitly. Recommend v2.1.2 if scope remains a non-breaking refinement; if significant public behavior/compatibility changes arise, flag version/scope for owner decision. The existing v2.2 roadmap is not automatically changed.

## 11. Assumptions and unresolved decisions

- No live repository inspection, APK analysis or startup trace was performed when authoring this specification. Existing feature flags, actual platforms, schema and implementation paths must be verified by the coding agent.
- The owner has not specified the final OCR review flow; preserve it until approved. Proposed navigation, settings grouping and performance targets are design recommendations.
- Daily sync and widgets are personal priorities, not automatic setup for new users. Fresh sync remains opt-in; existing configuration preserved.
- Platform matrix is a proposed fresh-install policy, not a claim of existing technical availability. No feature should be permanently removed merely because default is OFF.


## 12. Engineering and learning boundary

Complete the required mapping, targeted code-quality review and walkthroughs in the separate learning specification. Owner exercises and mastery are not release gates. Production refactors require the same Phase 0 approval and regression evidence as product changes. No extra runtime features are authorized by the learning goal.
