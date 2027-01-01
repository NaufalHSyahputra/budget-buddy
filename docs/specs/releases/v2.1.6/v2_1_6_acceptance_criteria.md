# Acceptance Criteria — BudgetBuddy v2.1.6

All criteria start with status NOT RUN. For each test, record the command, fixture, expected and actual results, variant and exit status. Use PASS, FAIL, PARTIAL, UNSUPPORTED or NOT RUN. Reserve UNSUPPORTED for card capability limitations established by evidence; financial and security failures must not be classified as unsupported. Use synthetic or authorized sanitized data for automated tests. The owner conducts physical tests.

## 1. Functional and engineering cases

| ID | Feature | Given / When / Then |
|---|---|---|
| AC01 | F01,F03 | Given each target provider/profile, record protocol provenance and capability status; no unsupported capability advertised, no synthetic fixture marked physical. |
| AC02 | F02,F04 | Open the scanner with NFC unavailable or disabled. Show the state and a settings link where applicable. Verify that a device without NFC can still install the app and use the normal ledger. |
| AC03 | F02 | Test starting and canceling, backgrounding, rotation/navigation, timeout and tag loss. The transport closes when needed, and late callbacks cannot change the next session. |
| AC04 | F01–F03 | Test malformed or short payloads, overflow, unknown types and unsupported profiles. Errors remain bounded; the app does not crash, guess values or write to the ledger. |
| AC05 | F01–F03,F22 | Inspect and exercise reachable transport operations; only proven read-only operations, no write/auth bypass, raw/full identity logs or secrets. |
| AC06 | F04 | On a new device and after upgrade, verify the newly introduced optional flag defaults to off. Normal Home/startup does not initialize NFC. Disabling during a scan stops the reader, hides scan UI/settings/shortcut/reminder and preserves balances. |
| AC07 | F05,F06 | First card scan shows bind/create/scan-only; explicit wallet selection, one-to-one enforcement; inspect only does not create financial records. |
| AC08 | F05,F20 | Conflicting binding from two devices does not silently replace active link; preserve ledger, require explicit resolution; unlink/rebind leaves history intact. |
| AC09 | F06,F20,F22 | Verified stable identity maps across authorized devices; masked display, no full ID/raw dump/secret in database, payload, log or fixture; weak identity cannot auto-bind. |
| AC10 | F07 | New wallet current-balance setup posts opening amount exactly once with explicit consent; pre-cutover history is not added again on subsequent scan. |
| AC11 | F07 | Historical setup reconstructs opening amount from sufficiently complete selected window; preview correct end balance; incomplete/uncertain window cannot fake reconstruction. |
| AC12 | F07,F14 | Existing wallet with history binds without reset; match existing entries and offer only missing/ambiguous rows; preserve explicit wallet settings. |
| AC13 | F08,F18 | Keep a successful snapshot separate from the ledger balance. A failed or partial read cannot replace a valid snapshot with zero. Accept an actual known zero balance. |
| AC14 | F09 | Wallet-scoped scan detects binding mismatch and asks for decision; no silent post to another wallet. |
| AC15 | F10,F13 | Batch successes survive one failed card, retry/skip/cancel; repeated callback does not add card twice; persisted completed candidates survive restart. |
| AC16 | F11,F12 | Normalize exact amount/currency/direction and provenance; unknown fields stay unknown, known expense may use Uncategorized; unknown economic type remains pending until explicit resolution. |
| AC17 | F12 | Combined and per-card selection, bulk date/category, exact projected totals; deselected items remain pending; confirm only selected eligible unit. |
| AC18 | F11,F12,F18 | For a missing date, suggest the scan date and require explicit acceptance. Retain timestamp precision and do not invent a historical timestamp. |
| AC19 | F13 | Rolling window or partial history shows known/possible gap or unknown coverage; valid candidates can import; no invented gap transactions. |
| AC20 | F14,F19 | Repeated scan with proven stable refs skips existing entries; two equal amount/time records with distinct refs both import; weak match stays ambiguous. |
| AC21 | F15 | Test double tap, retry, restart, cancellation after commit and repeated sync. Expect one logical entry with matching decision and evidence. A failure before commit leaves no partial financial effects. |
| AC22 | F15,F20 | Two offline devices confirm same stable event; sync A→B and B→A, retries and replay converge to one logical entry and exact balances. If unsupported, assert safe pending/refusal instead, not duplicate. |
| AC23 | F15,F20 | Competing classification, wallet or binding changes during offline review/sync do not overwrite ledger blindly; review conflict or defer unsafe confirmation. |
| AC24 | F16,F17 | Manual transfer, NFC top-up and notification for same event match to one logical transfer with separate evidence; no extra income or expense. |
| AC25 | F17 | Unknown top-up source requires owned wallet selection, explicit external-funding classification or unresolved; known fee/refund correctly classified, no inferred income. |
| AC26 | F18 | Old snapshot compared against historical cutoff; later wallet activity does not create false difference; current projection shown separately. |
| AC27 | F18,F19 | Unexplained positive/negative difference not auto-posted; explicit adjustment or known expense/income selection uses audit-traceable ledger flow, or unresolved. |
| AC28 | F19 | Edit preserves evidence; delete/reject stays suppressed on scan and sync; explicit restore/re-import rechecks identity and does not duplicate. |
| AC29 | F12,F15,F18 | Change the ledger or binding revision after review. The app reloads and recomputes the plan, and requires confirmation of changed effects. A stale adjustment cannot commit without revalidation. |
| AC30 | F20,F21 | Pending sync Android→other platform; contextual Wallet Detail review without NFC hardware or Draft Inbox enablement, no flag synchronization; explicit review suspension respected. |
| AC31 | F22 | Upgrade from accepted v2.1.5 synthetic database preserves every core row/relationship and exact totals; rollback/failure safe, no reset. |
| AC32 | F20,F22 | Test mixed-version sync + E2EE: unknown entities preserved or safe refusal before unsafe mutation; payload authorization, no raw/full ID leak, replay and deletion behavior. |
| AC33 | F23 | Shortcut only when enabled/capable; freshness is last-known snapshot not live; auto-categorization respects enabled existing rules and user edits; scheduled reminder opt-in, passive prompt dismissible, no repeated same-day/gap nag. |
| AC34 | F23,F24 | Check masking (including review, card suffix/amounts per policy, diagnostics), keyboard focus, accessibility semantics, narrow screens, large font, theme and translation; no additional primary nav. |
| AC35 | F04,F24 | Compare matching baseline/candidate universal/primary artifacts and startup benchmark; no new startup initialization, background polling, heavy dependency/model; report delta and budget. |
| AC36 | F24 | Regression cases: manual transaction, receipt OCR, notification review-only, transfers, budget/cycle, Safe-to-Spend, favorites, sync and feature flags unchanged except approved scope. |
| AC37 | F24 | Build supported targets according to repository; validate package, version, alignment, signer classification, artifact hashes, migrations, CI config; record unavailable gates. |
| AC38 | F24 | Implementation report, compatibility plan, KMP walkthrough with actual code, owner checklist and Git drafts match evidence; no physical/hosted claim without results. |

## 2. Deterministic financial fixtures

All amounts are synthetic IDR values represented as exact integers. Run the fixtures through the existing ledger domain. Verify ledger row and transfer counts, net worth, wallet balances and income/expense reports as well as the UI.

| Fixture | Inputs / scenario | Expected |
|---|---|---|
| T01 | New card current snapshot 75,000; tap twice and confirm once | Opening 75,000 once; historical entries before cutover excluded |
| T02 | Snapshot 75,000; reconstructible window +50,000 top-up, −30,000 spending | Opening 55,000; final 75,000; transfer classified separately |
| T03 | Snapshot 75,000; history incomplete or unordered | No invented opening; current balance option or unresolved |
| T04 | Existing wallet 100,000, matching historic manual expense | No reset or duplicate; attach evidence on confirmed match |
| T05 | Ledger 200,000; expenses 25,000 + 10,000 + 30,000; card 135,000 | 3 expenses, projected 135,000, difference 0 |
| T06 | Ledger 100,000; snapshot 80,000; no known history | Difference −20,000; no change before explicit adjustment |
| T07 | Explicit −20,000 non-expense adjustment from T06 | Wallet 80,000; no expense/income change if existing adjustment semantics permit |
| T08 | Explicit known expense −20,000 instead of adjustment | Wallet 80,000, expenses +20,000 exactly once |
| T09 | Bank 5,000,000; card 50,000; owned top-up 100,000 | Bank 4,900,000; card 150,000; net assets unchanged, expense/income zero |
| T10 | T09 top-up notification, manual ledger and NFC evidence | One logical transfer, no double debit/credit |
| T11 | Two independent card payments of 3,500 same minute with distinct verified refs | Both valid; expenses 7,000 |
| T12 | Same nominal/time with no stable ref; possible overlap | Needs review, no automatic reject or post |
| T13 | Stable ref repeated in rolling window | One financial entry, no second delta |
| T14 | Missing timestamp, scanned Dec 21 | Pending until explicit date approval; metadata marks suggestion |
| T15 | Snapshot Dec 19 100,000; ledger then 100,000; later expenses 25,000 | Historical difference 0; current balance 75,000 |
| T16 | Same date, unknown ordering relative to snapshot | Uncertain cutoff, no automatic adjustment |
| T17 | Batch 4 cards: 2 success, card 3 lost, card 4 pending | 2 successful results durable; retry/skip card 3; no ledger before confirm |
| T18 | Valid snapshot 125,000 then read timeout | Snapshot 125,000 stays; failure state |
| T19 | Successful actual zero balance | Zero shown as valid; not confused with failure |
| T20 | Duplicate stable event confirmed concurrently on 2 offline DBs | One logical event after sync or safe pending until resolved |
| T21 | Confirmed event deleted, then scanned and synced again | Suppressed pending explicit restore; no resurrection |
| T22 | Rejected candidate on A, stale pending on B | Rejection respected or explicit conflict; not automatic post |
| T23 | Two cards bind same wallet concurrently | One resolved active binding; conflict retained; prior ledger intact |
| T24 | Confirm one selected candidate and fail transaction mid-write | No orphan decision or transfer leg; retry safe |
| T25 | Snapshot 80,000; projected 90,000 after selected expense | Remaining −10,000 unresolved; do not force balance |
| T26 | Unknown credit 50,000/refund | No automatic income; explicit classification |
| T27 | Import a known payment with no merchant/category | Uncategorized if accepted; no fabricated merchant |
| T28 | Current balance setup then toggle NFC off | Core totals/budget/STS unchanged; no scanner operations |
| T29 | Candidate from archived wallet or binding changed before confirm | Revalidate, block stale selection, preserve pending |
| T30 | Counter reset/wrap with same ref on distinct proven events | Do not assume uniqueness; use validated identity or review |

## 3. Traceability for financial invariants

| Invariant | Required cases |
|---|---|
| INV-01 | AC07, AC15–17; T17 |
| INV-02 | AC05 and compatibility safety test |
| INV-03 | AC20–24, AC28; T10–13,T20–24 |
| INV-04 | AC24–25; T09–10 |
| INV-05 | AC10–13, AC26; T01–04,T15,T18 |
| INV-06 | AC19,AC27; T06,T25 |
| INV-07 | AC13; T18–19 |
| INV-08 | AC18; T14 |
| INV-09 | AC06,AC30,AC36; T28 |
| INV-10 | AC26,AC29; T15–16 |
| INV-11 | AC28,AC32; T21–22 |
| INV-12 | AC16–17,AC24–27,AC31; exact deltas across fixtures |

## 4. Performance protocol

Compare accepted v2.1.5 and the candidate on the same machine/device, ABI set, build variant, signing/configuration, ledger fixture, app state and startup endpoint. Where feasible, record at least ten comparable cold runs per build, including the median and raw values. Separate initial display from usable Home when measurable. Do not cherry-pick runs or report emulator measurements as physical measurements. Target an APK delta of ≤1 MB (report exact bytes and the MB definition) and median cold startup regression of ≤5%. Physical targets are ≤3s for one compatible card and ≤30s for a four-card batch. Measure from ready-to-read through the last successful or partial result. Exclude review time, define card repositioning intervals and report the failure rate. The owner times physical cards; the automated harness reports sanitized timestamps. Document unavailable or missed targets and submit any proposed exception for owner review.

## 5. Owner and publication gates

The owner manually checks physical Android 16, the four actual cards using the compatibility plan, contextual review and sync on Windows/Linux, and overall UX. Back up data, verify signing and physical upgrade compatibility, and check exact ledger preservation. Avoid destructive uninstallation when compatibility is uncertain. Web staging, hosted CI, production artifact/signing, and authorized mixed-version Turso/E2EE remain separate gates where applicable. Mark unrun clearly. Every critical financial/privacy/compatibility safety failure blocks publication; unsupported history may be accepted if honest and read-only balance works. If a provider is fully unsupported, disclose that too and let owner evaluate release usefulness. Do not publish until owner approval and all mandatory publication gates are accepted.

Seven-day personal assessment (owner): scan ease ≥4/5, batch review ≥4/5, balance accuracy 5/5, reduced manual burden ≥4/5, usefulness ≥4/5, continued willingness ≥4/5; target ≥80% valid successfully read transactions without individual forms. Count successfully read vs actually known card transactions separately, so balance-only does not inflate import coverage. This is a product evaluation after use, not a prerequisite for agent freeze.
