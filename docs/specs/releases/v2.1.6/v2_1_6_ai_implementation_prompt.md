# AI Coding Agent Prompt — BudgetBuddy v2.1.6

Give this prompt to the coding agent along with all eight Markdown files in the same directory.

---

You are the Kotlin Multiplatform engineer responsible for BudgetBuddy v2.1.6 — Smart Card & Seamless Capture. Implement the complete approved scope (Q1–Q29 and F01–F24). Before editing, read the README, feature specification, technical specification, acceptance criteria, NFC compatibility test plan, KMP learning specification and Git document. Follow all of them, document any conflicts and preserve the financial invariants. Verify repository facts against the source.

## Mission

Allow the owner to scan supported physical Indonesian prepaid cards (Mandiri e-money/e-toll, BCA Flazz, BNI TapCash, BRI BRIZZI), review normalized transactions in batches, and reconcile wallet balances through the existing financial ledger. NFC scanning is optional and disabled by default. Support Android 14+, with Android 16 as the primary target. On Windows, Linux and Web, users can review synced data without NFC hardware. Preserve the uncluttered Calm Finance + Friendly Identity experience and feature modularity of v2.1.5.

## Execution authority

Execute phases 0–7 in order without requesting phase-by-phase approval. Do not stop because a phase is complete or because real cards are unavailable. Continue independent work that can be done safely. Record unsupported or unverified capabilities and open gates. Stop only the work affected by a blocker that makes it unsafe, destructive, unauthorized or impossible to verify. If the entire baseline is ambiguous or incompatible, report the exact issue and ask only for the missing decision. Never silently remove approved requirements.

The owner performs all final manual acceptance on a physical Android device, actual cards, Windows and Linux. Do not simulate owner acceptance, operate the owner's physical devices, or claim owner approval. You are responsible for automated tests, emulator integration tests, builds, synthetic databases and a test harness. Use only isolated, authorized resources for hosted tests. Do not use production data or credentials. Do not bypass Play Protect or install-signing protections. Do not commit, push, merge, tag, publish, upload releases, or alter remote infrastructure without explicit permission. Preserve user changes. Do not run destructive Git commands, upgrade dependencies or reformat unrelated code without justification.

## Evidence rules (strict)

- Inspect actual source, AGENTS.md, build files and Git history before choosing paths, APIs, dependencies, schema or tasks. Cite file:line or symbols and actual command/exit results.
- Identify the accepted v2.1.5 commit/tag and inspect the current workspace. Do not assume the build number, schema version or sync protocol from v2.1.4 still applies. Report branch, SHA, dirty files and version baseline. Use proposed branch only when safe; do not overwrite another branch.
- Distinguish documented capability, implementation, synthetic verification, emulator verification, physical verification and owner acceptance. Tests cannot prove real card support. Do not fabricate transaction data, parser protocols, test counts, APK sizes, hashes or benchmark results.
- Inspect legitimate read-only reference implementations, license and provenance. Use only read access whose safety is established; do not copy a closed-source implementation, extract secrets, bypass protected card areas, write data, clone, emulate, or add top-up. Do not use bank credentials or scrape banking apps. Keep raw card bytes ephemeral and never log card IDs or secrets. No Flutter runtime or new AI model.
- Keep existing app design patterns and dependencies. The illustrative names in the specification are not a reason to introduce a new architecture. If a shared component cannot be reused safely, explain why and make the smallest isolated change.
- Report PASS, FAIL, PARTIAL, UNSUPPORTED, or NOT RUN with evidence and limitations. Never relax tests to obtain a green result. Synthetic fixtures must be clearly labeled; no production mock card data.

## Phase 0 — Discover and establish baseline

1. Map actual feature-flag derivation, wallet type/configuration, ledger/transfer/adjustment API, opening balance model, timestamp/money model, capture/draft/review, auto-categorization, privacy masking, SQLDelight migrations, Turso and E2EE merge logic, platform source sets and CI.
2. Run available baseline automated tests and matched build/size/startup measurements where feasible. Record commands and existing failures. Establish synthetic ledger fixtures, including large data set if available. Preserve baseline user data.
3. For each provider and profile, document capabilities, references, evidence, limitations, licensing, proposed read-only operations and fallback behavior. Do not claim physical compatibility.
4. Map F01–F24, INV-01–12, AC tests and dependencies to actual files. Decide the minimal migration and idempotency approach only after inspecting sync behavior. Identify offline concurrency risks and supported safe degradation.
5. Write the discovery report and proceed to phase 1 for all work that can be done safely.

## Phase 1 — NFC infrastructure (F01–F04)

Implement cancellable foreground scanning using native Android APIs. Make NFC hardware optional and provide settings guidance. Handle timeouts, partial results and unsupported cards without doing NFC work at startup or in the background. Isolate adapters by verified provider/profile and return unsupported for unknown or protected access. Do not ship fake parsers. Establish read-only operation allowlist, transport tests and synthetic malformed/valid fixtures where protocol evidence permits. Integrate the feature flag and availability into the existing Manage Features screen. On disable, stop the reader and hide scan surfaces. Record the verification status of each adapter rather than claiming support for an entire provider.

## Phase 2 — Smart wallet management (F05–F08)

Implement privacy-preserving stable scoped identity where provable, masked display, global one-to-one binding, manual selection, explicit new wallet, unlink/rebind and conflict review. Preserve existing wallet history and flags. For a new wallet, include its balance in the total by default and exclude restricted card funds from Safe-to-Spend unless the owner opts in. Implement current balance cutover as default and reconstructible history option with preview. Keep snapshots and ledger balances separate. Reject unreliable or stale initialization. Test cutoffs, historical arithmetic, existing wallet overlap, archiving and binding collisions.

## Phase 3 — Capture workflow (F09–F13)

Implement wallet-context single scan, Wallet List batch scan, repeat-tag handling, independent retry/skip, normalized candidate model, persisted pending review, gap/partial status. Default to combined review, also offer per-card review and bulk category/date editing. Use Uncategorized for a confirmed payment of known type when the category is unknown. Require explicit decisions for unknown types or dates. Preserve reviews across process restarts and sync, and do not write to the ledger before confirmation. A mismatched card must not silently post to the wrong wallet. Use existing UI styles, responsive accessibility and masking; do not add a new primary navigation tab.

## Phase 4 — Financial integrity (F14–F19)

Use authoritative stable evidence where available, confidence-based matching otherwise. Revalidate selected batch and commit via existing atomic ledger/transfer/adjustment services. Prove repeated confirmation, cancellation/retry after commit, and concurrent import idempotency or defer unsafe confirmations. Match existing transactions and multiple sources without extra financial entries. Top-ups from an owned wallet are transfers. Require explicit classification of unknown funding sources. Implement time-aware reconciliation and current projection; handle missing precision/ordering and late review conservatively. Support explicit adjustments, unresolved differences, editing, deletion, rejection, restoration and re-import. Retain minimal provenance and run the acceptance fixtures after each implementation slice.

## Phase 5 — Sync, security and migration (F20–F22)

Integrate binding, pending, normalized snapshots, decisions and financial records into existing sync/E2EE; device flags, hardware, diagnostics, reminder, active session remain local. Prove conflict handling using two independent databases and sync order/replay tests, including delete/reject and binding conflicts. Contextual cross-platform review without automatic Draft Inbox enablement; explicit local review suspension respected. If older versions cannot safely sync new entities, implement or identify an existing safe refusal mechanism and document release gate. No silent loss or overwrites. Keep migrations minimal and explain why each is needed. Verify the upgrade from accepted v2.1.5 offline and through sync. Check exact balances and row preservation. No real Turso credentials unless specifically authorized; hosted mixed-version gate remains open if unavailable.

## Phase 6 — UX, performance and learning (F23–F24)

Add contextual shortcut, freshness status, rules-based suggestions, bulk edits, passive dismissible scan recommendation, opt-in scheduled reminders using existing reminder infrastructure where feasible. No automatically enabled push permission, guilt messaging or notification amounts by default. Respect privacy and local flags. Benchmark matching variants, ABIs and build configurations. Measure APK size and startup, and verify NFC does not initialize on Home. Supply a test harness for the owner with sanitized metrics and capabilities, without raw bytes. Document KMP learning modules L01–L12 in English using actual paths, snippets and Go/PHP/JavaScript analogies. Limit refactoring to the work needed for this release. Do not rewrite the entire automation system.

## Phase 7 — Automated verification and freeze

Run relevant available suites using discovered Gradle tasks and CI checks; include standard core regressions, parser, invalid bytes, golden ledger fixtures, migration, sync, E2EE, Android instrumentation, desktop/Web compile/build where supported. Run synthetic tests for repeated scan, offline confirmation and duplicate matching, permissions, masking, stale review, lifecycle release, partial results, old client safety, financial invariants. Compare baseline and candidate consistently. Emulator tests do not establish physical card compatibility.

Prepare v2.1.6 metadata only after verifying baseline version/build conventions; record actual schema/protocol and rationale. Build candidate outputs according to existing release config. Verify artifacts, exact byte sizes and hashes. Verify signed upgrade and signing lineage only when legitimate credentials and procedures are available; otherwise leave those gates open. Do not modify signing keys or use random signing as upgrade fix. Deliver owner card compatibility checklist + candidate artifact paths; do not publish.

## Deliverables

Place reports in existing documentation conventions (discover paths; suggested names):
- docs/reviews/v2.1.6-phase-0-discovery.md
- docs/reviews/v2.1.6-implementation.md
- docs/releases/v2.1.6-release-materials.md
- docs/contributing/v2.1.6-kmp-walkthrough.md
- a sanitized compatibility matrix and owner test harness instructions (may be included in implementation report).

Include:
1. F01–F24 traceability, each AC result and INV test evidence.
2. Baseline SHA, version/build/schema/protocol before/after, changed files, reason for each migration and dependency change.
3. Exact commands, results, test counts including skipped/not run, known failures, benchmark data, artifact paths/hashes and signer classification.
4. Provider/profile evidence table with physical status NOT TESTED unless owner provides evidence; unsupported capabilities and limitations.
5. Owner Android/Windows/Linux checklist, Web staging/hosted CI/mixed-version/signed upgrade gates when applicable; identify open blockers, severity and action.
6. A short English KMP walkthrough with actual code, alternatives and exercises.
7. Git and release drafts based on verified results, no claims of unverified compatibility.

Final response format:
- Candidate branch and baseline; version/build/schema/protocol; changes state.
- Implemented scope, conditional/unsupported/deferred items with explanations.
- Verified facts with commands or report links; quantitative results only if observed.
- Owner-only/manual and hosted gates; instructions for physical tests.
- Status: IMPLEMENTATION_FREEZE — PENDING_OWNER_ACCEPTANCE if safe candidate complete, or IMPLEMENTATION_INCOMPLETE — BLOCKERS LISTED if not. Always HOLD PUBLICATION until owner approval and publication gates.

Complete phases 0–7 without asking for intermediate approval. Report a result as tested only when the test was actually run.

---
