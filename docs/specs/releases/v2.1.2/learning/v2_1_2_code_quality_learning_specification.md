# BudgetBuddy v2.1.2 — Code Quality & Kotlin Multiplatform Learning Specification

Status: proposed revision 2; companion to the release specification. The owner is an experienced PHP, Go and JavaScript developer, new to Kotlin/KMP. BudgetBuddy is both a daily finance application and a practical learning project. The goal is independently understandable, debuggable and extensible code, not an architecture demonstration.

## 1. Scope and priority

| ID | Workstream | Priority | Required outcome | Conditional production change |
|---|---|---|---|---|
| F12 | Architecture and learnability | P0 | Actual source-set map, component responsibilities, startup and transaction call paths | Split mixed responsibilities only with evidence |
| F13 | Idiomatic Kotlin | P1 | Readable new/changed code, review representative existing code | Targeted behavior-preserving refactor |
| F14 | Coroutine ownership | P0 | Scope/job inventory and safe cancellation/lifecycle evidence | Correct proven lifecycle defects |
| F15 | Compose state ownership | P1 | State/effect map of affected screens | Correct proven state/recomposition issues |
| F16 | Complexity and dependencies | P1 | Review high-complexity components and dependency usage | Remove proven redundant code only with approval where behavior changes |
| F17 | Architecture and learning documentation | P1 | Actual-code walkthroughs and exercises for affected areas | Additional chapters can be deferred |

All production changes follow the release prompt's Phase 0 approval gate. No second implementation project or broad rewrite. F12–F17 augment F01–F11; do not count the same fix twice. Owner learning progress is not a release blocker.

## 2. Architecture principles

Keep shared financial rules, precise money representation, validation, persistence contract and sync behavior coherent. Separate presentation, domain/application workflows, persistence and platform integrations logically; these are responsibility boundaries, not mandated Gradle modules or a literal dependency chain. Trace actual dependencies before proposing changes. Prefer concrete classes and constructor dependencies where sufficient; introduce interfaces at real variation/test boundaries. Use existing repository/service patterns when useful. Avoid a new DI framework, generic repository, global event bus, universal use-case wrapper, CQRS or event sourcing. Do not import Android APIs into common code. Prefer shared components where sensible, with platform-specific navigation and capability wiring. Reuse existing expect/actual or adapter mechanisms. All active targets must remain compilable where feasible; iOS-specific runtime/packaging not a release gate.

## 3. F12 — Architecture mapping

Discovery must identify actual Gradle targets and source-set hierarchy (including intermediate sets), entry points, composition roots, dependency construction, persistence and sync boundaries. Trace at least startup, flag resolution, manual save, OCR review/save and a configured sync/widget update. Include security checks, transaction boundaries and failure paths. Record actual file and symbol names and baseline commit; distinguish observed call edges from conceptual diagrams. Historical names such as FinanceStore, AutomationIngestionEngine and NativeModels are navigation hints only. Review whether a component has multiple unrelated responsibilities, hidden dependencies, unclear ownership or difficult testing. Prioritize touched code. Acceptance: owner can trace each flow using the map; proposed refactors have specific motivation, scope and tests. No split purely because a file is large.

## 4. F13 — Readable Kotlin

Use official [coding conventions](https://kotlinlang.org/docs/coding-conventions.html). Prefer explicit control flow over long chains of scope functions, meaningful names, val where reassignment unnecessary, immutable state where appropriate and narrow visibility. Use nullable types and explicit validation rather than unsafe assertions or silently substituting monetary values. Data classes, sealed types, exhaustive when, extension functions, collection operators and generics are useful when they clarify the domain; do not retrofit stable models merely to showcase syntax. Preserve precision and serialization contracts; no Float/Double substitution for exact money. Avoid blanket exception swallowing, especially cancellation. Comments explain why, invariants or platform limitations rather than narrating syntax. Acceptance: changed code is understandable without an agent, tests preserve behavior, public contracts remain intact, examples explain real trade-offs.

## 5. F14 — Concurrency and resource ownership

Inventory application, screen, service/worker and native-resource lifetimes: scope owner, parent job, dispatchers/platform execution context, launch trigger, cancellation/close path, restart semantics and tests. Distinguish suspend from background execution; ensure blocking operations use appropriate platform mechanisms. Avoid unowned scopes, duplicate collectors and unbounded jobs. Respect structured concurrency and cancellation propagation; do not catch cancellation as ordinary failure. Preserve atomic financial commits and post-commit UI cancellation safeguards; do not put entire workflows into NonCancellable simply to avoid cancellation. Verify native handles are not released while inference is active, sync queues survive shutdown and widget/reminder callbacks work without Home. Acceptance: targeted tests for repeated initialization, disable/re-enable, cancellation and commit boundary, offline/reconnect and process recreation as applicable. Evidence of no unnecessary optional work, not merely hidden menus.

## 6. F15 — Compose state and effects

Map state owner, source of truth, events, mutations, collectors and effect keys for Home, navigation, feature settings and OCR entry. Prefer state down/events up for screen-level state, retain local transient UI state where appropriate. Use remember, derivedStateOf, LaunchedEffect, DisposableEffect and produceState only for their actual semantics; no expensive I/O during composition, accidental stale state, duplicated effects or incorrect keys. State holders/ViewModels only when justified and supported by existing architecture. Preserve masking in accessibility semantics, navigation recovery, font scaling and keyboard behavior. Profile recomposition if it is a demonstrated bottleneck, not indiscriminately. Acceptance: UI tests cover state changes, flags, navigation, privacy and cancellation; explain state ownership in walkthrough.

## 7. F16 — Complexity and dependency audit

Review triggers (not hard limits): files around 500 lines, functions around 50 lines, deep branching, many unrelated dependencies, unclear public API or repeated financial rules. Assess cohesion, change risk, discoverability and testability; generated code and declarative UI may legitimately be long. Distinguish semantic duplication from superficially similar code. Inspect actual dependency graph and usage across targets, including reflection/JNI and resources. Do not delete on text search alone. Record KEEP / SIMPLIFY / MERGE / OPTIONAL / INTERNAL / REMOVE_CANDIDATE as applicable and propose specific changes. No new static analysis plugin or CI threshold without justification. Acceptance: findings grounded in actual source, approved removals preserve supported behavior, no arbitrary fragmentation or abstraction inflation.

## 8. F17 — Learning deliverables

Use existing repository documentation conventions; suggested compact output:
- docs/architecture/architecture-overview.md (source sets, boundaries and dependency map)
- docs/architecture/application-lifecycle.md (startup, coroutine ownership, feature lifecycle)
- docs/architecture/financial-data-flow.md (manual, OCR, persistence, sync, error/commit paths)
- docs/learning/README.md (learning sequence, concepts and links)
- docs/learning/v2.1.2-walkthrough.md (affected slices, code references, exercises)

Combine files if more discoverable. Do not require a complete Kotlin textbook in this release. Each walkthrough includes concept, real file/symbol and revision, call flow, why, alternatives, relevant tests, PHP/Go/JS analogy and its limitations, independent exercise, success criteria. Use small excerpts from actual code, mark illustrative snippets separately. Do not claim a file exists until checked. Update references after changes. No production tutorial comments. Learning materials should explain how to locate code and run actual tests without AI.

## 9. Review and acceptance

Phase 0: read-only mapping, evidence-backed findings and prioritized plan; owner approval before production edits. During implementation: small coherent slices, characterize existing behavior, separate mechanical refactoring from behavior changes where practical, run focused regression tests, then applicable full suites. Final: report F12–F17 as verified, already satisfied, approved deferred, blocked or failed; include actual changed files and rationale. Preserve financial results, storage/sync contracts, platform policy and previous safeguards. No unsupported claims of idiomatic perfection. Success is clearer ownership and traceable flows, not fewer lines or more abstractions. Independent mastery and exercise completion are personal learning goals, not release gates.
