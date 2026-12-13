# Post-v2.1 hardening plan

Baseline is `origin/main` at `a41243e`, tagged v2.1.0. The owner reports functional acceptance of v2.0.0 and v2.1.0 in their tested environments. The released tags, production database, sync protocol and app version are outside the patch scope.

| Phase | Evidence to establish | Change boundary |
| --- | --- | --- |
| 0. Discovery | Check public releases, run JVM, Android and Chromium regressions, inspect migration and platform configuration. | Record executed checks, prior results and external dependencies separately. |
| 1. Financial integrity | Reproduce stale subscription confirmation and repeat confirmation through a canonical alias. Review automation rollback, request replay and E2EE regressions. | Fix confirmation guards in `IntelligenceRepository` with a controlled-clock store regression. Leave staged posting and sync write paths in place unless a test shows a failure. |
| 2. Intelligence reliability | Compare a deterministic subscription corpus. Exercise edits, deletes, baseline changes and older spending periods against current position. | Preserve manual review, deterministic evidence and the current position formula. Change the detection heuristic only after measuring the corpus. |
| 3. Privacy and accessibility | Inspect Compose semantics, keyboard paths and the masked Draft Inbox, evidence and assistant controls. | Apply targeted changes to the existing layout and tokens. Use isolated synthetic fixtures for visible and accessibility-tree checks. |
| 4. Performance | Measure synthetic ledgers from 1,000 through 100,000 rows. Inspect SQLite plans for the bounded ledger query. | Use the smallest measured fix. Compare output on the same fixtures and report measurements separately from device targets. |
| 5. Release engineering | Compare published assets and local records. Verify Android alignment, packaging, version parity and available platform checks. | Add CI for the existing Gradle gates. Keep release publication and production credentials outside CI. |
| 6. Regression | Run the executable suites again and review the complete diff. | Record exact commands, results and open checks for physical devices, production signing, hosted Turso and native accessibility. |

The patch requires no database migration. Existing schema 17 backups carry the same local tables. Historical position reconstruction remains owned by Reports.
