# NFC Card Compatibility Test Plan — v2.1.6

The owner conducts all manual acceptance tests. The coding agent prepares the candidate, fixtures, sanitized diagnostics and instructions. All card results start as NOT TESTED; this plan does not certify any provider.

## 1. Test setup and safety

- Use the accepted v2.1.5 baseline and v2.1.6 candidate with known signer/version. Back up the database using the existing safe export or backup mechanism. Verify upgrade compatibility before installing over real data. Use an isolated test dataset for import/reconciliation experiments and, if needed, authorized test sync credentials. Do not uninstall a working copy merely to bypass a signer mismatch. Keep Play Protect enabled.
- Android 16 is the primary target under the Android 14+ policy. Record the phone model, OS/API, candidate SHA/build, APK ABI/variant and hash. Enable NFC, keep the scan screen in the foreground and use one physical card at a time. Test only cards you own or are authorized to read. Remove other cards from the reading area.
- Use official apps as comparison for accessible values (Livin' for Mandiri, BCA mobile/myBCA where supported, wondr for TapCash, BRImo or other issuer-approved channels for BRIZZI). Official apps may enrich history using server data or display it after a delay. Do not assume all fields in an official app can be read locally.
- Compare only actual transactions already made or ordinary purchases/top-ups the owner would otherwise make via authorized channels. Do not perform payment or write operations from BudgetBuddy or run tests that deliberately alter a chip, protected areas or issuer credentials. Avoid unnecessary spending solely for testing.
- Record masked card suffix or local alias, provider, known generation or unknown, issuing variant if known, snapshot time, reported currency/amount, number of history rows, timestamp precision, classification capability, masked or redacted evidence. Never collect full card numbers, UID, raw responses, APDU logs, authentication keys, phone banking credentials or screenshots containing unmasked sensitive data.
- If the phone supports it, test offline reading with Wi-Fi and mobile data disabled but NFC enabled. Compare timestamped official values before and after scanning to distinguish delayed or unrelated activity from errors. Do not use real transactions in synthetic automated tests.

## 2. Compatibility matrix (fill one row per actual profile/card/phone combination)

Use PASS / FAIL / PARTIAL / UNSUPPORTED / NOT TESTED for each capability. Record observed evidence for PASS, exact limitations for PARTIAL, the unsupported capability for UNSUPPORTED and the observed defect for FAIL.

| Provider / profile | Device/API | Detect | Stable identity | Balance | History | Date/precision | Type/ref | Merchant | Offline | Final |
|---|---|---|---|---|---|---|---|---|---|---|
| Mandiri e-money/e-toll — unknown generation | TBD | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED |
| BCA Flazz — unknown generation | TBD | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED |
| BNI TapCash — unknown generation | TBD | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED |
| BRI BRIZZI — unknown generation | TBD | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED |

For each issuer, check differences between generations and whether the card exposes actual transaction history rather than a journal of scans. Note payment/top-up direction, unknown types and the available record window. Do not expect issuer location metadata when it is unavailable locally. One sample cannot establish support for all cards.

## 3. Per-card procedure

Repeat for each physical card; use isolated test ledger and masked alias.

| ID | Steps | Expected |
|---|---|---|
| CP01 | Record reference balance and available history from official channel with time; scan in BudgetBuddy | Accurate supported fields, capability limitations transparent |
| CP02 | Remove and re-tap 3 times, restart app and scan | Stable validated fingerprint/association where supported, no invented identity |
| CP03 | Compare before/after card balance and history without other real activity | No change caused by BudgetBuddy; transport read-only code review separately required |
| CP04 | Compare each visible history row amount, direction/type and precision with corroborated records | Accurate mapping of readable data; unmatched/server-only fields explained, not guessed |
| CP05 | Disable internet (keep NFC on) and scan | Supported local capability works; unsupported/online-dependent result explicit |
| CP06 | Remove card early or cancel; re-tap | Recoverable error/partial; previous valid snapshot retained; no ledger changes |
| CP07 | Scan with feature off, NFC off, then restore | Scanner hidden when disabled; clear NFC setup guidance if active but off |
| CP08 | First-time create wallet using current balance, preview and confirm in test ledger | Correct opening balance once, past rows excluded on subsequent scan |
| CP09 | If history is reconstructible, choose historical import on separate test wallet | Correct preview and final balance; no fabricated opening on incomplete data |
| CP10 | Existing wallet with already-recorded entries, scan and review | Suggested/confirmed matches and missing records; no reset |
| CP11 | Select subset, confirm, repeat scan | Only selected valid entries added; same confirmed entry not duplicated |
| CP12 | Compare projected historical reconciliation with current ledger (including later recorded activity) | Correct cutoff and unresolved status; no silent adjustment |
| CP13 | For a genuine known top-up example, match source transfer or choose explicit classification | No double credit/debit, no unconfirmed income |
| CP14 | Observe a balance-only or unavailable history profile if encountered | Balance-only disclosed; no fake transaction history |
| CP15 | Measure scan time in normal positioning, repeat 3 times and record failures | Actual timings, median and limits, not an artificial pass |

If the scanner result differs from the official reference, first check that comparison times and data windows align. Record the discrepancy without changing expected data or adjusting the card.

## 4. Multi-card and cross-platform acceptance

| ID | Procedure | Expected |
|---|---|---|
| CP16 | Scan all four cards in batch; intentionally skip/retry one failed read | Completed cards retained, one card at a time, no duplicate session rows |
| CP17 | Exit after completed reads, reopen; review combined/default and per-card | Pending restored with correct wallet groups; amounts masked according to privacy state |
| CP18 | Confirm selected from batch test dataset, compare ledger and snapshot per card | Exactly selected effects, explicit unresolved gaps, no hidden adjustment |
| CP19 | Sync normalized pending with authorized isolated Turso dataset, open Windows/Linux Wallet Detail | Contextual review accessible without hardware or enabling entire Draft Inbox; same amounts/candidates |
| CP20 | Confirm on one platform and sync back to Android; rescan same card | Confirmed results reflected once, no duplicate or stale replay |
| CP21 | Disable scan flag on Android and test core wallet, report, budget/STS on devices | Data preserved, no scanning or unrequested activation |
| CP22 | If using two authorized Android devices, scan same card and compare binding | Synced binding where stable identity supported; ambiguity explicit |
| CP23 | Verify candidate upgrade, signing and physical startup; Windows/Linux application launch and everyday core flows | Preserved data and acceptable experience |
| CP24 | If Web staging or hosted mixed-version verification is authorized, review through existing release procedure | Safe behavior or documented open gate; not owner-signed based on agent simulation |

## 5. Evidence log (copy per test)

```text
Test ID:
Owner date/time and zone:
App version/build / SHA / artifact:
Phone model / Android API (or desktop OS):
Provider / known profile / masked alias:
Reference channel and observed-at:
Observed balance / expected balance:
History count / supported fields / precision:
Expected:
Actual:
Outcome: PASS | FAIL | PARTIAL | UNSUPPORTED | NOT TESTED
Elapsed ms (if applicable):
Sanitized evidence / comparison limitation:
Impact / reproduction:
```

## 6. Release decision

A profile can be released with verified balance-only support or labeled unsupported. Advertise history only after verification. Report the tested profiles, sample sizes and device models. Do not claim universal compatibility. Any write risk, duplicate financial entry, incorrect amounts, unsafe binding or data loss is a release blocker. Disable auto-binding when identity is unknown. After verifying the candidate, the owner approves capability limitations and publication. The agent must never sign this checklist for the owner.

Owner acceptance:
- [ ] Actual card matrix completed for available four cards or unavailable explicitly recorded.
- [ ] Read-only behavior and ledger accuracy checked.
- [ ] Batch workflow and repeated scans checked.
- [ ] Android physical installation and upgrade accepted.
- [ ] Windows and Linux integration accepted.
- [ ] Open hosted/staging/signing/mixed-version gates reviewed.
- [ ] Capability descriptions and known limitations accurate.
- [ ] Release approved explicitly.

## 7. Seven-day personal evaluation (optional after use)

Record the cards used, scan sessions, independently known card activity count (when available), valid history rows read, counts selected and actually imported, duplicate matches, unresolved gaps and manual steps avoided. Rate scan ease, batch review, balance accuracy, burden reduction, usefulness and continued willingness (1–5). Aim for 4/5 except accuracy 5/5; target at least 80% of valid read transactions imported without an individual form. Do not count unobservable history as captured. Note whether the feature genuinely reduces the owner's daily effort.
