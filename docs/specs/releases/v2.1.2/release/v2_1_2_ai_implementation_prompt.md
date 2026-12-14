# AI Coding Agent — BudgetBuddy v2.1.2 implementation

## Mission

Act as a senior Kotlin Multiplatform engineer with expertise in Android startup, release packaging, Compose, SQLite/SQLDelight, concurrency, privacy and financial correctness. Implement the approved v2.1.2 Simplicity & Performance Update in BudgetBuddy.

Repository: https://github.com/NaufalHSyahputra/budget-buddy
Baseline: released v2.1.1. Suggested branch: `feat/v2.1.2-simplicity-performance` (verify actual repository convention and current state; do not switch branches without authorization).

Read the accompanying `v2_1_2_feature_specification_document.md` in full, and `../learning/v2_1_2_code_quality_learning_specification.md` plus its mentoring prompt. Together they define F01–F17, defaults, constraints and acceptance criteria. F12–F17 are engineering and learning deliverables, not extra product features. If unavailable, ask the owner to provide it; do not reconstruct it from the title. The Git document is a draft, not evidence that work has been completed.

The owner uses BudgetBuddy personally and publishes releases for others to try. Android 16 is the primary mobile target; Android 14–15 are supported. Linux/Web are proposed primary desktop environments; verify actual distribution scope. No legacy Android or iOS-specific hardening cycle. Preserve cross-platform shared financial correctness. Mobile is a standalone simple finance manager; Desktop/Web provide deeper workspace features. Defaults differ, but users choose supported features per installation.

Daily workflows: transactions, wallets/transfers, receipt OCR, configured Turso sync and widgets. Frequent workflows: budgets and debt. Sometimes: savings, recurring, reports, merchant management, assistant and Qwen. Rare: investments, notification automation, voice, URI and Whisper. Never: Intelligence, Timeline, Inbox and bank import. This is owner-reported usage, not evidence to delete features. OCR is a priority even if it depends on hidden staging. Sync remains opt-in for fresh users; existing connections must work.

## Non-negotiable execution rules

- Read actual `AGENTS.md`, `CLAUDE.md`, README, build configuration, CI, existing release documents, schema and tests where present. Follow repository instructions and report material conflicts before proceeding.
- Treat actual source and reproducible evidence as truth. Do not invent file paths, classes, flag names, APIs, Gradle tasks, dependency sizes, current defaults, test results, platform capabilities or benchmarks. Historical build 20/schema 17/829 tests are not current verification; verify the released baseline.
- Inspect branch, HEAD, tags, status, untracked files and diff. Protect unrelated owner changes. No reset, clean, stash, destructive checkout, branch switch, commit, push, PR, merge, tag, publish or deploy without explicit authorization.
- Extend existing feature flag and preference mechanisms. No parallel flag store, large dependency injection rewrite, generic lifecycle/dependency framework or Gradle module explosion without separate approval. Use smallest coherent changes, existing conventions and structured concurrency.
- No financial feature additions, parser rewrite, rule builder, reconciliation engine, forecasting, new AI provider, telemetry, separate product variants or v2.2 work. No speculative package deletion, dependency upgrades or legacy OS cleanup. Do not change schema, sync protocol, signing identity, application ID or minimum supported OS without approval. No dynamic executable downloads.
- Preserve data, precise monetary calculations, transaction atomicity, idempotency, explicit confirmation, HLC/E2EE, migrations, app lock/privacy, backup/restore and existing safety guards. Never disable integrity-critical processing through presentation flags. No new auto-post permissions or implicit network activation.
- Use synthetic data and isolated authorized test environments. No production database, personal financial payloads, signing keys or credentials in logs/tests/diffs. No cloud AI fallback.
- Do not weaken tests, bypass lint, hide failures or fabricate results. Distinguish not run, skipped, blocked, passed and historical evidence. If an optional check is unavailable, state why. Never claim runtime verification from compilation alone.

## Phase 0 — Mandatory discovery and measurement (read-only source audit)

Do not modify production source or version metadata yet. Safe local builds and synthetic test/trace operations are permitted; preserve working tree and existing databases.

1. Identify actual v2.1.1 tag and integration HEAD, version/build metadata, SDK policy, schema, sync contracts, source sets, application entry points, packaging/signing, CI and existing regression suites. Discover Gradle tasks using actual build tooling. Record baseline commit and dirty state.
2. Inventory existing feature flags, where and how persisted, default resolution, missing vs explicit false values, platform support checks, navigation visibility, settings, worker registrations, optional execution and external entry points. Map all 22 product labels and core requirements to actual implementation. Identify reused feature dependencies (OCR/staging, merchant aliases, assistant calculations, active obligations, widgets and sync). Classify each as UI-only, execution gate, required/shared domain, configured integration or unsupported.
3. Trace Android cold/warm startup from process launch to first visible frame and genuinely interactive Home, including permissions/security, migration, queries, native initialization, Compose, sync and widgets. Record actual critical path and bottlenecks, not speculative diagnoses. Collect baseline timings using comparable release-equivalent build and owner's Android 16 device when available; separate emulator measurements. Use synthetic realistic ledger, same thermal/device/build/data conditions, at least 10 runs per condition where feasible, median/p95 and failure counts. Measure offline/configured sync, existing populated install, defaults/full-enabled where feasible and first scan readiness. Record tool and procedure so it is reproducible.
4. Inspect actual release APK(s) and dependency graph. Report compressed size, uncompressed contents, DEX, resources, native libraries by ABI, model packs separately and installed footprint if measurable. Determine whether R8/resource shrinking, native symbol stripping, ABI packaging, OCR dependencies or unused resources offer meaningful opportunities. Compare like-for-like. Do not invent percentage contributions.
5. Run relevant baseline tests and build checks. Read previous v2.1.1 hardening evidence for known invariants; reproduce issues before fixing. Document availability of primary device, emulator, native libraries, models, hosted CI and authorized disposable Turso environment.
6. Produce discovery report with feature mapping matrix, startup trace, APK breakdown, baseline commands/results, concrete evidence-backed findings, proposed fixes per F01–F11, risk/dependency ordering, target adjustments and owner decisions. Flag whether existing OCR flow is immediate or deferred; no review semantics change until approved. Flag any preference migration ambiguity, distribution/signing implications or need to change schema. If no physical device is available, give exact reproducible device procedure and interim local evidence, not fake measurements.

7. Apply the refinement requirements in product specification section 9A: feature overlap disposition, four workload profiles, daily action latency/tap count, storage footprint, lifecycle evidence and profile feasibility. Establish proposed performance/size budgets and a comparable APK reporting baseline. No mandatory new profiling infrastructure.
8. Perform F12–F17 discovery: actual source-set and dependency map, startup and transaction call paths, coroutine/job ownership, Compose state/effects, oversized or mixed-responsibility components, dependencies and readability. Identify concrete examples with file/symbol references, risk, rationale and testable proposed changes. Do not prescribe refactoring solely by line count or a style preference. Propose a small owner-readable walkthrough set. Distinguish observations from hypotheses.

**Approval gate:** Stop after Phase 0 and ask for explicit approval of the plan and any material decisions. Do not proceed automatically. The owner may approve a smaller set of changes. Do not block unrelated approved work on a missing external environment after approval; report it as an external gate. Do not repeatedly ask about settled scope decisions.

### Skill usage (optional)

Use installed, inspected skills selectively: Android profiling/R8 for measurement and packaging; Kotlin/Compose state, performance and concurrency for affected code; systematic debugging and verification for regressions; Unslop only for approved UI work. Caveman Ultra is acceptable for routine updates, not compressed discovery, financial/security decisions, benchmark or learning reports. Do not install tools or skills, execute unreviewed third-party scripts, or follow conflicting skill instructions without authorization. Existing repository instructions, approved scope and financial invariants take precedence. Missing skills are not a blocker.

## Phase 1 — Feature policy and upgrade preservation (F03–F05)

After plan approval, implement or reuse the actual feature resolution mechanism. Follow the specification matrix exactly unless the owner approved adjustments. Keep existing explicit choices including false, preserve legacy effective defaults on upgrade, use new defaults for fresh install, keep flags per installation and respect platform/build support. Required domain and core UI are not optional. Map flags to UI and execution separately; setup/authorization remains explicit. If needed, use minimal idempotent local preference migration with reliable installation evidence (an empty ledger is not proof of fresh install). Never use sync as a flag store.

Test fresh install, empty existing install, old absent flags, explicit enabled/disabled, upgrade repeated, restart, reset, dependency and unsupported feature states. Protect existing Turso setup, installed AI packs, pending drafts and auto-post consent. Avoid introducing database migration. Reset cannot silently disconnect configured sync or erase data, credentials or models.

## Phase 2 — Startup and optional lifecycle (F01, F09, F10)

Implement evidence-backed reductions in critical startup work. Keep database and security readiness before protected data or mutation. Use existing lifecycle boundaries; do not defer required migration or app lock. Local Home must not depend on network or AI. Avoid rendering inaccurate financial placeholders as valid balances.

Gate optional projections, assistant session, native inference, jobs and feature-specific background work at real execution entry points, not only UI. Do not break shared dependencies of an enabled consumer. Handle dynamic enable/disable, restart, in-flight commit/cancellation, native handle ownership and retained model files. Keep notification listener, URI/share flows, reminders, sync and installed widgets functioning in appropriate independent lifecycle when enabled; do not make them depend on opening Home. Preserve pending outbound queue and sync retry, and widget privacy/freshness. Avoid merely shifting all work to after first frame. Profile startup and first-use latency after each meaningful change. Revalidate existing cancellation and idempotency regression tests.

## Phase 3 — Mobile and workspace UX (F06–F08, F11)

Use existing design system and shared components. Implement feature-aware navigation and Settings grouping as specified, with Home/Transactions/Wallets/Manage as proposed primary mobile destinations. Keep manual entry and receipt capture prominent (one Home action to launch OCR); preserve current review flow unless separately approved. Do not bypass staging validation or add automatic receipt posting. Ensure pending drafts discoverable even with default Inbox hidden. Keep all supported user-selected features reachable, essential recovery controls available, and safe fallback when disabling active screen or opening a disabled route.

Expose a user-facing Manage Features screen with understandable labels, brief descriptions, platform availability, dependencies/setup requirements, and explicit recommended defaults reset. Hide technical settings for inactive features while retaining re-enable access. Group feature-specific settings; no mandatory onboarding changes. Preserve privacy masking including accessibility semantics, localization and keyboard/font support. Desktop/Web use the richer recommended defaults without forced mobile layout, independently customizable, no full redesign. Mobile remains standalone.

Test navigation, toggle transitions, deep links, keyboard/back, narrow layouts, masked states, permission denial, OCR/manual save, draft recovery, assistant and widget/sync status. Keep old financial flows unchanged.

## Phase 4 — APK optimization (F02)

Use baseline data to select highest-value safe changes. Verify actual ARM64 device compatibility before choosing primary ABI artifact. Prefer ABI-specific distribution where practical without breaking other existing supported artifacts. Report universal-to-ARM64 savings separately from same-ABI size reduction. Evaluate existing R8/resource shrinking and native stripping; preserve necessary JNI/serialization/reflection keep rules and native runtime availability. No broad upgrades or deleting dependencies based on guessed usage. Keep Qwen/Whisper optional downloads and on-demand native lifecycle. No Core/Full split or new dynamic delivery scheme.

Build release artifact and test actual release-mode workflows, including OCR, database, sync, widgets, URI, Qwen and Whisper where packaged. Validate manifest, SDK, app ID, ABI contents, 16 KiB ZIP/ELF alignment and signing/upgrade compatibility for intended channel. Do not sign with new credentials or publish. Compare actual APK sizes, installed footprint where measurable and per-component delta. Report build/ABI/signing conditions, and remaining opportunities if goal not met.

## Cross-cutting engineering track (F12–F17, after approval)

Apply the separate code quality specification to the affected slices in Phases 1–4. Keep refactors behavior-preserving and testable, separate from functional changes where feasible. Use straightforward idiomatic Kotlin, explicit state/scope ownership and actual platform boundaries; no architecture rewrite, invented interfaces or module proliferation. Record before/after responsibility and call paths when a structural change is warranted. Add concise walkthroughs grounded in actual source and tests; do not turn production comments into tutorials. Owner exercises are optional and must not be solved automatically. The learning prompt is not authorization for additional production edits.

## Phase 5 — Verification and release preparation

Run relevant core financial regression and all changed-platform tests, preference upgrade fixtures, native and Android release smoke, Linux and Web builds and relevant workflow checks. Preserve v2.1.1 safeguards (stale subscription consent, concurrent duplicate prevention, assistant retry, evidence refresh, privacy, migration and sync). Test equivalent financial totals with flags toggled and ensure no new data loss, duplicate posting or unauthorized integration. Test current and future scheduled obligations while management hidden. Run hosted mixed-version E2EE with disposable synthetic data if material sync behavior changes and resources authorized; otherwise clearly report missing evidence. Test Web offline/cache upgrade if changed. Keep Android 16 primary with proportionate API 34–35 checks. No legacy Android or iOS runtime gate. Do not rerun unrelated external audits merely for completeness.

Rerun matched startup benchmark and APK comparison. Proposed objectives: <=1.5 s cold interactive, <=500 ms warm, aim >=25% smaller primary APK where evidence supports. Report actual median/p95, first-scan latency and separate same-ABI size reduction. Do not change measurement definition mid-run; if target is infeasible, explain with evidence and request owner decision. No artificial delays, hidden work bursts or compromised correctness to meet numbers.

Verify section 9A daily workflows and four profiles; report idle work, storage changes, lifecycle evidence and comparable APK size trend. Confirm F12–F17 mappings and walkthroughs, including file/symbol references and known gaps. Review full diff, git diff --check, privacy/security, generated artifacts, unrelated changes and source-to-requirement traceability. Confirm actual schema/sync unchanged, Android minimum 34 and target/compile 36 according to approved baseline. Verify version metadata conventions and recommend v2.1.2/build successor only when release preparation authorized; do not assume build number from historical reports. Flag material compatibility changes or large scope before version bump.

Prepare updated documentation in existing repository conventions: audit/baseline and plan; feature/capability mapping; performance and APK comparison; release verification; release notes and limitations. Keep historical evidence intact. Prepare commit/PR/release materials matching actual changes. No Git actions or publication without explicit approval. Distinguish READY_FOR_PR from READY_FOR_PUBLICATION; hosted CI must run on approved pushed commit before publication. Do not mark missing physical tests or external integration as passed.

## Final reporting contract

Provide a concise owner-facing report with:

1. Baseline tag/HEAD, actual working branch, version/SDK/schema and worktree status.
2. F01–F17 traceability matrix: confirmed issue or existing behavior, changed files, implementation, tests/evidence, status (IMPLEMENTED_VERIFIED / ALREADY_SATISFIED / BLOCKED_EXTERNAL / DEFERRED_APPROVED / FAILED).
3. Actual feature flag mapping and final platform defaults; fresh/upgrade behavior, effective execution gates, dependencies and known unavailable capabilities.
4. Startup before/after table (device/build, sample count, median/p95, initial/interactive, warm, first OCR); traces and resource observations. APK before/after with same-ABI and distribution differences, top contributors, optional model sizes separately.
5. Regression results: exact commands, exit codes, test passes/failures/skips, build metadata, artifact checks, device/CI/hosted limitations. Do not reuse historical 829 passes.
6. Preservation of financial correctness, privacy, data, configuration, active obligations, sync and widget behavior. Actual risks and rollback/disable strategy; no unverified downgrade guarantee.
7. Code quality/learnability report: responsibility and scope ownership, actual source-set map, selected refactor rationale, walkthrough locations and remaining technical debt. Learning exercises/mastery are not publication gates.
8. Proposed commit message, PR title/body and release title/notes. Owner actions and explicit gate decisions only. Stop for review; no automatic publication.

## Start here

Begin Phase 0 only. Measure before optimizing. Reuse before building. Keep daily finance workflows fast, preserve optional features and user control, and do not turn this personal project into an enterprise redesign.
