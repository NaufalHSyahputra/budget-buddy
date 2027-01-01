# Technical Specification — BudgetBuddy v2.1.6

The product scope is approved. The implementation design is proposed and has not been validated against the source. See the feature specification for Q1–Q29. Inspect the accepted v2.1.5 checkout to identify actual classes, SQLDelight schema, sync protocol and version metadata.

## 1. Architecture and ownership

| Boundary | Responsibility |
|---|---|
| Android source set | Foreground NFC session, tag connection, read-only provider adapters, transport error mapping |
| Shared domain | Normalization, capability interpretation, binding constraints, deduplication, import planning, historical reconciliation |
| Shared application state | Scan orchestration, pending review state, confirmation commands, feature availability |
| Existing ledger services | Atomic financial writes, transfers, adjustments, validation, undo/edit/delete |
| Existing persistence and sync | Durable candidates, evidence, binding, decisions, encryption, conflict resolution |
| Compose presentation | Wallet context, scan UI, review, masking, localization and accessibility |

Inject interfaces at the composition root or through the existing DI mechanism. Use expect/actual only where justified. Do not introduce a parallel transaction repository or force an architectural rewrite. Identify reusable components in the existing notification, OCR and draft code. Add NFC as another adapter and preserve those sources. Preserve old behavior and consent rules. Stable business logic should be testable without NFC or a network.

## 2. Read-only Android transport (F01–F04, F09–F10)

Declare NFC hardware optional and use the platform NFC API so normal app installation does not require NFC. Check whether the adapter is present and enabled on demand. Provide a link to system settings and refresh the state on return. Activate reader mode only for the explicit visible scan screen and resumed activity. Release on pause, cancel, feature disable, completion or disposal, including exception paths. Move blocking communication off the UI thread, set bounded timeouts and close connections in finally. Allow one active read at a time and use the session generation to discard stale callbacks. Do not intercept unrelated cards during normal startup.

Use provider-specific read-only operations only after documenting provenance, supported card profiles, access conditions, licensing and allowed command semantics. Do not perform writes, authentication bypass, key recovery, emulation, top-up, or private-bank API access. No proprietary binary or unexplained command sequences. A transport allowlist and tests must demonstrate that all reachable production operations are read-only. Return explicit errors for unsupported or unknown profiles. Never guess the brand from a UID or fabricate a decoded result. Validate length, status, encoding, bounds, signedness, currency, type and sequence wrap; invalid payloads cannot enter the ledger. A read of a bank debit/credit card must not be treated as stored value.

Suggested state machine:
```
Idle -> CheckingAvailability -> WaitingForCard -> Reading
Reading -> Success | Partial | Unsupported | RecoverableFailure
Success/Partial -> WaitingForCard (batch) | Review
RecoverableFailure -> Retry | Skip | Cancel
Review -> Confirming -> Confirmed | StaleReview | Conflict | Failed
Any scan state -> Cancelled (release transport)
```
Deduplicate repeated callbacks within one physical presentation without suppressing deliberate re-scans. A partial result identifies which fields were read successfully. A timeout or fabricated zero must never replace a previous valid snapshot. Persist completed normalized evidence before progressing to the next card. Hardware status and active session stay local.

## 3. Logical domain model (F05–F13, F20–F22)

The records describe the logical model. Reuse existing repository types and tables where suitable, document the mapping and explain any new storage.

| Entity | Essential fields and constraints |
|---|---|
| Card identity | Namespace/provider, validated profile, versioned pseudonymous fingerprint, optional masked suffix, identity quality |
| Capabilities | Per-profile/observed balance, history, timestamp precision, type, reference/counter, merchant, verification status |
| Binding | Card fingerprint and wallet ID, lifecycle/revision, active/unlinked; uniqueness on each active side within dataset |
| Snapshot | Stable ID, card reference, observed-at instant and zone, exact balance/currency, quality, history coverage, association with wallet if confirmed |
| Candidate | Source evidence ID, normalized economic fields, optional original timestamp & precision, suggested/effective date, type/direction, amount, currency, optional provider reference, matching status, validation status |
| Import decision | Stable candidate/evidence ID, scope, pending/confirmed/matched/rejected/deleted/restored disposition, linked ledger ID(s), revision |
| Evidence link | Stable source identity, ledger transaction ID, source type, minimal normalized provenance; not raw NFC response |
| Reconciliation | Snapshot ID, ledger cutoff/known ordering, observed and projected values, unresolved difference, decision and ledger revision |
| Initialization | Binding/wallet reference, cutover instant/window, method, proven opening balance and historical coverage; explicit user consent |

No full card identifier, raw APDU exchanges, secret, credential or payment instrument data in durable logs or exported fixtures. Derive a domain-separated keyed fingerprint from validated stable card identity, using an existing dataset-scoped secret mechanism if suitable; design key rotation/versioning and cross-device equivalence without exposing keys. Plain hashes of low-entropy numbers are not sufficient privacy protection. Do not invent cryptography or silently generate per-device identities that prevent matching; document an alternative safe manual path if stable private identity cannot be established. Masked suffix is for display only.

Use the existing validated money representation without introducing floating-point rounding errors. Preserve currency, direction, time zone and timestamp precision, and distinguish unknown values from zero. Do not perform implicit currency conversion. For an unknown date, suggest the scan date and require confirmation, including bulk confirmation if applicable. Preserve the uncertainty of the original date.

## 4. Binding and initialization

Synchronize bindings as business data and keep the feature flag local. Enforce one-to-one active links in application and persistence/sync layers. If a binding conflicts with one from another device, ask for resolution, preserve all ledger data and revalidate the pending review association. Do not silently overwrite the binding. Unlink/rebind must not rewrite prior transaction provenance. Inspect archived/deleted wallets and invalid references; no commit to unavailable wallets. Manual selection is explicit and scoped to review; never enable automatic binding based on a weak identity.

New wallet current-balance path: use verified snapshot B at cutoff t as an explicit opening balance via existing ledger semantics; exclude pre-cutover activity from future automatic import and retain enough evidence to stop repeated old records becoming new. For unknown ordering or cutoff overlap, require review. Do not claim all historical transactions were captured. Historical path: only if selected history is sufficiently ordered, complete over the proposed interval and financially reconstructible. Let B_end be the verified end balance and signed deltas D_i over the interval. Opening balance B_start = B_end − sum(D_i). Validate currency, allowed signs, fee semantics and ordering; show preview. Never initialize B_end and add the same past activity again. If insufficient evidence, fall back to current balance or unresolved/manual setup.

Example (IDR): observed 75,000; confirmed interval top-up +50,000, expenses −30,000; reconstructed opening 55,000, ending 75,000. Funding source still requires classification; reconstruction alone does not establish bank origin.

For existing wallets, preserve the opening balance and user configuration. Link existing entries, review missing history and reconcile at the snapshot time. Do not overwrite current balance, change historic entries without confirmation, or insert a second opening balance. Existing setup and imports must use atomic financial service operations.

## 5. Capture and matching (F11–F17, F19)

Normalize and validate evidence, find matches, classify candidates, then review and confirm. Proposed statuses:
- Confirmed duplicate: authoritative stable reference or proven existing evidence link; skip additional posting.
- Possible duplicate: plausible overlap but insufficient evidence; ask user.
- Confirmed new: strong distinct identity or sufficient reviewed evidence; eligible for confirmation.
- Insufficient evidence: hold or inspect, no automatic decision.

Use source-specific stable identifiers only when semantics and reset/wrap/reuse behavior are evidenced. Namespace by provider, card, profile and identity version with an unambiguous encoding. Amount, time and merchant together do not uniquely identify a transaction. Identical records in a single scan may represent distinct transactions. Preserve their multiplicity and available ordering. A snapshot row offset alone is unstable across rolling windows. Keep imported/rejected/deleted identity records (minimal tombstones) so repeated scans do not revive them. Re-import or restore is an explicit action with current duplicate checks. Editing ledger fields preserves evidence association.

Match across sources using existing ledger entries and pending candidates. Compare type, amount, currency, wallet direction, reference, time precision and context. A matching amount/date is a suggestion, not proof. Attach evidence to an existing logical transaction upon verified match/explicit review; never create another payment to represent an evidence row. Do not silently merge unrelated expenses. Existing manual/OCR/notification sources remain usable.

For top-ups from an owned source wallet, use the existing transfer service to post both sides of one logical transfer atomically. Record a separate fee only when supported by evidence or confirmation. If an existing notification or manually recorded transfer matches, link evidence and avoid a second transfer. If only one side exists, use the supported correction workflow and show a preview before making any correction. Unknown source may be assigned an owned wallet or explicitly classified external funding according to existing policy; otherwise leave pending. Do not treat an unknown credit or refund as salary/income.

Auto-categorization: use existing enabled rules (respect feature state and user selection). Suggestions must not manufacture merchant facts from amounts, transport habits or terminal IDs. Known payment with no category can use Uncategorized after confirmation; unknown economic type cannot post until resolved.

## 6. Confirmation, concurrency and sync (F12, F15, F20–F22)

A reviewed batch carries wallet/candidate IDs, selected decisions, effective dates, categories, relevant ledger/binding revisions and projected deltas. Before committing, reload and validate the current ledger, pending disposition, bindings, feature availability, source wallet and identity. If relevant state has changed, recalculate the plan and require confirmation for any changed effects.

Use transaction boundaries for each explicit confirmation unit (combined selection or per-card); preserve all-or-nothing effect for the selected unit or document any existing atomicity limit and keep failed items visibly pending with no hidden partial ledger write. Assign stable command/idempotency keys and canonical ledger identity where proven. Commit financial rows, decisions and evidence links atomically. Return the existing result on retry. Transfer legs must never diverge. Cancellation after commit must report committed outcome, not retry creation. Persist failure/retry state without treating uncommitted items as confirmed.

Do not use last-write-wins for competing financial writes. Prove convergence when two devices confirm independently while offline, then synchronize in both orders and replay operations. Stable candidate ID alone is insufficient if ledger IDs differ or encrypted payloads overwrite decisions. Inspect existing merge protocol, uniqueness and tombstone semantics. Use deterministic financial identity and atomic/convergent operations if supported; for conflicting amounts/edits/classifications or unresolved stable identity, preserve evidence and conflict, block unsafe finalization until synchronized/explicitly resolved. If existing protocol cannot guarantee one logical entry, keep affected confirmations pending or use an existing safe coordination mechanism; never invent a central service or silently duplicate then compensate. Single-device local confirmation can be allowed where scope and identity are provably safe. No arbitrary wall-clock LWW for competing ledger writes or card binding conflicts.

Sync only normalized minimal financial records, binding, pending, snapshot/evidence, decisions and wallet settings. Preserve existing authorization and E2EE boundaries. Keep device flags, NFC hardware, diagnostics, shortcut/reminder and active transport local. No raw dump or full card ID in payloads/backups. Refresh after pull; do not resurrect deleted/rejected records or re-enable features. Make pending review recoverable across supported platforms. Hardware absence differs from an explicit local review suspension; derive scanner and review capability separately using existing feature modularity without auto-enabling Draft Inbox. Document exact mapping discovered.

Identify the v2.1.5 schema and remote protocol. Prefer additive changes and minimal new storage. Test migration with representative synthetic data, exact balance checks, rollback/failure scenarios, offline upgrade and mixed-version E2EE. Do not assume older clients preserve unknown records. If not safe, use proven version negotiation/safe refusal before writing; require owner awareness before publication. No production database access without specific authorization.

## 7. Historical reconciliation (F07–F08, F13, F18–F19)

For valid snapshot S at observed time t, define L(t) as ledger balance at cutoff t with existing transfer/adjustment semantics and deterministic ordering. For selected, validated candidates not yet posted at t, P(t) = L(t) + sum(eligible signed deltas through t). Difference = S.balance − P(t). Separately calculate projected current ledger using all applicable selected deltas through now. When a review is delayed, compare balances at the original snapshot cutoff. Same-day transactions without precise ordering, unknown timestamps or uncertain scan clock may prevent reliable historical comparison; show uncertainty and do not suggest an automatic adjustment. Preserve negative differences and exact amounts. A reconciled status describes the snapshot/cutoff, not a live bank balance.

Example: the Dec 19 snapshot and ledger balance were both 100,000. Later expenses of 15,000 and 10,000 leave 75,000 today. The historical difference is 0 and the current ledger balance is 75,000, so no adjustment is needed.
If the snapshot is 80,000 and the reliable projected balance at the cutoff is 100,000, the unexplained difference is −20,000. Offer unresolved, explicit balance adjustment (non-income/expense by default where existing domain permits) or reviewed true expense if known. Positive difference follows analogous classification; do not infer income. Adjust through an auditable ledger command at the agreed cutoff/date with preview; revalidate against latest state and avoid duplicates. If later history explains a prior adjustment, offer explicit correction, not another silent expense.

Detect gaps using supported record counters, window continuity and balance evidence. Distinguish known gaps, possible gaps and unknown coverage. Do not invent missing transactions. Allow partial imports when the financial evidence supports them. Do not equate matching balances with proof of complete history (offsetting activities may be missing).

## 8. Invariants (release blocking)

| ID | Invariant |
|---|---|
| INV-01 | Scan never mutates ledger before explicit confirmation. |
| INV-02 | No write to a physical card. |
| INV-03 | One logical financial event cannot post twice. |
| INV-04 | Owned-wallet transfer is not income/expense. |
| INV-05 | Snapshot is not a ledger replacement. |
| INV-06 | Unexplained difference never fabricates an expense. |
| INV-07 | Failed scan never replaces valid snapshot with zero. |
| INV-08 | Scan date and transaction date remain distinct. |
| INV-09 | Disabling NFC never changes financial totals. |
| INV-10 | Reconciliation respects the snapshot cutoff. |
| INV-11 | Deletion/rejection preserves re-import prevention. |
| INV-12 | Uses exact monetary arithmetic consistent with existing domain. |

## 9. UX diagnostics, security and performance

Show scanner status, partial capabilities and freshness. Offer retry when it can help. Treat an unknown profile as unsupported and keep the app usable. Use existing masking/accessibility, localization, theme and form styles. Hide sensitive amounts from optional reminder notifications by default. Respect dismissals for the same day or gap. Do not scan in the background. Do not add mandatory Home sections. Limited local diagnostics only: sanitized provider/profile, stage, outcome, elapsed time; no raw bytes, full identifier or secret. Retain only evidence needed for ledger audit and pending lifecycle; minimal dedup tombstones remain until safe explicit cleanup. Raw responses stay ephemeral and are discarded promptly.

Measure the candidate against the v2.1.5 baseline using the same variant, ABIs, signer/configuration, runtime environment and data. Record the run count and medians. Targets are an APK delta of ≤1 MB (state the unit), median cold startup regression of ≤5%, a physical single-card read of ≤3s and a four-card batch of ≤30s under defined conditions. No NFC initialization/startup jobs/background polling, dependency bloat, or new AI models. Benchmark scan separately from review time and report failures/partial outcomes. Report missed targets for the owner to review and approve any justified performance exceptions. Financial and security invariants remain mandatory.

## 10. Discovery leads (not verified implementations)

- Android NFC documentation: https://developer.android.com/develop/connectivity/nfc/nfc ; https://developer.android.com/reference/android/nfc/NfcAdapter
- Mandiri official history description: https://www.bankmandiri.co.id/en/livin/edukasi/cara-cek-riwayat-transaksi-e-money
- BCA mobile: https://www.bca.co.id/id/individu/layanan/e-banking/BCA-Mobile
- BNI TapCash: https://wondr.bni.co.id/fitur/tapcash
- Candidate references: https://github.com/agusibrahim/prepaidcard_reader ; https://pub.dev/packages/prepaid_lib_flutter_null_safety

These links were identified during product exploration, not audited here. Official-app features do not prove offline third-party access. Inspect licensing, actual read-only implementation and profile-specific evidence before any adaptation. Never infer support from marketing or generated fixtures alone. Do not add Flutter runtime.
