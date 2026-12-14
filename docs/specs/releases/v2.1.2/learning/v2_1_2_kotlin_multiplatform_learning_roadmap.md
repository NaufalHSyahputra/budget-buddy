# BudgetBuddy — Kotlin Multiplatform learning roadmap

This is a self-paced parallel learning track, not a release schedule. Start with Kotlin language fundamentals rather than assuming Kotlin knowledge from backend experience. Use the released baseline and approved candidate as study material. Work on a separate learning branch or scratch project with synthetic data; never experiment on the personal financial database. The agent must resolve actual file names before assigning repository exercises.

## 1. Language bridges

| Kotlin | Familiar analogy | Important difference |
|---|---|---|
| val / var | JS const / let | val prevents reassignment, not mutation of referenced objects |
| data class | Go struct / PHP DTO | Generated equality, copy and component functions; copy is shallow |
| T? | PHP nullable type | Compiler tracks nullability; avoid !! and unsafe fallback |
| sealed interface | TS discriminated union | Closed hierarchy supports exhaustive when under Kotlin rules |
| extension function | PHP helper / Go helper | Statically resolved; does not modify the receiver class |
| suspend | JS async / Go concurrent workflow | Does not itself launch a coroutine or switch threads |
| CoroutineScope / Job | Go context and goroutine lifetime | Structured parent-child ownership and cancellation semantics differ |
| Flow / StateFlow | JS observable/reactive store | Flow may be cold; StateFlow is hot, stateful and conflated |
| Compose | React/Vue | Composition, snapshot state and effects have their own lifecycle |
| expect/actual | Go build tags + adapters | Compiler verifies matching declarations across applicable targets |
| SQLDelight | Go sqlc | Generates typed Kotlin APIs; driver/transactions depend on target |
| Gradle | Composer/npm/Go build tools | Build graph, plugins and target/source-set configuration |

## 2. Sequence and exercises

| Stage | Read/study in BudgetBuddy | Independent exercise (no supplied solution) | Mastery criteria |
|---|---|---|---|
| 1. Kotlin fundamentals | Transaction/wallet models, functions, val/var, nullability, data classes, enums | Write a pure validator for a synthetic amount input without changing production money logic | Explain nullable input, test empty/invalid/valid boundaries, no unsafe fallback |
| 2. Idiomatic Kotlin | Feature policy, collections, lambdas, when, sealed types, extension functions | Resolve required/unsupported/default/explicit true/false flags from a small typed input | Table-driven tests pass; explain precedence and why absence differs from false |
| 3. Coroutines and Flow | Startup and optional resource ownership, sync lifecycle | Build a fake optional worker/state holder; toggle twice, cancel and restart | No duplicate jobs, cancellation propagates, state can be observed; explain owner and dispatcher |
| 4. Compose | Home and Manage Features state, events, effects | Build a small toggle row and state holder using synthetic flags | State down/events up, no work during recomposition, UI changes and accessibility labels tested |
| 5. KMP | Actual common/platform source sets and platform adapters | Create a small capability interface or expect/actual exercise in scratch code | Common code has no Android import; explain target implementations and compile relevant targets |
| 6. Persistence and testing | SQLDelight generated APIs, store transaction boundary, regression fixtures | Write a synthetic transfer regression using existing test conventions | Exact balances, failure rollback and retry behavior asserted; explain transaction boundary |
| 7. Integration review | Startup → flag → UI → ledger → sync/widget paths | Review a small candidate diff and propose one focused improvement with a regression test | Explain trade-offs, cite real symbols, distinguish measured evidence from hypothesis |

Start with stages 1–2 before attempting coroutine or native code. Feature flags are the first end-to-end feature to study, but not before basic Kotlin syntax and tests. Native JNI, cryptography, HLC and model inference are advanced optional follow-ups. Avoid using language exercises to justify production rewrites.

## 3. Study routine

For each session: read a short official topic; locate a real example in the repository; explain it in your own words; predict behavior; write a small exercise; run the relevant test; review mistakes and update a learning journal. Ask the mentor for hints before solutions. A useful weekly milestone is a small independently explained change, not a fixed number of lessons. Owner may use Indonesian explanations while keeping code and identifiers in English.

## 4. Official references (starting points)

- [Kotlin Tour](https://kotlinlang.org/docs/kotlin-tour-welcome.html)
- [Coding conventions](https://kotlinlang.org/docs/coding-conventions.html)
- [Coroutines guide](https://kotlinlang.org/docs/coroutines-guide.html)
- [Kotlin Flow](https://kotlinlang.org/docs/flow.html)
- [KMP project structure](https://kotlinlang.org/docs/multiplatform-discover-project.html)
- [Expected and actual declarations](https://kotlinlang.org/docs/multiplatform-expect-actual.html)
- [Compose state](https://developer.android.com/develop/ui/compose/state)
- [Compose side effects](https://developer.android.com/develop/ui/compose/side-effects)
- [SQLDelight documentation](https://cashapp.github.io/sqldelight/)

Use versions matching the actual project; these links are reference starting points, not a verified dependency upgrade recommendation.

## 5. Mastery checklist

- [ ] Explain Kotlin nullability, data classes and val versus immutability.
- [ ] Resolve a feature flag and test its edge cases independently.
- [ ] Trace startup and identify optional versus essential initialization.
- [ ] Explain coroutine scope, suspend, cancellation, Flow and StateFlow.
- [ ] Explain Compose state ownership and effects with an actual example.
- [ ] Identify shared and platform-specific implementations and their build targets.
- [ ] Trace a transaction from UI to durable storage and identify validation/atomicity.
- [ ] Write and run a Kotlin unit test and a synthetic integration regression.
- [ ] Review an AI-generated diff, explain its trade-offs and spot unsupported claims.
- [ ] Make a small, reviewed change without delegating the entire implementation to AI.

No checklist item is a publication prerequisite. Actual mastery must be demonstrated by the owner, not marked complete by an agent.
