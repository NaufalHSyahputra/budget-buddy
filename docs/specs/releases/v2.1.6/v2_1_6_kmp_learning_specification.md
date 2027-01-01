# Kotlin Multiplatform Learning Specification — v2.1.6

The owner is a backend engineer familiar with Go, PHP/Laravel and JavaScript/React/Vue, and is still learning Kotlin. Use the NFC implementation to study hardware integration, state management, financial integrity, local-first sync and testing. The goal is to understand the code the agent produces.

## 1. Learning modules

| Module | Concept and analogy | Learning outcome | Practice exercise |
|---|---|---|---|
| L01 | Interfaces and polymorphism; Go interfaces | Understand the card reader contract and adapter registry without coupling them to the UI | Add a test-only fake reader for an unsupported profile. Explain interface substitution. |
| L02 | Sealed classes/interfaces; TypeScript discriminated unions | Handle all result states, including Success, Partial and Error | Unit test the TagLost transition and check that the UI has an explicit state for it. |
| L03 | ByteArray, unsigned conversion and extension functions; Go []byte | Explain defensive parsing, endianness, bounds and signedness | Parse a simple synthetic fixture and reject truncated payloads. Do not use a real card protocol. |
| L04 | Source sets and platform dependencies; Go build-specific files | Explain why Android NFC APIs do not belong in commonMain | Draw the dependency graph and create a fake common implementation without Android. |
| L05 | Structured concurrency; goroutine lifecycle | Explain coroutine scope, blocking I/O and serialized reads | Create a synthetic reader that delays and then succeeds. Test that the UI stays responsive. |
| L06 | Cancellation; Go context cancellation | Understand cancellation propagation, finally and stale callbacks | Cancel a scan, start a new one, and verify that the old session's result is ignored. |
| L07 | StateFlow and Compose; React/Vue reactive state | Understand immutable UI state, events versus state and collection lifecycle | Add state tests for retry/skip and selection counts. |
| L08 | Use cases/repositories; Laravel service layer | Understand the separation of reading, normalizing, reviewing and confirming | Draw the sequence from scan to ledger and identify the transaction boundary. |
| L09 | SQLDelight and migration; Laravel migrations | Understand schema evolution, queries and migration fixtures | Explain the actual migration. Compare opening balances before and after upgrade. |
| L10 | Offline-first sync; distributed backend consistency | Understand conflicts, tombstones, replay and binding uniqueness | Explain the results of two offline databases synchronizing in different orders. |
| L11 | Idempotency and deduplication; backend payment processing | Distinguish command idempotency from economic event identity | Test two payments with equal amounts/times and a retry of the same event. |
| L12 | Deterministic testing; Go table-driven tests | Test invariants with fixtures, a fake clock and a fake transport | Add a historical reconciliation case with a transaction after the snapshot. |

## 2. Learning sequence by development phase

- Phase 0–1 (L01–L06): Learn interfaces, sealed results and native API boundaries before studying binary parsing.
- Phase 2–3 (L07–L09): Follow state from scanning to pending review, binding and persistence.
- Phase 4–5 (L10–L12): Study atomic transactions, deduplication, reconciliation cutoffs, sync and migration.
- Phase 6–7: Read the benchmark results, regression matrix and implementation walkthrough, then review the code yourself.

## 3. A small example (conceptual, not repository code)

```kotlin
sealed interface ReadOutcome {
    data class Success(val balanceMinor: Long) : ReadOutcome
    data object Unsupported : ReadOutcome
    data object TagLost : ReadOutcome
}
interface CardReader {
    suspend fun read(): ReadOutcome
}
```

This example illustrates result types. The actual domain must use the existing money/currency types, capability and evidence models, and transport lifecycle. Kotlin `suspend` does not automatically move blocking I/O to a background thread. Study dispatcher selection, scope ownership and cancellation. Kotlin interfaces require explicit declaration, unlike Go's implicit interface satisfaction. StateFlow holds the latest state; confirmation events also require reliable lifecycle handling and idempotency.

## 4. Owner review questions

1. Why should the scanner have no direct access to transaction creation?
2. How do verified card identity, evidence identity and ledger ID differ?
3. Why do identical amounts and timestamps not form a unique transaction key?
4. How should cancellation be handled after a transaction has already committed?
5. Why must an old snapshot be compared with the historical ledger balance?
6. What prevents two offline devices from creating the same transaction twice?
7. What happens if one device deletes a transaction before another device synchronizes?
8. Does disabling NFC delete bindings or change Safe-to-Spend? Why?
9. How does the parser distinguish a valid zero balance from a read failure?
10. What is the difference between a passing parser unit test and verified physical card compatibility?

## 5. Walkthrough instructions for the coding agent

Write the walkthrough in English using the actual implementation. For each L01–L12, include the concept's purpose, real file/symbol and line range, a short snippet, the actual workflow, an analogy to Go/PHP/JavaScript and its limits, alternatives considered, one common mistake, one small exercise and one self-check question. Do not invent paths or describe classes that were not implemented. If a module was not used because existing code was reused or a capability was unsupported, explain why. Link each exercise to its F-ID and AC-ID where relevant.

Use this prompt when working with the agent as a mentor:

> Act as a patient senior Kotlin Multiplatform mentor. I know Go, PHP/Laravel and JavaScript but am learning Kotlin. Teach using actual BudgetBuddy v2.1.6 code and the walkthrough. Inspect the relevant file before explaining. Explain one idea at a time, connect it to my existing mental model, then explain where the analogy breaks. Ask me to predict behavior or write a small test before giving the full answer. Do not refactor production code unless I explicitly request it. Use safe synthetic card fixtures, never real card secrets. Distinguish coroutine suspension from background execution and financial idempotency from UI retry prevention. Correct misunderstandings directly and verify examples against the repository.

## 6. Learning outcomes

The owner can explain the architecture from platform adapter to ledger, read the sealed state machine, explain cancellation and error recovery, trace migration and sync conflicts, and independently write at least one synthetic parser test and one financial invariant test. These are learning goals, not release requirements or claims of mastery already achieved.
