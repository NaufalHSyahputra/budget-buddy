# BudgetBuddy v2.1.6 — Smart Card & Seamless Capture

Status: Scope approved. Implementation and verification are pending.

## Purpose

Reduce the work of recording daily e-money transactions. Users can scan several physical cards, review available transactions, record them in one session, and reconcile balances without writing to a card or silently replacing the ledger balance.

The four target card providers are Mandiri e-money/e-toll, BCA Flazz, BNI TapCash and BRI BRIZZI. Determine support by card generation and evidence. Balance-only support is acceptable when the app states its limitations. Android 14+ is supported, with Android 16 as the primary target. Windows, Linux and Web support review and ledger operations, but not physical NFC scanning.

## How to use the documents

| Document | Language | Purpose |
|---|---|---|
| [Feature specification](v2_1_6_feature_specification_document.md) | English | Scope F01–F24, decisions Q1–Q29 and product rules |
| [Technical specification](v2_1_6_technical_specification.md) | English | Domain model, architecture, ledger consistency and synchronization |
| [AI implementation prompt](v2_1_6_ai_implementation_prompt.md) | English | Coding agent instructions from discovery to implementation freeze |
| [Acceptance criteria](v2_1_6_acceptance_criteria.md) | English | Automated tests, regressions and release gates |
| [NFC compatibility test plan](v2_1_6_nfc_card_compatibility_test_plan.md) | English | Capability matrix and owner-run physical card tests |
| [KMP learning specification](v2_1_6_kmp_learning_specification.md) | English | Kotlin learning through the implementation |
| [Git document](v2_1_6_git_document.md) | English | Branch, commit, PR and release drafts |

Place the documents where the coding agent can read them. Give the agent the implementation prompt and instruct it to read the entire package. It must inspect the repository and AGENTS.md before editing code. Use the owner-accepted v2.1.5 baseline and obtain its commit hash, build number, schema and sync protocol from the repository.

## Development workflow

The agent works through phases 0–7 without intermediate approval. It handles discovery, implementation, automated verification, reports and artifacts. If a blocker affects only part of the work, record it and continue independent tasks. The agent must not perform manual acceptance on the owner's behalf, infer physical card compatibility from emulator tests, commit/push/tag/release without permission, or use the user's production database for testing. The owner tests physical Android, real cards, Windows and Linux after the implementation freeze. Publish only after owner approval and the publication gates are met.

## Constraints

- NFC is read-only: no top-up, card writes, cloning, emulation, key extraction or bypass.
- Scanning does not change the ledger. Review and explicit confirmation are required.
- Financial records remain consistent across devices and when the feature flag is disabled.
- No new AI models, heavy frameworks or wholesale redesign.
- Performance targets: additional APK size ≤1 MB, median cold startup regression ≤5%, scan time ≤3 seconds per compatible card and ≤30 seconds for four cards. Measure the results before making claims.

The specification defines product behavior and a proposed technical design. It does not establish current repository internals or physical compatibility. Adapt proposed symbols and storage choices during discovery. If requirements conflict, preserve Q1–Q29 and the financial invariants, document the conflict, and do not guess at behavior that changes user data.
