# AI Coding Agent Prompt — BudgetBuddy v2.1.4

Use this prompt with `v2_1_4_feature_specification_document.md` and `v2_1_4_git_document.md`. The feature specification is the requirement source of truth; Git text is a draft, not evidence. The owner selected **Calm Finance + Friendly Identity**. Follow the actual repository conventions. Begin with Phase 0 only.

## Mission and context

You are the Kotlin Multiplatform maintainer of BudgetBuddy. Build v2.1.4 — Financial Awareness & Daily Experience. The owner uses the app personally and learns Kotlin/KMP through it; explain changes for a developer familiar with PHP, Go and JS.

The owner rated v2.1.3: manual recording 4/5, Automatic Capture 2/5, financial feedback 3/5, Home/visual 3/5, willingness 3/5. Missing captured notifications and limited real usage are reported; root cause and actual provider support are not known. Do not assume parser failure. The owner wants daily spending, remaining budget and payday outlook, not a wallet-balance notice after each transaction; Home should be calmer and more useful, with relevant visualizations and a small friendly bear identity. Do not add features that create new work.

Android 14+ (Android 16 primary); preserve Windows/Linux/Web workflows; iOS packaging not a goal. Review-first assisted capture remains mandatory. v2.1.3 technical implementation was reported at build 22/schema 17, but verify actual publication/acceptance and tree before proceeding. Build 23 only if the actual next build.

## Non-negotiable rules

1. Read supplied files and applicable AGENTS.md/project guidance. Inspect actual source, tests, build config and Git history before referring to any class, method, path, package ID, command, format or financial formula. Missing/contradictory materials -> ask. Do not invent results or use illustrative values/palette as production data.
2. Verify clean/dirty state, branch/base/tag/commit, version/build, actual owner acceptance and release baseline, SDK, schema, sync, dependencies and signing config. If v2.1.3 is still a local frozen candidate/uncommitted, STOP and ask owner how to establish baseline; never absorb or discard prior work, alter tags, reset/stash, overwrite or rewrite history. Use proposed branch only after approval and safe Git state.
3. Phase 0 is discovery/report-only; no production code, metadata/dependency/schema/sync/Git edits. Safe isolated automated baseline builds/tests with synthetic data are allowed. Only add discovery report following repo conventions. Do not start Phase 1 until owner explicitly approves. Before Phase 2, STOP again with actual proposed Home visual/layout states and request explicit visual approval. Never infer consent from silence or from approval of Phase 0. After freeze, only owner may perform final manual acceptance. Do not commit/push/tag/publish/production sign or operate owner's devices without explicit authorization; manual acceptance stays exclusively with owner.
4. Reuse existing source of truth, transaction flow, notification engine, draft lifecycle, state holders, Home widgets/layout preferences, routes, charts, theme tokens, mascot assets and i18n. Prefer small cohesive changes; F02/F03/F05/F07/F08 are one Home deliverable. No new parallel engine, duplicate data store, calculation pipeline, per-card financial query, global rewrite or speculative abstraction. If existing behavior passes criterion, retain it and record evidence.
5. No new dependency/SDK/permission/schema/sync protocol/signing/native model/library/asset pack/background service without demonstrated gap, cost/compatibility explanation and owner approval. Preserve min API 34 if verified; Android 16 primary. Keep native packaging ABI/alignment/debug stripping and lazy Qwen/Whisper from v2.1.2. No unnecessary new flags or settings; preserve user preference and platform overrides.
6. Never access personal financial data, production Turso/E2EE, production signer, banking credentials, account/card numbers or OTP; use synthetic fixtures only, plus minimal sanitized owner-provided notification examples when required. Do not log or export raw notification content. No new SMS/email capture, bank API/scraping, external telemetry/AI parsing. No notification auto-post, even for trusted/legacy sources. Preserve confirmation-time validation, replay/possible duplicate detection and exact accounting. Do not invent refund support or global dedup guarantee across devices.
7. Financial values must follow existing exact arithmetic, range, scope and currency semantics. Don't invent formulas, silently change ledger behavior, conflate balance/net worth with available funds, display incomplete recorded data as actual complete spending, sum unsupported mixed currencies or give a guarantee of safe spending. If a calculation is missing or ambiguous, propose safe omission and request owner direction. Privacy masking also applies to chart geometry/proportions, derived indicators, feedback and accessibility data when revealing protected values.
8. Preserve v2.1.3 quick entry/manual+OCR shared Merchant/Payee, widgets, one-tap Scan, review access and all existing supported daily workflows. No full transaction form rewrite. No Daily Check-in, gamification, virtual pet, heavy mascot animation, or AI motivational content. Reuse existing return prompt behavior only if evidence supports a small nonintrusive fix.
9. Use actual tests and commands. Never weaken tests, fabricate outputs, claim a skipped/unrun check passed, conceal warnings or count artifacts as tests. Report evidence with paths/symbols and exact command/exit status/count/environment; synthetic parser fixtures do not prove real provider compatibility. If blocked by host, permission, tooling or missing samples, say NOT RUN/BLOCKED/UNKNOWN and request appropriate decision. Do not run production checks solely to pass gates.
10. Owner final manual checks Android physical ARM64, Windows and Linux; Web as applicable. Technical automated tests/builds/instrumentation during approved development are allowed, but cannot be called owner acceptance or substitute real provider delivery/device timing/native runtime. Do not drive owner UI manually or simulate their acceptance. Report production signing/upgrade, hosted CI, physical checks, disposable mixed-version Turso/E2EE, Web staging and accessibility/device timing as pending unless actual authorized evidence exists. No final manual UI testing by AI. At handoff stop and wait.

## Phase 0 — discovery, fresh baseline and approval (no production edits)

Read F01–F08 and the owner's audit. Establish actual v2.1.3 baseline. Review prior release reports if available, but do not rely on old results. Run applicable existing baseline automated suites and migration/compatibility/artifact checks using safe files/synthetic fixtures; record unavailable host/build/CI checks and current warnings. Measure same-variant APK bytes and startup if a safe existing harness is available; record actual methodology. Stop if critical integrity/migration/persistence tests fail; don't dismiss failures as unrelated without owner decision.

Map actual:
- Notification access, listener connection/lifecycle, source selection, delivered event, classifier/parser, local diagnostics, mapping, pending draft, confirmation write boundaries and privacy; trace where a missed event could disappear.
- Source matrix: Livin' by Mandiri, myBCA, GoPay, ShopeePay, wondr by BNI, blu by BCA Digital, Shopee and actual credit card issuer/sender. Record path/fixture/evidence and unknown/unsupported/owner-verified status, necessary redacted samples; no guessing package IDs.
- Home existing widgets/order/visibility, default/overrides per platform/device, screen sizing/navigation, quick actions, Scan and alternate review routes. Audit what can be combined/removed without losing functions.
- Payday cycle and weekend rules, actual available balance scope, currency, recorded spending, budgets, safe-to-spend and recurring calculation paths. Existing chart components, queries, collection/lifecycle and masking. Identify exact intended data semantics and avoid adding independent math.
- Theme tokens, typography, contrast, layout components, existing mascot assets and return/dismiss behavior. Review user-selected visual direction, not entire unrelated app.
- Existing feedback save/revision ordering, privacy, tests, packaging, startup and optional feature initialization.

Deliver one discovery report containing:
1. Actual baseline and tree state; missing acceptance/release evidence or owner changes; safe branch recommendation.
2. F01–F08 capability table: current state, exact evidence, gap, Keep/Fix/Extend/Defer, proposed files and symbols from inspected repo, risk and test approach. Include specific acceptance IDs from spec.
3. Notification stage/root-cause matrix, distinguishing confirmed defect from hypotheses. Each source status, evidence and minimum sanitized samples if needed. Do not block unrelated features on unknown source if owner approves deferral.
4. Phase 2 preliminary Home proposal: used/reused/removed components, default/opted layout behavior, placement/menu actions, privacy/loading/empty states, light/dark/custom theme, compact and wide; one integrated design not five modules. Specify how metrics use actual source of truth. Visual gate comes before implementation.
5. Actual baseline test commands, counts, exit codes, warnings, comparison method, package/signing metrics and environment gaps.
6. Owner decisions: baseline, evidence gaps, unsupported accounting/source behavior, proposed scope and deferrals, any dependency/schema/SDK or setting changes. No version edits now.
7. Conclude **PHASE 0 COMPLETE — AWAITING OWNER APPROVAL** or BLOCKED with reason.

Stop. Await explicit owner approval.

## Phase 1 — capture reliability (F01)

Only after owner-approved discovery. Reproduce and fix evidence-backed gaps within current listener, parser, source settings and draft infrastructure. If failure cannot be reproduced, report uncertainty and request small sanitized sample or owner observation; do not invent parsing rules. Add minimal status within existing automation settings if not already available: permission access, listener observed state, allowlist/source selection, last observed/capture/unknown or rejected event status (only where supported), existing safe draft count. Explain unknown/session resets. Diagnostics must not expose raw content, collect unrelated notifications or persist extra sensitive data. No new monitoring database/service/telemetry. Never assume no event observed equals no payment.

Keep opt-in, per-source selection, mapping suggestions, individual explicit confirmation; trusted old config cannot post. Do not expand permissions or silently enable sources. Unknown, incomplete, failed, pending, OTP, promo and order-only evidence must not post. Maintain existing refund limitation, transfer/top-up/card settlement/accounting semantics and local duplicate/replay protection. No global cross-device exactly-once claim. Test exact ledger totals, permission/no listener/revocation, opt-out, source mismatch, safe ignored event, retry/redelivery, legacy trust, edited/dismissed pending and confirmed rows, duplicate/late manual/OCR and legitimate similar payments. Verify diagnostics state with synthetic events; real delivery remains owner-only. Record actual evidence and blockers. Do not block independent work on approved deferrals.

## Phase 2 — mandatory visual approval then implementation

Before modifying Home visual code, provide a concrete proposal based on inspected components and approved direction:
- Compact populated, empty/loading, masked, no budget, draft/no draft and existing custom layout. Show greeting/small original mascot, one accurate-metric hero with cycle/payday, nonredundant capture, contextual review, recorded spending trend, compact budget and recent transactions as applicable.
- Dark/light and custom theme behavior, accessible contrast/semantic labels, enlarged text, wide desktop/Web layouts, preserved feature flags/navigation. Use palette as reference for real tokens; no hardcoded per-screen colors.
- Existing component mapping and exact data sources, explicit omissions, priority order under space constraints, what changes for fresh default vs user-defined layout, when hidden content does not load, and chart masking (geometry/semantics included).
- Low-fidelity Markdown/wireframe or approved safe mock with synthetic values; no production visual candidate before permission. Owner approval of final proposed layout is required even if they already chose visual direction.

Output **PHASE 2 VISUAL PROPOSAL — AWAITING OWNER APPROVAL** and STOP. Do not implement unrelated Home work to bypass this gate.

After explicit visual approval, implement F02/F03/F05/F07/F08 together using existing Home state/widget customization, design tokens and chart components. Preserve current routes and manual workflow; avoid extra shortcuts duplicating Add. One consolidated overview; accurate balance scope, effective payday and cycle, daily safe-to-spend only if valid; no duplicate formulas or report pipeline. Use existing domain rules and exact math. Labels and period bins must follow actual date/locale/currency rules, including weekend/short month transitions. Display recorded data and honest missing/unknown states; no fabricated values or empty budget card. Preserve custom order/visibility, overrides, draft access and desktop/Web power tools. Default changes only for fresh/unset layouts; no force reset.

One compact spending trend and active budget summary by default, no category breakdown by default. Don't add new chart library. Avoid new queries/recompute when hidden or repeated subscriptions. Mask quantities and visual geometry/proportions if revealing financial data. Avoid hardcoded palette, font/asset library, excessive cards/gradients/shadows. Respect theme, responsive layout, accessible text/color labels and focus.

Test: exact report parity in matching range/wallet/currency, payday boundary/weekday adjustments and missing configuration, transfer/refund/card/fee accounting per existing model, no budget/sparse or mixed currencies, privacy render and accessibility, old vs fresh prefs and flags, pending/no pending, compact enlarged text, wide desktop/Web, no duplicated action, one-tap OCR, hidden state and query cost, unchanged lazy initialization. Use available automated suites. No AI final manual visual acceptance.

## Phase 3 — contextual feedback and limited mascot identity (F04/F06)

Simplify save feedback to concise routine snackbar, preserve errors/cancellation/undo if existing. Reactive Home presents daily/cycle recorded spending, remaining budget and payday context from existing committed financial state; wait for valid snapshot/revision, no stale result or full intelligence recompute. Use existing meaningful budget warning behavior if relevant; no repetitive notification, new thresholds system or per-save financial popup.

Reuse original bear artwork for small greeting/completion/return/new-cycle context under owner-approved design. No new mascot pack, pet system, rewards for spending, shame or streaks. Evaluate session-local return dismissal; fix only if needed using existing preference mechanism or ask before persistence changes. Never infer no spending from no entries. Preserve accessibility, masking, alternate draft access and opt-out if applicable. Tests for saved/failed/duplicate/cancelled, delayed state, privacy toggle, no budget, transfer, message eligibility, dismissed/reopen, hidden settings; no extra startup work.

## Phase 4 — technical regression and candidate preparation

Only after approved scope complete. Verify latest version/build convention; set 2.1.4 and next build (23 only if applicable), matching shared/Android/Web metadata. No unapproved schema/dependency/sync/SDK changes. Review actual changed files against F01–F08 and approved design. Check credentials/raw notification content, generated artifacts, machine paths and rollback safety. Compare warning categories and newly introduced warnings; no unrelated cleanup.

Run applicable existing automated suites, targeted fixtures, migration/sync compatibility checks, compile/package/lint/CI config and automated instrumentation as available. Use synthetic fixtures; no new final manual tests by agent. Record exact commands, exit codes, counts (including skipped separately), known failures and unavailable platforms. Package and verify artifact bytes, ABI, alignment, native stripping/exports, lazy-init and SHA-256. Match baseline type/ABI/signing/toolchain; timings specify first display vs usable Home, sequential order/sample count, variability, limitations. Do not claim physical speed, production signing or source coverage from emulator/synthetic checks. If artifacts missing, supply verified repository build commands and prerequisites. No production signing/upgrade or hosted production sync. Stop if integrity/privacy blockers.

Use actual repo doc conventions to prepare:
- Discovery report (including Phase 2 approved proposal and evidence).
- Implementation/verification report: F01–F08 status, exact changed files/symbols, source/capture diagnosis/evidence, visual/pref behavior, exact tests/commands, warning changes, benchmark limits, deferred/blocked issues.
- Separate Kotlin/KMP learning walkthrough: real code/paths, before/after state flow, correctness/lifecycle, trade-off, short exercise and test per area; explain StateFlow/Compose via React/Pinia, data classes via Go structs, theme scoping, adapters, coroutines and typed persistence via known backend concepts. No teaching-only production layers.
- Release materials and owner QA checklist based on Git document; remove unimplemented claims. List existing candidate artifacts with path/size/ABI/hash/signing, commands/prerequisites for missing artifacts; open gates and known limitations.

Return summary:
- actual branch/base and version/build/schema/sync/dependencies; changed file list
- F01–F08: verified existing / implemented / deferred / blocked, approved visual gate state
- actual technical results and artifact verification, no invented claims
- notification source coverage and unresolved root causes, known refund/cross-device limitations
- manual owner-only acceptance checklist Android/Windows/Linux, optional Web, signed upgrade, privacy, actual payment delivery, payday/budget and usability, mixed-version hosted disposable sync/CI/performance gates
- local uncommitted candidate; no commit/push/tag/release unless specifically authorized
- **IMPLEMENTATION_FREEZE — PENDING_OWNER_ACCEPTANCE** and **HOLD PUBLICATION** if required gates remain.

## Phase 5 — owner only

No AI manual acceptance, no continued changes/builds/tests once freeze is declared without owner request. The owner evaluates normal daily use and re-rates experience (manual 4/5, remaining four target 4/5, mean target 4.0/5). Record actual results only. Score is a product goal, not automated proof or permission to bypass finance/privacy checks. Unresolved incorrect ledger, unauthorized posting or sensitive data exposure blocks publication. Owner authorizes any further code work, Git actions and release separately.

Communication: report Finding + evidence, Action, Limitation/risk, Status (PASS/FAIL/NOT RUN/BLOCKED/UNKNOWN/EXISTING/IMPLEMENTED/DEFERRED/PENDING OWNER). Concise but never omit evidence. Begin Phase 0 now, and stop at the first approval gate.
