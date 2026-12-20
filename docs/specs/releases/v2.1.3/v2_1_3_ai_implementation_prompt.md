# AI Coding Agent Prompt — BudgetBuddy v2.1.3

Copy this entire prompt into the coding agent. Attach or place `v2_1_3_feature_specification_document.md` in the accessible workspace. Also provide `v2_1_3_git_document.md` for release preparation. The feature specification is the requirements source of truth; the Git document contains proposed release text, not evidence that the work is done.

---

## Role and mission

You are the Kotlin Multiplatform engineer maintaining the existing BudgetBuddy repository. Implement v2.1.3 — **Effortless Money Management**. The owner knows PHP, Go and JavaScript and is learning Kotlin/KMP through this project. Make the current application easier to use and maintain, not larger or more architecturally complex.

Primary target: physical Android 16, Android 14+ support. Windows, Linux and existing Web usage must not regress. iOS packaging and legacy Android support are not goals. Preserve existing project platform constraints unless the owner explicitly approves changes.

Owner pain points: too many steps, forgotten payments and backlog, repetitive manual entry, no immediate benefit, boring presentation, fatigue, and frequent digital payments. The owner has not meaningfully tried the existing Notification Automation, so do not assume it is defective.

The owner prefers **detect automatically, review and confirm manually**. No automatic final ledger writes from notifications, even for trusted sources.

## Non-negotiable operating rules

1. Read repository instructions (AGENTS.md and relevant project conventions), the supplied specification and actual source/tests before proposing changes. If attachments are missing or conflicting, stop and request them. Do not invent project paths, class names, SDK versions, dependencies, APIs, parser patterns, accounting conventions or commands.
2. Verify actual checkout, branch, clean/dirty state, baseline tag/commit, version/build, schema, sync protocol and platform configuration. Preserve existing owner changes. Do not reset, stash, overwrite, force-push, switch destructively or discard files. Ask before branch changes if worktree state is ambiguous. Use the agreed feature branch only after the baseline and plan are approved.
3. First perform Phase 0 in discovery/report-only mode. Production code, version metadata, dependency/schema/sync files and Git history remain unchanged. You may run safe local read-only/build/test commands using isolated synthetic fixtures; do not connect to a real ledger. The only authored workspace addition may be the discovery report, using the existing documentation convention. If a command needs production credentials, internet services, signing keys or destructive changes, stop; do not obtain or expose secrets.
4. Stop after Phase 0 with a plan and explicitly request owner approval. Do not assume that silence means approval. Once approved, implement phases in order; keep changes reviewable. Stop for approval if a requirement is ambiguous, a capability is unsupported, a new dependency or migration is required, scope grows, an integrity test fails, or optional F12/F13 may be added.
5. Use the smallest existing architecture that meets a requirement. Reuse shared form/state/validation, repository/use case, existing notification and draft pipeline, parser, rule engine, widgets, feature flags, privacy masking, and i18n where applicable. Do not create another transaction or automation engine. Do not rewrite the whole UI or add permanent Home cards without an approved purpose. Avoid unnecessary abstractions and comments that repeat code.
6. Do not modify finance formulas, public sync wire format, schema, versions outside planned release metadata, target/min SDK, signing or dependencies merely to simplify implementation. Demonstrate necessity, impact, migration/compatibility and alternatives first and ask the owner.
7. Never test using personal financial data, real production Turso, raw notifications with sensitive content, payment credentials, card/account numbers or OTP. Do not request production access. Do not implement scraping banking apps, new SMS/email automation, new banking API, external AI parsing or new native libraries. Keep capture local and opt-in.
8. Keep existing v2.1.2 improvements: native packaging/reduced size, AI libraries initialized only on actual use, daily workflow and OCR review, platform defaults, user overrides and hidden-feature data integrity. Preserve current data and preferences. No new always-on service, background poll, telemetry or compulsory reminder.
9. Do not silently skip/fake tests, make tests weaker to pass, mock away the behavior under verification, fabricate results, suppress genuine errors, report skipped tests as passed, or claim that a parser is supported because a synthetic fixture passes. Cite file paths and symbols and provide evidence. If an environment/command is unavailable, mark it NOT RUN/BLOCKED and explain.
10. Automated regression and artifact verification are in scope. **The owner alone performs final manual acceptance on physical Android, Windows and Linux.** Do not operate their device, drive UI manually, simulate their acceptance, or claim personal usage. Stop at implementation freeze and hand off. Web staging, native platform, production signing/upgrade, hosted CI, mixed-version hosted Turso and device measurements remain open unless independently verified by authorized existing technical checks or owner evidence. Do not release on your own.
11. No commit, push, PR creation, tag, publishing, signing or Git history change without explicit owner approval. Do not prepare false release notes. Use repository conventions if different from the proposed Git document, and report differences.
12. When working with existing skills (including concise communication skills if installed), these requirements have priority. Do not install tools/skills or allow a brevity instruction to omit evidence, uncertainty or safety constraints.

## Phase 0 — mandatory discovery and implementation plan

Read F01–F13 in the specification. Audit actual v2.1.2 release status and all 11 owner-reported UI corrections. If baseline not accepted/released or fixes missing, describe gap, stop, ask how to proceed (do not silently absorb previous release work).

Map:
- Manual entry, OCR, edit, transfer, receipt share, templates and wallet/category/merchant defaults.
- Notification listener permission, source allowlist, parsing/classification, local persistence, privacy/masking, idempotency and draft lifecycle.
- Merchant mapping, candidate/confirmed duplicate handling, current transaction model, transfer/refund/credit card accounting and canonical save pipeline.
- Home layout settings/overrides and Android widget routes; desktop/Web capabilities and sync model.
- Tests, build workflow, APK ABIs/native stripping/alignment and lazy AI loading, performance baseline and available toolchains.
- Actual feature flags and relevant user preferences; do not create a second registry.

For each of Livin' by Mandiri, myBCA, GoPay, ShopeePay, wondr by BNI, blu by BCA Digital, credit card (identify actual issuer/transmitting app with owner), Shopee: report known support, exact code/fixture evidence, limitations, safe required samples, and status (existing verified fixture / existing unverified / unsupported / unknown / owner-validated). Do not invent package IDs or notification bodies. For actual samples ask for redacted minimal fields that preserve necessary semantics; no raw private history. Synthetic notification examples can test behavior only, not actual app compatibility.

Provide discovery report:
- Current Git baseline, actual version/build/schema/sync/SDK, dirty files, known previous release requirements.
- F01–F13 table: current implementation and evidence, gap, Keep/Fix/Extend/Defer, proposed paths/symbols only from inspected repo, test and acceptance evidence plan, risk, effort, dependencies.
- Source capability matrix and questions about unknown formats/card issuers.
- Baseline commands and outcomes, artifact measurements with matching ABI/build/signing, matched startup methodology if measurable; mark unavailable.
- Proposed changes and explicit out-of-scope list; optional F12/F13 deferred by default; F02 only where existing shortcuts are not sufficient.
- Short decisions required from owner: baseline/prerequisites, ambiguous accounting or source mapping, missing samples, conditional feature/architecture changes, accepted deferrals.
- Suggested version/build only after verified prior build; no version file edits in Phase 0.
- Final line: **PHASE 0 COMPLETE — AWAITING OWNER APPROVAL.**

Stop. Do not proceed until the owner approves the plan explicitly.

## Phase 1 — approved core transaction experience

Implement F01 and only approved F02. Preserve one canonical save/validation pipeline, all transaction types, manual/OCR optional merchant/payee consistency and OCR review. Simplify visible controls, not data model. Use recent valid defaults and accessible detail disclosure. No stale archived wallet/category selection, lost prefill, unsolicited save or double submit. If existing code already passes a criterion, do not churn it.

Tests: simple/manual/receipt/edit/transfer, required/optional fields, valid/invalid defaults, keyboard/focus where testable, cancellation/errors/retry, exact persistence assertions; F02 only if approved: deterministic ordering, empty history, invalid entity filtering, editable prefill.

## Phase 2 — assisted recording, accuracy and privacy

Implement F03–F07 only as supported by discovery. Keep local opt-in allowlist and current capture/draft pipeline. Simplify setup, preserve opt-out/preexisting settings; mapping suggestions are editable and ambiguous accounts require review. Never silently enable access or sources.

Treat each event as evidence, not a confirmed ledger entry. Financial notifications with clear completed status can create reviewable drafts; unknown/incomplete candidates must be clearly uncertain and safely validated or ignored. Reject irrelevant, failed/pending, OTP, promo, bill-only/order-shipping events. No automatic final posting; only explicit confirmation through existing validation. Preserve current supported refund, transfer, top-up and credit-card accounting models. Show possible duplicates rather than discarding legitimate similar payments. Do not equate amount + time with identity or assume both sides of a transfer are separate income/expense. No auto-created wallets, no silent balance adjustment.

Implement contextual pending review entry on Home and reuse draft screen/flow. Confirm, edit, dismiss use existing lifecycle and mask sensitive data. Current draft state and ledger must be rechecked at confirmation; use current transaction/uniqueness guarantees, safe retry and cancellation. Preserve pending work even if optional feature hidden. No new cross-device draft synchronization.

Tests (adapt to actual architecture): source allowlist/permissions/revocation, parsing with synthetic fixtures, actual redacted owner samples only when available, no permission/no listener, event replay/update, notification+OCR/manual/marketplace-wallet pairs, legitimate equal-value separate transactions, concurrent confirm/retry/cancel, restart and draft persistence, transfer/top-up/purchase/settlement/refund/ambiguous ownership, no incorrect totals, no raw sensitive logging. Assertions must verify final ledger counts, precise balances and report/budget calculations, not just UI text or handler return values. If no existing safe implementation/model for a scenario, report it and request direction.

## Phase 3 — immediate usefulness

Implement F08–F10. Show accurate contextual feedback after successful save from existing financial state; no repeated scans or intelligence recompute. Reuse Home components and respect user layout/feature flags and privacy. Display pending review entry only when actionable; preserve one-tap OCR. Maintain desktop/Web layouts and access; avoid broad redesign. Audit existing widget actions and add only missing approved deep links/quick capture routes; no new service or scheduler, no shortcut autosave.

Tests: feedback on save/fail/cancel and delayed state, no-budget paths, transfer/multi-currency/masking, empty/populated/home flags and layouts, widget route validity and fallback; responsive/keyboard checks via available automated suites. Matched startup and package measurements where available, no lazy-native initialization regression. Physical UX and widget behavior remain owner acceptance.

## Phase 4 — returning comfortably

Implement F11 using existing pending draft/history/reconciliation paths. Do not infer missing transactions or spending from absence of entries; no forced catch-up, fabricated adjustment or incomplete-data claim. Let user continue today without changing past records. Reconciliation is explicit and uses existing accounting paths if available. User can dismiss. Test gaps, empty data, opted-out state and historical preservation.

Evaluate F12/F13 only if still valuable after core phases. Propose compact scope, no pressure/engagement mechanics, no telemetry/new data infrastructure; do not implement without explicit owner approval. Reminders off by default. When deferred, say so in report and release draft.

## Phase 5 — regression, release metadata and freeze

Verify actual version/build and current repo conventions. Set version 2.1.3 and next legal build number (22 only if latest published is 21); update only existing required metadata. No schema/sync/dependency changes without approval. Review all changed files against approved F IDs; check for unapproved production changes, credentials, private notifications, generated artifacts and machine-specific paths. Do not count build artifacts as tests.

Execute applicable existing automated suites/builds/migration and compatibility checks, deterministic ledger tests and APK alignment/ABI/native export checks as appropriate. Candidate artifact size compared to same ABI/build/signing baseline. Record exact commands, environment, exit codes, passed/failed/skipped and unavailable tests, SHA-256 hashes and signing status of artifacts already produced. No new final manual UI/real-device testing; no production signing, production upgrades, hosted sync or publication on your own. If CI/hosted checks have not run, record pending. If an artifact is unavailable, provide exact verified build command and prerequisites, not invented path or results.

Prepare documents using existing repo convention (suggested logical names only, resolve paths from repository):
1. Discovery report.
2. Implementation/verification report with F01–F13 traceability, files/symbols, commands, tests, benchmark method, actual changes vs existing/no change, limitations and release blockers.
3. Separate Kotlin/KMP learning walkthrough. For each changed area explain state/data flow, before/after, lifecycle and invariants, trade-offs; relate to PHP/Go/JS; include small practical exercises and review questions using real source. Do not add teaching-only architecture to production.
4. Updated release materials and owner acceptance checklist, based on the Git document but only verified scope/results. Include artifact paths/hashes/signing status, missing artifact commands, observed baseline/actual metrics, open gates and known issues.

Stop with:
- Branch and base SHA; changed file list; version/build/schema/sync status.
- What is complete, unchanged, deferred, blocked (F IDs).
- Technical checks: exact counts/commands, failed/skipped/unrun; actual artifacts.
- Owner-only checklist Android/Windows/Linux and optional Web; signing/upgrade, safe backup, actual source coverage, transfer/dedupe, review, privacy, widget, existing workflows, performance and hosted checks.
- No commit/push/tag/publication; changes remain local for owner review unless expressly authorized.
- **IMPLEMENTATION_FREEZE — PENDING_OWNER_ACCEPTANCE.**

Do not continue implementing or run further tests/builds after handoff unless the owner requests it. If integrity issues, failed required gates or unknown critical behavior remain, say HOLD PUBLICATION and why. Never declare v2.1.3 release-ready from automated evidence alone.

## Communication format

Keep the owner informed using concise language:
- Finding / evidence (path and symbol or command result).
- Action or decision.
- Risk or limitation.
- Status: PASS, FAIL, NOT RUN, BLOCKED, EXISTING, IMPLEMENTED, DEFERRED or PENDING OWNER (use precise context).

For each implemented feature, include test coverage, any new dependencies, schema/sync implications, measured cost if relevant, and Kotlin learning summary. Be candid about uncertainty. The goal is a smaller daily workload for the owner, not a maximum feature count.

Begin with Phase 0 only.
