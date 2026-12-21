# BudgetBuddy v2.1.5 — Acceptance Criteria & Release Gates

Status: proposed test contract for the approved scope. Tests have not been run. All F01–F20 are mandatory. Record PASS / FAIL / BLOCKED / NOT RUN for each criterion, with the actual test/location, command, exit code and notes. Only the owner may mark a manual acceptance item as PASS. Use synthetic data and protect ledger and notification secrets.

## 1. Feature acceptance matrix

| ID | Scope | Given / When / Then |
|---|---|---|
| AC01 | F01 | Given clean data on each supported platform, when started, then core is available and optional flags are off; sync configuration is available but no sync connection forced. |
| AC02 | F01 | Given existing device with explicit or implicit effective old defaults, when upgrading, then effective choices and financial data remain unchanged. |
| AC03 | F01/F11 | Given new linked device and existing optional data, after successful restore show supported feature suggestions once, none preselected; skip keeps core only, selecting enables only selected items, restart does not repeat. |
| AC04 | F02/F06 | Given flag off/unsupported/setup incomplete/ready, resolve corresponding state consistently from inputs; repeated evaluation and capability changes do not create global side effects. |
| AC05 | F02/F03 | Given disabled optional feature, all inventoried navigation/settings/form/home/shortcut/widget surfaces absent; direct route/shortcut cannot bypass availability; show safe return path. |
| AC06 | F03/F06 | Given active local job and pending work, when disabling, show warning/cancel choice; confirmed disable stops new local ingestion/reminder/job and any stale in-flight commit; preserve existing drafts/rows. |
| AC07 | F03/F06 | Given disabled feature with historical transaction metadata, when editing unrelated fields, metadata/reference remains exact; enable restores original view/config; no automatic missed-schedule backfill. |
| AC08 | F03/F06 | Given Android disabled and desktop enabled for same active recurring schedule, desktop may post once, Android syncs resulting entry; toggle does not set global schedule inactive; two enabled devices do not double post. |
| AC09 | F04 | Feature row name opens useful description/prerequisites/impact; direct toggle remains separate and works with accessible label, keyboard/focus where relevant. |
| AC10 | F05 | Given missing optional dependency, only dependent operation blocked with clear reason; no silent activation; OCR can still review without merchant UI; existing synced budget/financial rules remain effective across local flag differences. |
| AC11 | F07 | Given notification automation local off, Payment Notifications absent from Automation & AI and unsupported direct routes cannot start ingestion. |
| AC12 | F08 | Given automation enabled without listener access, inline setup shows real state and opens appropriate Android Settings or safe fallback; denied/canceled/revoked remains not ready; resume recomputes status. |
| AC13 | F08 | Given permission granted but disconnected/no sources, do not claim ready; when connected with selected source, synthetic eligible event produces review draft, not ledger entry; unrelated source ignored. |
| AC14 | F08 | Given duplicate notification/retry/revocation/source removal/local disable, no extra financial posting; explicit review applies exactly once; diagnostics and masking do not expose raw sensitive contents. |
| AC15 | F09 | Given device A sets payday 28 / Previous Friday, device B fresh sync restores exact values and same cycle boundaries; repeat sync/restart preserves them. |
| AC16 | F09/F10 | Given differing local features/theme/Home layout/permission on two devices, sync global currency/method/eligibility/favorite/default wallet and financial rules but not local settings; calculation parity for same global snapshot/as-of. |
| AC17 | F09/F11 | Given existing remote settings, fresh device initial pull applies them before default upload; offline/error cannot be treated as absent; no silent default overwrite. |
| AC18 | F09/F11 | Independent key updates merge; same-key conflict converges with deterministic LWW/tie; related rule pair applies validated consistent snapshot; repeated/reordered messages preserve unrelated keys. |
| AC19 | F11 | Remote absent confirmed + persisted legacy values initializes once; concurrent attempts/legacy conflicting unknown order do not silently overwrite; explicit resolution retains chosen value; repeated migration idempotent. |
| AC20 | F09/F11 | Mixed-version client preserves unknown preference keys and compatible data; E2EE envelope/privacy preserved; backup/restore and migration keep exact ledger and settings. |
| AC21 | F12 | Given valid synced payday even when hidden locally, calculation uses same cycle; no configured payday uses calendar month; inclusive today/exclusive next start, short month/weekend/rollover checked, no divide-by-zero. |
| AC22 | F12 | Preview payday rule change before save; cancel leaves old config, save recomputes period reports/daily amount without changing actual transaction dates, amounts or status. |
| AC23 | F12 | Available Cash works with Budgets off; budget mode valid uses net budget and cash cap; existing shared method not silently changed by local toggles; missing/ambiguous budget setup displayed rather than misleading zero. |
| AC24 | F13 | Eligible defaults map actual wallet types; explicit override for valid liquid wallet syncs; archived/credit limit/noncash excluded; favorite/include-in-total does not alter eligibility; no unconverted mixed currency sum. |
| AC25 | F14 | Distinct known unpaid commitments, partial payments and overdue known obligations counted once; paid/canceled/out-of-period items, transfers, drafts and future income excluded; unknown bill amount flags incomplete. |
| AC26 | F12–F14 | All numeric fixtures below produce exact results, clamp negative allowance to 0, display deficit/reason and avoid incorrect budget aggregation. |
| AC27 | F12–F14 | Home card only visible when enabled; daily amount + expandable breakdown; masked amounts remain masked; ledger add/edit/delete/transfer/payment/sync/date or config changes refresh using committed snapshot. No sensitive leak/stale calculation. |
| AC28 | F15/F16 | Given no explicit favorite, Home has single empty action; selecting/unselecting updates Home/selector and syncs stable wallet IDs; no automatic favorite on upgrade/fresh. |
| AC29 | F15/F16 | Favorite wallet not included in total still shown on Home if valid; nonfavorite included in total not shown; selector favorites then others, stable order/no duplicate; archive hides but preserves preference; eligibility and totals unchanged. |
| AC30 | F17 | Add from Wallet/Category/Merchant details opens same shared form with corresponding valid prefill; explicit user changes win; auto suggestions cannot overwrite chosen/context values; explicit template replacement clear/editable. |
| AC31 | F17 | Given archived/missing/incompatible originating ID or transaction type changes, validate and explain; no silent wrong selection, no save with invalid reference. Cancel/return/global Add does not leak context. Repeated save yields at most one transaction. |
| AC32 | F18 | Merchant form/list follow existing Category patterns; detail filtered by actual merchant relation and alias policy, history and totals correct/empty state useful; Add uses merchant context. Preserve original merchant functionality. |
| AC33 | F18 | Merchant list without amounts has no Hide Amounts; if amounts remain necessary, shared mask/icon-only accessible action; merchant detail amounts use privacy setting and accessibility semantics. |
| AC34 | F19 | Reports Back returns to correct origin, direct navigation safe fallback, responsive and keyboard accessible. |
| AC35 | F20 | Pinned Templates empty: exactly one Add CTA; populated exactly one primary Add; filtered empty relevant action; read-only none. Other create operations unchanged. |

## 2. Deterministic financial fixtures

Use the project’s exact money type. Fixtures use IDR units and a single currency unless stated. D=10 unless specified. These numbers are synthetic; they are not user balances. C=E-U, with budget-mode cap min(B,C). Round down only at output to the supported minor units.

| Fixture | Setup | Expected |
|---|---|---|
| ST01 | E=5,000,000; U=1,200,000 | C=3,800,000; daily 380,000 |
| ST02 | E=3,000,000; U=800,000 | C=2,200,000; daily 220,000 |
| ST03 | E=5,000,000; U=4,200,000; B=2,000,000 | C=800,000; budget daily 80,000 |
| ST04 | E=3,000,000; U=800,000; B=1,500,000 | C=2,200,000; budget daily 150,000 |
| ST05 | Four disjoint category remaining values +800,000/+150,000/-150,000/+800,000; C>=1,600,000 | B=1,600,000; daily 160,000 |
| ST06 | Overall B=1,000,000 and covered category remaining 700,000; C>=1,000,000 | authoritative overall only; daily 100,000, not 170,000; if real model cannot resolve scope, unavailable |
| ST07 | E=100,000; U=400,000 | C=-300,000; daily 0, deficit 300,000 |
| ST08 | C=100,000; B=-50,000 | budget daily 0, budget overspent shown |
| ST09 | E=5,000,000 and known card bill U=1,200,000; pay 1,200,000 from eligible wallet | before and after C=3,800,000; after E=3,800,000, U=0 |
| ST10 | Same bill; partial payment 200,000 | E=4,800,000, U=1,000,000, C=3,800,000 |
| ST11 | Recurring bill and linked invoice represent same 350,000 unpaid obligation | U=350,000 not 700,000 |
| ST12 | E=1,000,000, known unpaid due before next start 100,000, other due on next start 200,000, canceled 50,000, paid 50,000 | U=100,000; daily 90,000 |
| ST13 | E=1,000,000, known overdue open obligation 100,000 | U=100,000; daily 90,000 |
| ST14 | Card outstanding 500,000 with unknown due amount/date; known U=0 | no invented 500,000 deduction; prominently incomplete estimate |
| ST15 | E=1,000,000, transfer 250,000 between eligible wallets | E and C unchanged; do not count transfer as spending commitment |
| ST16 | E=1,000,000, pending draft 100,000 and predicted income 2,000,000 | E unchanged, neither included |
| ST17 | Eligible IDR wallet 1,000,000 plus USD 100 without supported rate | incomplete or unavailable; never add 100 as IDR |
| ST18 | No eligible wallet/no reliable balance input; no valid budget in selected budget mode | setup/unavailable, not misleading Rp 0 |
| ST19 | C=1,001, D=3, IDR whole-unit display | daily 333, no ledger rounding |
| ST20 | Today is final spending day | D=1; next start excluded |
| ST21 | Corrupt window/D<=0 | unavailable; no exception/divide-by-zero |
| ST22 | Payday 28 + previous Friday; February/leap year and weekend boundaries, month rollover | match verified shared cycle contract; no platform divergence or assumption of received pay |
| ST23 | Globally paused schedule, already incurred unpaid bill linked to it | no newly predicted schedule amount; known unpaid existing obligation remains |
| ST24 | Known obligation fully funded from noneligible reserved wallet | not subtracted again from eligible cash; unknown funding explicitly qualified |
| ST25 | Two devices with same committed inputs/synced rules and same as-of date but different local flags | equal calculation and period; only visibility differs |

For ST06/ST22 document actual domain resolution/expected dates based on repository evidence, and write deterministic tests with fixed clock/calendar rather than relying on current date.

## 3. Automated regression and non-functional checks

| Gate | Required evidence |
|---|---|
| G01 Baseline | verified branch/commit, tags/version/build/schema/protocol and working-tree status; clear publication status, including uncertainty |
| G02 Regression | actual repository automated suites and focused AC/ST tests; commands, exits, execution counts, skipped/failed reasons, no silent suppression |
| G03 Upgrade | isolated synthetic upgrade from intended compatible prior artifact; exact transaction IDs/counts, balances, merchant references/preferences, flags; migration verification and backup/restore |
| G04 Sync | synthetic independent devices, conflict/retry/unknown keys/E2EE compatibility, hosted mixed-version only if authorized and available; report open if not verified |
| G05 Capture | synthetic Android controls for setup/permission/source changes, duplicate/confirm, disabled lifecycle, no ledger writes until reviewed; real bank delivery remains owner gate |
| G06 UI | automated compact (320/390 dp), font scale up to 150%, dark/light/masking, responsive desktop/web and keyboard/semantics checks where available; report uncovered cases |
| G07 Performance | like-for-like baseline/candidate startup measures and APK size; fixture/ABI/build identical; distribution and median, limitations; no unexplained material regression |
| G08 Packaging | target platform builds, APK integrity, valid intended signer/upgrade compatibility, ABI/alignment/native checks as relevant, artifact hashes; unsigned outputs clearly labeled non-distributable |
| G09 Security | no new sensitive permissions without approval, no Play Protect bypass, no secrets/real ledger data, preserve E2EE and explicit consent |
| G10 Documentation | implementation report maps all F/AC items to evidence, remaining gates explicit, KMP walkthrough based on real changes, Git drafts without unverified claims |

## 4. Manual acceptance by the owner after freeze

- [ ] Android physical: back up data, verify intended signing compatibility, install/upgrade normally with Play Protect enabled (do not uninstall or clear data); confirm version/build and old exact balances/history.
- [ ] Fresh/upgrade/new device: verify core defaults, retained existing flags, one-time recommendation after sync and skip; set payday 28 / Previous Friday then restore to other device without remote defaults overwriting.
- [ ] Feature toggles: inspect Management, Home, form/merchant inputs, drafts, settings and disabled operations; re-enable and verify original data returns. Enable OCR/Assistant if desired and check daily workflows.
- [ ] Notification setup: enable feature, grant through Android Settings, select actual supported payment sources, confirm listener status and review-only capture, revoke/disable; verify no unintended ledger changes. Record which of Livin', myBCA, GoPay, ShopeePay, Shopee, credit card source, wondr and blu delivered/captured; unknown is not pass.
- [ ] Safe-to-Spend both modes; select eligible wallets, inspect breakdown and warnings, observe a payment update without double count; compare same rules on linked devices and masking/unavailable states.
- [ ] Favorites, Wallet/Category/Merchant prefill and cancel/retry, Merchant UI and filtered history, Reports Back, Pinned Templates empty/populated.
- [ ] Windows and Linux native: existing data upgrade/restore and shared workflows; keyboard/text scaling, theme and preferences; verify local flag independence and global consistency. Web staging remains separate if in distribution scope.
- [ ] Review artifact hashes, signers, release notes, automated report, open CI/hosted Turso/E2EE and physical performance gates; resolve or explicitly document authorized residual risk. No publication with known data loss, unsafe automation, broken upgrade or failed required feature.
- [ ] Owner final acceptance and separate authorization to commit/push/merge/tag/publish.

Keep the status HOLD PUBLICATION until the owner approves. The coding agent must not claim to have completed this manual checklist.
