# BudgetBuddy v2.1.5 — Core Experience & Feature Modularity

**Status:** The owner has approved all 27 GrillMe decisions. Implementation and verification are still pending.

Simple by default. Powerful by choice.

This release aims to make everyday finance management simpler, keep optional tools available, and preserve consistent financial data across platforms. Keep the Calm Finance + Friendly Identity visual direction from v2.1.4.

## Documents and reading order

| Document | Purpose |
|---|---|
| [Feature specification](v2_1_5_feature_specification_document.md) | F01–F20, owner decisions, UX requirements and out-of-scope items |
| [Technical specification](v2_1_5_technical_specification.md) | Domain contracts, synchronization, migration, calculations and architecture |
| [AI implementation prompt](v2_1_5_ai_implementation_prompt.md) | Instructions for the coding agent |
| [Acceptance criteria](v2_1_5_acceptance_criteria.md) | Testable requirements and the owner's manual acceptance checklist |
| [KMP learning specification](v2_1_5_kmp_learning_specification.md) | Kotlin lessons based on the actual implementation |
| [Git document](v2_1_5_git_document.md) | Proposed branch, commit, pull request and release drafts |

## Development workflow

1. Extract this folder to your development documentation directory without overwriting existing repository documents.
2. Give the coding agent all seven documents. Start with the AI implementation prompt.
3. The agent completes Phases 0–7 without routine approval between phases. If conflicting requirements, risk of data loss, a material schema/protocol change or an unapproved security decision blocks a task, the agent reports the blocker and continues independent work.
4. The agent provides automated test evidence, build artifacts, an implementation report, a KMP walkthrough and release drafts. The owner performs manual acceptance on Android, Windows and Linux.
5. Review the complete results. The owner separately authorizes commits, pushes, the pull request and publication.

## Baseline and versioning

The approved target is **v2.1.5**. The previously reported baseline was v2.1.4 build 23 with schema 17; this does not establish the current repository state. Build 24 is a candidate if 23 is still the latest build. Verify the tags, branch and actual versionCode before changing metadata. Do not reduce versionCode or assume v2.1.4 was published. Keep the existing schema and sync protocol where possible. Demonstrate the need for any change and obtain the owner's decision if it affects compatibility.

## Which document takes precedence?

The feature specification records the owner's GrillMe decisions. The technical specification describes compatible implementation rules, the acceptance criteria define how to verify them, and the prompt governs the development process. If the repository conflicts with these requirements, document the evidence and make the smallest safe correction or report a blocker. Do not invent APIs or silently change product intent. The Git document contains drafts, not test results.

This package contains documentation only. It does not modify the repository, include an APK or establish that testing or publication succeeded.
