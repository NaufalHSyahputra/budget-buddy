# Git & Release Document — BudgetBuddy v2.1.6

Draft only. Do not commit, push, merge, tag, publish or release without explicit owner permission. Revise the intended-scope descriptions to match verified implementation and limitations before use. Identify the accepted v2.1.5 revision and obtain the actual SHA, build number, schema and protocol from the repository.

## Branch name

```text
feat/v2.1.6-smart-card-seamless-capture
```

Create or use this branch only after confirming the baseline and checking the workspace. Preserve user changes. If the branch already exists, inspect it without overwriting it.

## Commit message

```text
feat: add NFC smart card wallet and batch transaction capture

- add optional Android NFC scanning with capability-based card readers
- link cards to wallets and retain privacy-preserving scan evidence
- add single and batch review, transfer matching and balance reconciliation
- preserve ledger integrity through deduplication and safe sync
- add verification, compatibility checklist and KMP learning documentation
```

Adjust the commit body to reflect actual changes. Make separate logical commits only when the owner explicitly authorizes Git writes.

## PR title

```text
feat(v2.1.6): Smart Card Wallet & Seamless Capture
```

## PR description (draft)

### Summary

BudgetBuddy v2.1.6 aims to reduce manual entry of contactless stored-value payments. The planned Android NFC scanner is optional. Users can scan supported cards and review available transactions through the shared capture workflow before posting them to the existing ledger.

### Changes

- Capability-aware read-only scanning for evaluated Mandiri e-money/e-toll, BCA Flazz, BNI TapCash and BRI BRIZZI profiles.
- Card-to-wallet linking, manual selection and initialization with current balance or reconstructible history.
- Single/batch scanning, durable pending review, bulk confirmation, duplicate detection and source matching.
- Time-aware balance reconciliation, explicit adjustments and transfer classification.
- Sync of minimal normalized financial evidence and binding with contextual cross-platform review.
- Optional shortcuts and reminders, feature modularity, targeted code improvements and learning documentation.

Update these bullets to match the verified changes. Distinguish balance-only from history support and omit claims about unsupported features.

### Financial and privacy safeguards

Card operations are read-only, and all financial posting requires confirmation. Sync and logs must exclude raw card dumps and unmasked card IDs. Scanning must not overwrite the ledger balance. Existing transfer and accounting rules continue to apply. Financial integrity and safe mixed-version behavior are mandatory release gates.

### Verification (fill with evidence)

| Item | Result |
|---|---|
| Accepted baseline SHA | TBD |
| Candidate SHA/version/build | TBD |
| SQLite schema and sync protocol | TBD |
| Automated test count / failed / skipped | NOT RUN |
| Migration and exact ledger balances | NOT RUN |
| Offline concurrent import and replay | NOT RUN |
| Hosted mixed-version sync/E2EE | NOT RUN |
| Android / Windows / Linux / Web build | NOT RUN |
| APK delta / cold startup median delta | NOT RUN |
| Physical card compatibility matrix | NOT TESTED |
| Owner manual acceptance | PENDING |
| Signed upgrade / artifact verification / hosted CI | PENDING |

### Compatibility and known limitations

Insert the verified provider/profile matrix. Include missing fields, balance-only and unsupported profiles, history window and timing limitations, and any constraints on safe offline confirmation. Clearly distinguish synthetic and physical evidence.

### Checklist

- [ ] F01–F24 traced to changes and evidence.
- [ ] Financial invariants INV-01–12 verified.
- [ ] Schema/migration/sync changes justified; old version behavior safe.
- [ ] No credentials/raw sensitive data/generated artifacts accidentally tracked.
- [ ] Candidate artifact hashes/signing lineage documented.
- [ ] Owner physical Android, four cards, Windows/Linux acceptance.
- [ ] Mandatory hosted/staging/signed upgrade gates resolved or owner-approved where appropriate.
- [ ] Actual compatibility and release notes reviewed.
- [ ] Owner authorizes publication.

## Release title

```text
BudgetBuddy v2.1.6 — Smart Card & Seamless Capture
```

## Release description (conditional draft; publish only after verification)

### What's new

The optional Smart Card Wallet feature lets users scan compatible prepaid cards on Android, review available transactions in batches and reconcile recorded wallet balances. This reduces the need for individual transaction forms.

- Single-card and batch scanning for verified card profiles.
- Optional card-to-wallet linking and automatic recognition where stable card identity is available.
- Review before import, duplicate prevention and matching against existing top-ups and transfers.
- Scanned balance and reconciliation status, with transparent differences and history limitations.
- Contextual review of synchronized records on supported desktop and Web platforms.
- Optional scan shortcuts and gentle reminders.

### Compatibility

Android 14+ is supported. NFC hardware is required only for physical scanning. Windows, Linux and Web can review supported synchronized records. The NFC feature is disabled by default. Actual supported providers/generations and balance/history capabilities: **insert owner-verified matrix here**. Some cards may only expose a balance; card history can be limited or unavailable. A scan is a point-in-time observation, not a live balance feed.

### Important notes

BudgetBuddy reads supported cards without writing to them and does not process payments or top-ups. Financial entries require explicit confirmation. Where identity or history is uncertain, the app requests review or leaves the difference unresolved.

### Upgrade and artifacts

Insert verified version/build, schema/sync compatibility, migration/backup guidance, signed artifacts, exact sizes, SHA-256 checksums and supported platforms, based on actual build output. Do not publish unverified or unsigned upgrade artifacts as production-ready.

### Known limitations

Insert actual card compatibility, offline conflict handling restrictions, outstanding non-blocking limitations and performance measurements. Do not delete caveats merely to improve release copy.

## Publication policy

The implementation freeze starts owner acceptance. The owner manually tests Android 16 and physical cards, Windows and Linux. Record the outcome of hosted CI, Web staging, signed upgrade, authorized Turso/E2EE and other mandatory release gates. Hold publication for unresolved integrity or security issues. Claim history support for all four cards only if evidence supports it.
