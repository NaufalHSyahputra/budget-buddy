# BudgetBuddy v2.1.0 — Financial Intelligence

**Status:** Proposed specification | **Target:** v2.1.0 | **Dependency:** v2.0.0 released and stable

## 1. Context and objectives

Build on the Kotlin Multiplatform / Compose, SQLDelight, local-first architecture reviewed at v2.0 branch commit `42acef70d7af`. Existing capabilities must remain intact. This is a forward-looking specification, not a claim that features already exist.

Deliver financial intelligence with deterministic financial logic, explicit user consent for mutations, and optional AI. Success is measured by the acceptance criteria below, not by feature count.

## 2. Feature requirements

### F21-01 — Financial intelligence foundation

**Target version:** v2.1.0 | **Priority:** Must

**User story:** As a BudgetBuddy user, I want financial intelligence foundation so I can manage finances with less manual work while retaining control.

**Functional requirements:** Compute period spending, budget utilization, net worth and financial health indicators from posted ledger entries; expose evidence and as-of date. Exclude internal transfers from spending; distinguish debt principal from interest and savings allocation from consumption.

**Technical design and business rules:** Introduce read-only IntelligenceService and typed Money/Period/Insight contracts; use existing ledger queries and currency precision; cache by ledger revision and period. Health indicators must be individually explainable, not an opaque credit score.

**Acceptance criteria:** Given transfers and expenses in a fixture, totals match ledger reports; empty history returns insufficient-data state; editing or deleting a transaction invalidates cached insights.

**UX:** Provide discoverable entry points, loading/empty/error states, actionable explanations and accessible controls. Show source and freshness where applicable; destructive actions require confirmation.

### F21-02 — Proactive insights and spending anomalies

**Target version:** v2.1.0 | **Priority:** Must

**User story:** As a BudgetBuddy user, I want proactive insights and spending anomalies so I can manage finances with less manual work while retaining control.

**Functional requirements:** Compare equivalent periods and detect unusual merchant/category spending; require configurable minimum history and absolute/relative thresholds; allow dismissal and opt-out.

**Technical design and business rules:** Use robust median/MAD or explicit threshold fallback when variance is zero; store insight fingerprint, evidence IDs and dismissal state locally. No inference required.

**Acceptance criteria:** A seeded outlier triggers one insight; normal recurring payments do not repeatedly alert; insufficient history produces no misleading anomaly.

**UX:** Provide discoverable entry points, loading/empty/error states, actionable explanations and accessible controls. Show source and freshness where applicable; destructive actions require confirmation.

### F21-03 — Smart merchant intelligence and subscription detection

**Target version:** v2.1.0 | **Priority:** Must

**User story:** As a BudgetBuddy user, I want smart merchant intelligence and subscription detection so I can manage finances with less manual work while retaining control.

**Functional requirements:** Normalize merchant aliases, learn category corrections only from confirmed actions, suggest recurring subscriptions with cadence and amount tolerance; allow merge, split and forget.

**Technical design and business rules:** Extend merchant memory with canonical merchant IDs, alias provenance and confidence; deterministic exact matching before fuzzy suggestions; never auto-merge ambiguous matches. Subscription candidates remain proposals.

**Acceptance criteria:** Alias variants resolve consistently; conflicting aliases request review; rejected subscription suggestions stay suppressed until material evidence changes.

**UX:** Provide discoverable entry points, loading/empty/error states, actionable explanations and accessible controls. Show source and freshness where applicable; destructive actions require confirmation.

### F21-04 — Financial timeline and daily briefing

**Target version:** v2.1.0 | **Priority:** Should

**User story:** As a BudgetBuddy user, I want financial timeline and daily briefing so I can manage finances with less manual work while retaining control.

**Functional requirements:** Show upcoming bills, recurring income, savings commitments, pending staging count and historical events; daily/weekly/monthly summaries with opt-in local notifications.

**Technical design and business rules:** Build timeline projection from existing recurring/debt/savings schedules; distinguish planned, overdue and posted; stable event IDs and local timezone; forecast integration deferred to v2.3.

**Acceptance criteria:** A paid bill is not shown as unpaid; timezone changes do not duplicate reminders; tapping an insight opens its evidence; offline briefing works.

**UX:** Provide discoverable entry points, loading/empty/error states, actionable explanations and accessible controls. Show source and freshness where applicable; destructive actions require confirmation.

### F21-05 — Privacy and quick actions

**Target version:** v2.1.0 | **Priority:** Should

**User story:** As a BudgetBuddy user, I want privacy and quick actions so I can manage finances with less manual work while retaining control.

**Functional requirements:** Add amount masking, context-aware quick actions and insight drill-down; preserve accessibility and user control.

**Technical design and business rules:** Shared privacy state across supported surfaces; redact previews and notifications when configured; deterministic action ranking from local usage.

**Acceptance criteria:** Masked amounts do not leak in app previews controlled by the app; actions remain usable with keyboard and screen reader; disabling personalization clears usage-derived ranking.

**UX:** Provide discoverable entry points, loading/empty/error states, actionable explanations and accessible controls. Show source and freshness where applicable; destructive actions require confirmation.

## 3. Architecture and integration

- Keep pure domain logic in commonMain; platform-specific capabilities behind existing interfaces. Inspect `FinanceStore.kt`, `FinanceSchema.kt`, `AutomationIngestionEngine.kt`, `FinancialChatEngine.kt`, and existing SQLDelight queries before changing contracts.
- Introduce narrowly scoped services and typed request/result contracts for this release; reuse existing money, date, wallet and transaction models. UI must not bypass domain validation.
- Persist only durable user state, evidence or configuration; derived projections should be rebuildable. Proposed entities above are logical models, not mandatory table names. Verify current schema version and use additive SQLDelight migrations with indexes for lookup and uniqueness.
- Classify every new field as device-local or synchronized; extend existing HLC/E2EE contracts only when needed and explicitly test old-client behavior. Never sync raw voice, prompts, secrets or notification content by default.
- Android and desktop are primary targets; preserve web compatibility with explicit capability fallback. Do not introduce iOS scope without approval.

## 4. Non-functional requirements

Offline operation is mandatory for core features. No implicit network calls or telemetry. Use bounded queries, cancellable background work and redacted logs. Preserve existing currency precision, timezone semantics and accessibility. Establish baseline latency/memory on representative devices before setting numerical performance budgets; document regressions and mitigation.

## 5. Migration and rollout

1. Inventory current schema and public contracts; create upgrade fixtures from v2.0.0.
2. Implement additive migrations and verify existing records, totals and settings survive.
3. Ship new risky capabilities behind opt-in flags; provide safe disable and backup/restore path. Do not promise database downgrade unless tested.
4. Verify sync compatibility and document minimum supported client versions before enabling shared features.

## 6. Testing and definition of done

- [ ] Each feature acceptance criterion has automated coverage or documented manual verification.
- [ ] Unit tests cover empty data, boundary amounts, currency, timezone, ambiguity and invalid input where relevant.
- [ ] Integration tests cover persistence, migrations, restart, offline behavior and concurrent operations.
- [ ] UI tests or manual matrix cover Android, desktop and web capability fallbacks.
- [ ] Existing regression suite passes; report exact commands and any unavailable environment.
- [ ] No unintended ledger writes, privacy leaks or duplicate posting; review threat model.
- [ ] Update user documentation, architecture notes, migration notes and changelog.

## 7. Scope boundaries

Do not implement later releases prematurely. Do not rewrite the app, replace SQLDelight, introduce mandatory cloud AI or change financial semantics without an explicit migration decision. Existing v2.0 correctness/security blockers must be resolved before release.
