# BudgetBuddy v2.1.5 — Kotlin Multiplatform Learning Specification

BudgetBuddy is a practical way for a backend engineer familiar with PHP/Laravel, Go and JavaScript to learn Kotlin. The goal is to understand why the code works, with particular attention to idiomatic Kotlin, state, concurrency and data integrity. Avoid memorizing syntax or adding abstractions for their own sake.

The lessons come from the approved F01–F20 scope. They do not add development requirements. After implementation, the coding agent must provide a walkthrough using actual files and functions. The examples here illustrate concepts; they are not confirmed project APIs.

## 1. Learning outcomes

After studying the release, the owner should be able to:

- Trace a Compose UI event through state, domain policy, the repository and SQLDelight/Turso, then back to the reactive UI.
- Distinguish immutable data, mutable state, sealed results, nullable values and platform capabilities.
- Explain coroutine/Flow lifecycles, cancellation, transaction boundaries and race conditions.
- Write a deterministic financial calculation and unit tests for edge cases.
- Explain global/local preference ownership, LWW, idempotent migrations and mixed-version compatibility.
- Read source sets, Android permission navigation and Gradle packaging without changing application behavior.

## 2. Learning modules by development phase

| Module | Phase/F | Kotlin concepts | Familiar analogy | Learning evidence |
|---|---|---|---|---|
| L01 — Explore project | 0 | Source sets, common/platform APIs, Gradle Kotlin DSL | Go platform files, npm/Composer build config | Diagram of actual modules and data flow; baseline command |
| L02 — Model feature policy | 1/F01–F06 | Data classes, enums/sealed interfaces, nullability, pure predicates, state | Go structs/interfaces, TypeScript discriminated unions | Trace flag -> availability -> UI/job; explain derived vs persisted state |
| L03 — Android lifecycle | 2/F07–F08 | Platform bridge, lifecycle-aware coroutines, OS intent/result recheck | Go interface adapters, JS event handling | Trace denied -> granted -> revoked permission; no automatic posting |
| L04 — Persistence & sync | 2/F09–F11 | Repository, SQLDelight type-safe queries, suspend, Flow, transactions, ordering | Laravel repository/migration, Go transaction/outbox | Trace one actual preference through save, restore and conflict; explain migration idempotency |
| L05 — Domain calculation | 3/F12–F14 | Immutable snapshot, sealed result, collection operations, exact money, date boundary, table-driven testing | Pure Go function, enum/result in TS | Walk through calculation and numeric fixture; explain incomplete vs zero |
| L06 — Reusable transaction state | 4/F15–F17 | State hoisting, navigation args, nullable ID validation, local/global identity | React controlled form, Vue props/store | Trace context prefill and reset; demonstrate protection against stale overwrites |
| L07 — Compose patterns | 5/F18–F20 | Reusable composables, derived state, adaptive layout, semantics | Reusable React/Vue components | Explain screen reuse and empty states without unnecessary generic abstractions |
| L08 — Integration & release | 6–7 | Tests, Gradle tasks, source-set builds, signing/artifact checks, Kotlin idioms | Go test/build, CI/CD | Reproduce one test/build and interpret the actual verification report |

## 3. Illustrative examples to compare with real code

### Feature availability: enum vs sealed result

Kotlin can represent states with different data. For example, SetupRequired carries a reason, whereas Ready needs none. Avoid persisting derived state that can be recomputed.

```kotlin
sealed interface Availability {
    data object Disabled : Availability
    data object Ready : Availability
    data class SetupRequired(val reason: String) : Availability
    data object Unavailable : Availability
}
```

This example illustrates the type's semantics. Adapt it to the project's Kotlin version, existing types and conventions. Compare it with a Go interface and several concrete implementations. Kotlin can make a when expression exhaustive when it knows all subtypes.

Exercises:
1. Why does enabled=true not imply Ready?
2. Write or explain tests for a missing permission and an unsupported platform.
3. Trace how disabling a feature stops local work without changing the global schedule.

### Null-safe transaction context

```kotlin
data class EntryContext(
    val walletId: String? = null,
    val categoryId: String? = null,
    val merchantId: String? = null
)
```

Keep the project's actual ID types. A nullable field does not mean an existing value should be overwritten with null during an edit. Think of a PATCH request in Laravel or Go: an absent field does not necessarily mean the user wants to clear it.

Exercises:
- Explain how to preserve merchant metadata when its input is hidden.
- Explain the difference between a user-selected value, a context default and a learned suggestion.
- Verify that the next form does not inherit the previous entry context.

### Pure financial function

Use the project's existing money type. A pure calculation accepts a snapshot without querying the database directly or writing transactions. Test input/output pairs using an approach similar to table-driven tests in Go.

Exercises:
- Calculate ST09/ST10 before and after the payment.
- Explain why Float/Double are unsuitable for exact ledger arithmetic.
- Add non-overlapping budget and D=0 tests that fail with an incorrect implementation.
- Distinguish a valid zero (no recorded spending capacity), an incomplete estimate and unavailable (insufficient input).

### Coroutine and Flow

A suspend function is useful for an operation that returns one asynchronous result; Flow represents repeated values over time. StateFlow holds the current state. Study coroutine scopes, cancellation during background capture and state rechecks at the commit boundary. Coroutines are not identical to goroutines.

Exercises:
- Trace how a committed preference change triggers a Home recalculation.
- Explain why recomposition should not repeatedly start workers or write to the database.
- Identify the race when the user disables a feature while an event is being processed.

### Sync and migrations

Compare the implementation with LWW/upserts and transactional outboxes familiar from backend development. Distinguish key-level merge, confirmed remote absence versus a timeout, deterministic tie-breaking, E2EE and idempotency.

Exercises:
- Simulate an Android device changing payday while a desktop changes a favorite.
- Explain why a fresh device's default value must not count as the latest edit.
- Show how to repeat a migration or restore without data loss.
- Explain how an older client preserves unknown fields, or why compatibility cannot be guaranteed.

## 4. Walkthrough deliverable for the coding agent

Create docs/contributing/v2.1.5-kmp-walkthrough.md or the equivalent location under the repository's conventions. For each substantive change, cover:

1. Product purpose and F/AC ID.
2. Actual source path, symbol and relationship to the existing architecture.
3. Before/after code excerpts from the repository; do not invent APIs.
4. Why the approach is idiomatic and how it compares with PHP/Go/JS.
5. The failure mode it prevents, its trade-offs and the test that demonstrates the result.
6. One question or short exercise the owner can complete without modifying production data.

Provide a realistic reading order. Start with 5–8 main entry-point files, then follow implementation details by module. A flat list of all changed files will not help the owner navigate the code. Include the exact verified commands for focused tests on synthetic fixtures. Do not ask the owner to run destructive tests or production sync.

## 5. Suggested personal study sequence

| Session | Focus | Practical task |
|---|---|---|
| 1 (45–60 min) | Feature registry/state | Trace one optional feature from flag to UI |
| 2 (45–60 min) | Compose & context | Trace Wallet Detail -> Add -> Save/Cancel |
| 3 (60–90 min) | Money calculation | Work through ST01, ST05 and ST09 and compare with the tests |
| 4 (60–90 min) | Preference sync | Trace payday restore and a two-device conflict |
| 5 (45–60 min) | Android permission | Study the platform bridge, resume handling and listener gating |
| 6 (45–60 min) | Testing/packaging | Run a focused synthetic test and read the artifact report |

The durations are suggestions, not release gates. Complete the sessions at your own pace.

## 6. Self-assessment checklist

- [ ] Explain desired enabled state, capability, availability and global entity status.
- [ ] Explain null safety and preservation of hidden fields during updates.
- [ ] Read a sealed result and a when expression independently.
- [ ] Write a calculation edge-case test and explain exact monetary arithmetic.
- [ ] Explain the path local DB -> sync -> remote -> merge -> UI and the default-overwrite race.
- [ ] Explain one-time setup and migration idempotency.
- [ ] Locate the platform-specific permission flow and explain cancellation.
- [ ] Follow the actual build/test commands and distinguish emulator checks from physical acceptance.

The owner does not need to master Kotlin before using BudgetBuddy. Learn the principles through the project at a comfortable pace. The walkthrough must draw on actual source code rather than generic tutorials.
