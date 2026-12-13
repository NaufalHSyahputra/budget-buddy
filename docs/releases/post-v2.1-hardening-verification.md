# BudgetBuddy v2.1.1 release verification

Candidate v2.1.1, Android build 20, on `fix/post-v2.1-hardening` against `main` at `a41243e`. SQLite schema remains 17. [Audit](../reviews/post-v2.1-hardening-audit.md) · [Plan](../reviews/post-v2.1-hardening-plan.md) · [Release materials](v2.1.1-release-materials.md)

## Final Android support policy

The owner approved Android 14 (API 34) as the minimum and Android 16 (API 36) as the primary target. Android 14 and 15 form the compatibility matrix. Android 13 and older cannot install or upgrade to v2.1.1. Later releases of Android are outside the verified runtime matrix.

`composeApp/build.gradle.kts` owns `minSdk`, `targetSdk` and `compileSdk`. The version catalog has no competing Android SDK values. The candidate sets SDK levels **34 / 36 / 36**, keeps `app.financialgps` and **2.1.1 build 20**, and preserves schema 17, the synchronization protocol, all four shipping ABIs, and the existing toolchain. APK verification now checks these SDK declarations. README, the platform matrix, and candidate release notes disclose the install boundary. Raising the minimum SDK is a breaking platform change carried in v2.1.1 at the owner's direction.

### Android 7 notification settings finding

**`NOT_APPLICABLE — PLATFORM_NO_LONGER_SUPPORTED`.** Android 7 requires the UID as well as the package for its notification Settings intent. The defect remains on that platform. The approved minimum excludes API 24–25 from release verification. The original evidence remains in the review history below. [Android 7.0 Settings](https://android.googlesource.com/platform/packages/apps/Settings/+/android-7.0.0_r1/src/com/android/settings/notification/NotificationSettingsBase.java#102)

### Widget backup privacy

**`FIXED_RUNTIME_VERIFICATION_PENDING`.** Android previously excluded the SQLite database from both cloud backup and device transfer. Its widget fallback in `shared_prefs/quick-launcher.xml` and per-widget Glance state in `files/datastore/` could still contain template names and unmasked amounts. Both stores now have explicit exclusions for both transfer modes. Glance 1.1.1 and AndroidX DataStore place per-widget state in that directory. Android rules lack path wildcards, so the directory covers dynamically named Glance files. BudgetBuddy stores its reminder UI preference outside the excluded file and directory. The app still writes and rebuilds widget snapshots and offers explicit, user-controlled SQLite backup and restore. The manifest retains `allowBackup=false`. Sync credentials remain Keystore-backed and live under `noBackupFilesDir`. The packaged-rule regression checks both modes against the actual Glance path and the fallback filename. OEM device-to-device transfer and post-transfer widget rebuild need physical devices. [Android backup rules](https://developer.android.com/identity/data/autobackup)

### Android 16 behavior review

The app enables edge-to-edge, accounts for safe drawing insets in sheets, and uses Compose `BackHandler`. These paths are relevant to Android 16's edge-to-edge and predictive-back changes. Reminders use `AlarmManager` and fall back to inexact alarms. Glance delegates widget work to WorkManager, where scheduler quotas can affect background delivery. Android 16 supports a native page-size compatibility mode. Package checks measure ELF and ZIP alignment directly. Runtime coverage is limited to the devices and page sizes listed below. [Target SDK changes](https://developer.android.com/about/versions/16/behavior-changes-16) · [Changes for all apps](https://developer.android.com/about/versions/16/behavior-changes-all)

### Bounded WebAssembly cache investigation

**`UNRESOLVED` root cause.** The earlier `/tmp` profiles failed while fetching the main 10.4 MiB Wasm response through the worker. The current Chromium 159 disk-backed and tmpfs runs both reached ready via the worker. In the tmpfs profile, cache storage reported a 10,771,095,178-byte quota and 33,676,938 bytes of usage. The filesystem had about 3.5 GiB available. Direct `Cache.put()` accepted synthetic entries from 8 to 16 MiB and failed for a fresh fetch of the actual Wasm response with `NetworkError: Failed to execute 'put' on 'Cache': Cache.put() encountered a network error`. This evidence leaves filesystem, browser caching, and transport interactions open. It does not establish a quota limit or a deterministic application defect. The service worker implementation and database persistence remain unchanged.

Fresh production startup, activation and offline reload passed locally. A same-origin upgrade from the cached v2.1.0 Web bundle replaced the versioned cache, preserved the stored ledger bytes, and reopened offline. An injected HTTP 503 on the uncached Wasm file produced the expected startup error. Once the server returned the file, a normal reload and offline reopen succeeded and the ledger stayed intact. The scratch upgrade server initially returned HTTP 304 for old `composeApp.js` because the copied baseline carried a newer modification time. Restoring chronological timestamps let the upgrade exercise the intended asset versions. The stored fixtures passed schema and exact balance checks. Staging-origin verification remains open.

```bash
probe="$(cat /tmp/budgetbuddy-v211-closure-web-path)"
fixture="$(cat /tmp/budgetbuddy-phase5-probes-path)/legacy-export.db"
python3 "$probe/server.py" "$probe"
DEVTOOLS_PORT=18706 node "$probe/probe.mjs" fresh "$probe" "$fixture"
DEVTOOLS_PORT=18706 node "$probe/probe.mjs" tmpfs "$probe" "$fixture"
DEVTOOLS_PORT=18706 node "$probe/probe.mjs" upgrade "$probe" "$fixture"
DEVTOOLS_PORT=18706 node "$probe/probe.mjs" recovery "$probe" "$fixture"
```

Each final probe exited **0** in a fresh Chromium profile. The `recovery` run used a one-shot failure marker, cleared before the reload. `diff -rq "$probe/candidate" composeApp/build/dist/wasmJs/productionExecutable` exited **0** after the final build.

## Final verification after Android support closure

JDK 17, Gradle wrapper 8.14.3, Android SDK 36, build tools 36.0.0, and Chromium 159. The build and verification batch exited **0** in 3m 44s. It rebuilt both APK variants and the AAB, ran SQLDelight migration verification, created the Linux desktop image, packaged the Web distribution, and compiled the shared iOS ARM64 Kotlin sources. The compiler reused unchanged inputs where Gradle marked tasks up to date.

```bash
./gradlew tasks --all --console=plain
export CHROME_BIN="$HOME/.cache/ms-playwright/chromium-1255/chrome-linux64/chrome"
./gradlew :composeApp:jvmTest --rerun :composeApp:testDebugUnitTest --rerun :composeApp:testReleaseUnitTest --rerun \
  :composeApp:verifyCommonMainFinanceDatabaseMigration --rerun :composeApp:lintDebug --rerun :composeApp:lintRelease --rerun \
  :composeApp:assembleDebug :composeApp:assembleRelease :composeApp:bundleRelease :composeApp:assembleDebugAndroidTest \
  :composeApp:createDistributable --rerun :composeApp:wasmJsBrowserTest --rerun :composeApp:wasmJsBrowserDistribution --rerun \
  :composeApp:compileKotlinIosArm64 --rerun --max-workers=1 --continue --console=plain

model="$(cat /tmp/budgetbuddy-phase3-models-path)/qwen2.5-1.5b-q4_k_m.gguf"
native_dir="$PWD/composeApp/build/native-automation/desktop/common"
BUDGETBUDDY_NATIVE_TEST_MODEL="$model" BUDGETBUDDY_LEDGER_BENCHMARK=1 \
  JAVA_TOOL_OPTIONS="-Dbudgetbuddy.automation.native.dir=$native_dir" \
  ./gradlew :composeApp:jvmTest --rerun --max-workers=1 --console=plain
```

| Suite | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| JVM default | 287 | 0 | 2 opt-in |
| JVM with pinned Qwen grammar test and four synthetic ledger sizes | 289 | 0 | 0 |
| Android debug unit tests | 174 | 0 | 0 |
| Android release unit tests | 174 | 0 | 0 |
| Chromium Wasm tests | 174 | 0 | 0 |
| Android 16 (API 36, primary) instrumentation | 19 | 0 | 0 |
| Android 15 (API 35) instrumentation | 19 | 0 | 0 |
| Android 14 (API 34, minimum) instrumentation | 19 | 0 | 0 |

The final total is **868 passes** using the opt-in JVM result once. The opt-in JVM command exited **0** after the pinned model hash matched. The regression set retains the subscription, assistant cancellation, financial totals, current/historical position, and refreshed evidence assertions. Fresh lint reported **66 warnings and zero errors** per variant. Min SDK 34 removed the prior `InlinedApi`, `UnusedAttribute` and legacy `DataExtractionRules` warnings. Ten `ObsoleteSdkInt` warnings mark harmless legacy API checks retained for this patch. The existing battery exemption remains a Play policy check if Play distribution is intended. [Android Doze policy](https://developer.android.com/training/monitoring-device-state/doze-standby#support_for_other_use_cases)

### Android runtime matrix

The SDK Manager installed Google APIs x86-64 images for API 36 and API 34. The host already had API 35. Fresh candidate app and test APK installation and the instrumentation result checks exited **0** on all three APIs. The API 36 initial run was interrupted when the first smoke setup stopped the application process. Its wrapper exited **1** and the runner reported `Process crashed.` The isolated rerun passed all 19 tests. The instruments cover explicit database backup/restore, legacy upgrades, financial mutations, offline receipt OCR and the new packaged widget rules.

```bash
sdkmanager --sdk_root="$HOME/Android/Sdk" 'system-images;android-36;google_apis;x86_64' 'system-images;android-34;google_apis;x86_64'
for serial in emulator-5568 emulator-5566 emulator-5570; do
  adb -s "$serial" shell getprop ro.build.version.sdk
  adb -s "$serial" install -r composeApp/build/outputs/apk/debug/composeApp-debug.apk
  adb -s "$serial" install -r composeApp/build/outputs/apk/androidTest/debug/composeApp-debug-androidTest.apk
  adb -s "$serial" shell am instrument -w -r app.financialgps.test/androidx.test.runner.AndroidJUnitRunner
done
```

API 36 primary smoke on a 4 KiB x86-64 emulator covered the following.

- Installed and opened the debug app. The denied-notification recovery button opened the BudgetBuddy notification Settings page. Enabling notifications there updated the app permission. The app's battery restriction control opened Android's exemption dialog. The smoke declined the exemption.
- Enabled the listener on the emulator, captured one shell-generated synthetic notification as a pending draft, and used a `budgetbuddy://tx` URI to stage one distinct draft. A scheduled daily reminder posted while the app was in the background. The exact alarm permission was granted on the emulator for the scheduling test.
- Added the Quick Actions widget in the system launcher and tapped Expense. The app opened transaction entry. Both APKs contain the new rules, including the optimized release resource resolved from its resource table. The Glance cache location was also verified by instrumentation on all three APIs. Physical OEM migration and widget-state reconstruction after that migration remain open.
- Accepted the microphone prompt and reached the system speech `Listening…` state. Dictation accuracy remains open. A separate on-device `app_process` probe exited **0** after loading the packaged x86-64 JNI libraries directly from the installed APK. Whisper returned a transcript for a synthetic PCM file and Qwen returned the expected grammar-constrained `ok`. ARM64 runtime and microphone quality remain physical-device checks.
- Booted the app with airplane mode enabled and no active default network. Opening the synthetic schema 13 database migrated it to 17 and kept exactly 9,007,199,254,590,993 IDR. `PRAGMA integrity_check` returned `ok`. At 390 dp and 150% font scale, masking hid the synthetic draft amount, wallet and category and kept confirmation and reveal accessible.
- Saved a synthetic `.db` through Android's document picker and restored it through BudgetBuddy's explicit confirmation flow. The app returned to Home. The exported and restored databases passed `PRAGMA integrity_check` and retained schema 17 and the exact wallet balance.

```bash
adb -s emulator-5568 shell cmd notification allow_listener app.financialgps/app.financialgps.automation.FinancialNotificationListener
adb -s emulator-5568 shell "cmd notification post -t 'Transaksi debit berhasil' buddy-closure 'Pembayaran Rp 45.600 di TOKO SINTETIS'"
adb -s emulator-5568 shell cmd connectivity airplane-mode enable
adb -s emulator-5568 shell getconf PAGE_SIZE
python3 scripts/verify-android-draft-privacy.py --serial emulator-5568 \
  --label 'Private Wallet Rp 91.234' --label 'Private Category Rp 98.765' --label 'Rp 12.345'

apk="$(adb -s emulator-5568 shell pm path app.financialgps | sed -n 's/^package://p')"
root=/data/local/tmp/budgetbuddy-v211-jni
adb -s emulator-5568 shell "CLASSPATH=$root/probe.jar app_process /system/bin BudgetBuddyNativeProbe '$apk' '$root/whisper.bin' '$root/qwen.gguf' '$root/voice.pcm'"
```

The commands above and the captured runtime assertions passed. Verification still needs physical ARM64 and a 16 KiB device, including signed installation and upgrade, OEM migration, front-to-back system speech with representative audio, TalkBack, and device performance.

### Final APK and AAB verification

```bash
ANDROID_HOME="$HOME/Android/Sdk" bash scripts/verify-build-artifacts.sh
go run github.com/rhysd/actionlint/cmd/actionlint@v1.7.7 .github/workflows/verification.yml
git diff --check
git diff --exit-code main -- ':(glob)**/*.sqm' ':(glob)**/src/*Main/kotlin/app/financialgps/sync/**'
```

All four commands exited **0**. The debug and unsigned release APKs report min SDK 34, target and compile SDK 36, and `app.financialgps` 2.1.1 build 20. Cached Bundletool 1.18.1 `validate --bundle` and `dump manifest --bundle` exited **0**. The AAB manifest reports the same package, version, build, minimum and target. In each of the three packages, `llvm-readelf -lW` found ten 64-bit libraries with ELF `LOAD` alignment of at least 16 KiB. Both APKs passed `zipalign -c -P 16 4`. All four ABIs remain present: `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`. The Whisper and Qwen JNI libraries are included for `arm64-v8a` and `x86_64`. Debug APK signing verified. `jarsigner -verify` reported an unsigned AAB. Production signatures and the signed upgrade path are external gates.

| Final local artifact | SHA-256 |
| --- | --- |
| `composeApp-debug.apk` | `c6e1d64a5d11698b604bace05abcc5f1b6d1415fada447c58a8c68c12ecc80ef` |
| `composeApp-release-unsigned.apk` | `21ba297f7d7cc9cebd371f5c0553241a67b6372eb30dca97a78c981cb7d93c09` |
| `composeApp-release.aab` | `866dffc2dc72227d8cb5a954f7663c8169eb3981f1524ef391525db6c569d366` |

### Current release decision

**`READY_FOR_PR`. Publication remains on hold.** The owner-approved platform policy, backup rules and candidate documentation are ready for review. Local Android runtime and fresh regression checks passed. The Web build passed local startup, migration, cache upgrade, and offline recovery. The earlier `Cache.put()` failure remains open as a diagnostic finding for staging. SQLite schema 17, the sync protocol, and financial calculation code match the pre-closure candidate.

- **Owner-reported acceptance** applies to earlier v2.0.0 and v2.1.0 use in the owner's environments. The current release uses the fresh candidate evidence above.
- **Hosted CI** has yet to run. The local syntax and artifact gates passed. Android instrumentation runs separately from the hosted build workflow.
- **Publication gates** include hosted mixed v2.1.0/v2.1.1 Turso with E2EE, authorized Android signing and upgrade, physical Android and OEM migration, native Windows/macOS and the exact release packages, a Web staging origin, screen readers, and representative performance. iOS packaging is outside this patch. [Manual QA checklist](v2.1.1-release-materials.md#manual-qa-checklist)

## Pre-policy final review

| Production changes | Audit findings | Review |
| --- | --- | --- |
| `IntelligenceRepository.kt`, `IntelligenceService.kt`, `SpendingPatterns.kt` | C1–C3, F1 | Confirmation compares the complete current candidate under the existing store lock. The schedule keeps the observed merchant key for alias deduplication. Only active wallets can generate a candidate. Monthly dates account for small billing shifts and month-end anchors. |
| `FinanceRows.kt`, `Finance.sq` | F1 | The bounded intelligence read retains existing ledger conversion, asset links and budget exclusions. The diff adds a named `SELECT`. Table definitions, migration files and sync code are identical to `main`. |
| `IntelligenceScreen.kt` | B1, D1, E1 | Current net worth has its own as-of date. Changing the ledger revision, date range or timezone discards displayed evidence. The briefing labels a single draft correctly. |
| `AutomationInbox.kt`, `MainShell.kt`, `PrivacyAmountText.kt` | E1 | Masked draft previews omit merchant, wallet, category and free-form review text. The amount exposes “Amount hidden” in accessibility semantics. Reveal and wrapped actions remain available. |
| `FinancialAssistantSheet.kt` | H1 | The assistant session claims a confirmation before it writes and records the outcome if the sheet closes. Existing save paths and explicit consent still apply. |
| `AppInfo.kt`, Web `manifest.json` and `offline.js` | Final release preparation | Android and Desktop read `AppInfo` through Gradle. Web builds validate manifest and cache versions. iOS packaging is outside this release and the Xcode project retains its existing metadata. |

All new tests were reviewed. JVM regressions assert exact IDR totals across Reports, Intelligence and Assistant, historical position, the effects of edit/backdate/delete, one schedule after eight concurrent calls, and one posted row after post-commit cancellation and retry. The archived-wallet case preserves posted spending and rejects confirmation. The simulated Hrana test checks encrypted schedule convergence, local-only aliases and preferences, evidence removal after sync, and equal balances. The labeled subscription corpus checks both false positives and false negatives. The opt-in benchmark measures synthetic data and compares cached and uncached results. No existing assertions were removed. Eleven shared test files advance exact version expectations.

The file review covered tracked changes and new files. It found no generated binaries, signing keys, credentials, machine-specific paths in portable configuration, or production debug output. Diagnostic output in the new tests describes synthetic fixtures. Build output and the SDK locator remain ignored.

## Pre-policy Android lint review

The debug and release inventories each reported 73 warnings and zero errors in the existing hardening run. The counts below describe one variant.

| Lint ID | Count | Disposition |
| --- | ---: | --- |
| `AndroidGradlePluginVersion`, `GradleDependency`, `NewerVersionAvailable` | 2 + 6 + 22 | Version and dependency update suggestions. |
| `UseKtx`, `UseTomlInstead` | 7 + 9 | API style and version catalog suggestions. |
| `VectorRaster`, `UnusedAttribute` | 1 + 12 | Raster splash size, API 25 shortcut fields and API 31 widget sizing. Older API levels ignore the newer fields. Verify launcher and widget rendering on representative devices. |
| `IntentFilterUniqueDataAttributes` | 8 | Eight hosts deliberately share one scheme. Each data entry uses the same `budgetbuddy` scheme. Retain links and URI parsing. |
| `InlinedApi` | 4 | The speech errors are integer constants compared with callback results. The reminder settings action and package extra expose an existing API 24–25 correctness defect. AOSP Android 7 Settings requires both `app_package` and `app_uid`, while BudgetBuddy sends only the package. The denied-notification recovery button exits Settings before showing controls on that implementation. The proposed compatibility fix opens the app details page on API 24–25, where users can reach notification controls. Approval and device verification are pending. [Android 7.0 Settings](https://android.googlesource.com/platform/packages/apps/Settings/+/android-7.0.0_r1/src/com/android/settings/notification/NotificationSettingsBase.java#102) · [Android 7.1 Settings](https://android.googlesource.com/platform/packages/apps/Settings/+/android-7.1.2_r39/src/com/android/settings/notification/NotificationSettingsBase.java#102) |
| `BatteryLife` | 1 | The user can request direct battery optimization exemption from automation settings. Play submission requires review of whether the core-function exception applies. [Android Doze policy](https://developer.android.com/training/monitoring-device-state/doze-standby#support_for_other_use_cases) |
| `DataExtractionRules` | 1 | `allowBackup=false` covers legacy cloud backup. Android 12+ rules exclude SQLite, and sync credentials use Keystore and `noBackupFilesDir`. Some OEMs allow device transfer with backup disabled. Verify transfer cannot expose cached widget labels or amounts, which live outside SQLite. [Android backup behavior](https://developer.android.com/identity/data/autobackup#EnablingAutoBackup) |

## Hosted CI workflow review

The workflow pins action revisions and uses the wrapper’s pinned Gradle distribution and SHA-256. Ubuntu 24.04, JDK 17, SDK 36, build tools 36.0.0 and Chrome are specified or checked. The runner image and Chrome can change, so its first run is still a gate. Repository access is read-only and checkout does not retain credentials. Required task failures fail the job even when Gradle continues to other tasks. The artifact check is required after a successful build. The always-run summary records the optional native-model and desktop ledger benchmark setup and external gates. No hosted CI run was executed. [Workflow](../../.github/workflows/verification.yml) · [Runner inventory](https://github.com/actions/runner-images/blob/main/images/ubuntu/Ubuntu2404-Readme.md)

## Pre-policy release decision and scope

**Hold publication.** Android’s denied-notification recovery has an API 24–25 compatibility defect. It needs an owner-approved follow-up and device verification. APK and AAB production signing, hosted CI, and the external gates below remain open.

| Evidence | Status |
| --- | --- |
| Owner-reported functional acceptance | The owner tested existing v2.0.0 and v2.1.0 features in their environments and reviewed the local hardening results. Build 20 has separate verification below. |
| Automated verification | The test, build and artifact results below apply to build 20. They use synthetic data. The two-store encrypted sync test uses simulated Hrana. |
| Local platform verification | API 35 emulator, Linux desktop image and production Web startup and offline reload with a disk-backed Chromium profile passed. Chromium profiles on this host’s `/tmp` failed while caching the main Wasm file. This scope excludes screen reader output and physical devices. |
| Hosted CI verification | Pending the first hosted run. Local workflow validation passed. |
| External verification blockers | Mixed v2.1.0/v2.1.1 hosted Turso with E2EE, physical Android, production signing and upgrade, native Windows and macOS, staging Web distribution, screen readers and representative device performance. See the [manual QA checklist](v2.1.1-release-materials.md#manual-qa-checklist). |
| Outside release scope | iOS packaging, native iOS automation capture and briefing notifications. iOS Kotlin compilation provides a shared-code check. iOS runtime and restore need Xcode and a device if iOS enters a future release. |

## Build 20 execution before Android support closure

Ran the following on Linux with JDK 17, Android SDK 36 and Chromium for Testing 159, with an API 35 emulator on port 5566. Exit **0** in 6m 42s. Both APKs, the AAB, the Linux desktop image, production Web bundle and iOS ARM64 Kotlin compilation completed. Webpack emitted asset size warnings. Native iOS runtime and platform packaging require their own checks.

```bash
export ANDROID_SERIAL=emulator-5566
export CHROME_BIN="$HOME/.cache/ms-playwright/chromium-1255/chrome-linux64/chrome"
./gradlew :composeApp:jvmTest :composeApp:testDebugUnitTest :composeApp:testReleaseUnitTest \
  :composeApp:verifySqlDelightMigration :composeApp:lintDebug :composeApp:lintRelease \
  :composeApp:assembleDebug :composeApp:assembleRelease :composeApp:bundleRelease \
  :composeApp:connectedDebugAndroidTest --rerun :composeApp:createDistributable \
  :composeApp:wasmJsBrowserTest :composeApp:wasmJsBrowserDistribution :composeApp:compileKotlinIosArm64 \
  --max-workers=1 --continue --console=plain
```

| Suite | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| JVM default run | 287 | 0 | 2 opt-in |
| JVM with pinned model and ledger benchmark | 289 | 0 | 0 |
| Android debug unit tests | 174 | 0 | 0 |
| Android release unit tests | 174 | 0 | 0 |
| Chromium Wasm tests | 174 | 0 | 0 |
| Android API 35 instrumentation | 18 | 0 | 0 |

The final per-target total is **829 passes** using the full JVM rerun once. Fresh lint reports each recorded 73 warnings and zero errors. The first batch reused the migration task’s previous result. The separate `--rerun` executed SQLDelight’s migration verification. Each command below exited **0**. The two JVM opt-in tests exercised the installed JNI grammar decoder and four synthetic ledgers from 1,000 to 100,000 rows.

```bash
./gradlew tasks --all --console=plain
./gradlew :composeApp:verifyCommonMainFinanceDatabaseMigration --rerun --max-workers=1 --console=plain

model="$(cat /tmp/budgetbuddy-phase3-models-path)/qwen2.5-1.5b-q4_k_m.gguf"
native_dir="$PWD/composeApp/build/native-automation/desktop/common"
printf '%s  %s\n' '6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e' "$model" | sha256sum --check -
BUDGETBUDDY_NATIVE_TEST_MODEL="$model" BUDGETBUDDY_LEDGER_BENCHMARK=1 \
  JAVA_TOOL_OPTIONS="-Dbudgetbuddy.automation.native.dir=$native_dir" \
  ./gradlew :composeApp:jvmTest --rerun --max-workers=1 --console=plain
```

### Pre-policy artifacts and workflow checks

```bash
ANDROID_HOME="$HOME/Android/Sdk" bash scripts/verify-build-artifacts.sh
go run github.com/rhysd/actionlint/cmd/actionlint@v1.7.7 .github/workflows/verification.yml
bash -n scripts/verify-build-artifacts.sh
PYTHONPYCACHEPREFIX="$(mktemp -d /tmp/budgetbuddy-v211-py.XXXXXX)" python3 -m py_compile scripts/verify-android-draft-privacy.py
git diff --check
git diff --exit-code main -- ':(glob)**/*.sqm' ':(glob)**/src/*Main/kotlin/app/financialgps/sync/**'
```

All six commands exited **0**. Both APKs passed Android package/version inspection and 16 KiB ZIP alignment. The debug signature verified. The release APK’s `apksigner verify` exited **1**, as expected for the unsigned release artifact. The release APK and AAB each had ten ARM64 or x86-64 ELF entries with `LOAD` alignment of at least 16 KiB, checked with `llvm-readelf -lW` (exit **0**). Bundletool 1.18.1 `validate --bundle` and `dump manifest --bundle` both exited **0** using the Gradle-cached tool and dependencies. The AAB reads `app.financialgps`, `2.1.1`, and `20`. `jarsigner -verify` exited **0** and reported that the bundle is unsigned. Desktop’s `BudgetBuddy.cfg` and JVM JAR report 2.1.1, as do the Web manifest and generated Wasm npm metadata. The Web service worker cache key is `budgetbuddy-app-v2.1.1`.

| Local candidate file | SHA-256 |
| --- | --- |
| `composeApp-debug.apk` | `cce81246e6652a340023ad7c68eeafaa4e35e8ea757f06aa15aa2c1729bef7c9` |
| `composeApp-release-unsigned.apk` | `fdc46af4708a4ea8e0fb228b2aa6dfd450bab9a8b42d34afd9486d1e4b3ce3d2` |
| `composeApp-release.aab` | `0b297a14ff17f5246af442ca0e0f86995644894eae464d016ef3d6938bfebb2b` |

### Local platform smoke

- **Android API 35.** `adb -s emulator-5566 install -r composeApp/build/outputs/apk/debug/composeApp-debug.apk` exited **0**. The installed app reported `2.1.1` and `versionCode=20`. With the emulator set to 390 dp and 150% font scale, the command below exited **0**. It verified that the expected values appear before masking and that protected draft amount, wallet and category labels are absent afterward. Confirm and reveal stayed accessible.
- **Linux.** The command below ran with disposable XDG locations and a synthetic schema 13 database. The smoke assertions exited **0**. The app migrated the database to 17, preserved exactly 9,007,199,254,590,993 IDR and staged one pending URI draft. `PRAGMA integrity_check` returned `ok`.
- **Web.** Two Chromium profiles on this host’s `/tmp` failed `node migrate.mjs` with exit **1**. DevTools tied the failure to `Cache.put()` on the main 10.4 MiB Wasm response. Bypassing the worker let the app start and migrate the fixture. With a fresh profile under disk-backed `composeApp/build`, the same production bundle completed `node migrate.mjs` with exit **0** and the worker enabled. It migrated schema 13 to 17, preserved exactly 9,007,199,254,590,993 IDR and persisted an offline draft across reload. The accessibility tree showed the current net worth label and as-of date. Masked posted evidence showed “Amount hidden” and omitted amounts. The first combined UI probe exited **1** after it failed to dismiss the evidence dialog for its Inbox step. A restart followed by offline keyboard navigation to Draft Inbox exited **0** and verified that its masked tree omitted the amount, wallet and category. Staging-origin verification remains open.

```bash
python3 scripts/verify-android-draft-privacy.py --serial emulator-5566 \
  --label 'Private Wallet Rp 91.234' --label 'Private Category Rp 98.765' --label 'Rp 12.345'

composeApp/build/compose/binaries/main/app/BudgetBuddy/bin/BudgetBuddy \
  'budgetbuddy://tx/new?type=expense&amount=34123&fromWallet=Cash&category=Food%20%26%20Drinks&note=Synthetic-v211-linux'

python3 -m http.server 18676 --bind 127.0.0.1 --directory composeApp/build/dist/wasmJs/productionExecutable
probe="$(cat /tmp/budgetbuddy-v211-web-disk-path)"
fixture="$(cat /tmp/budgetbuddy-phase5-probes-path)/legacy-export.db"
node "$probe/migrate.mjs" "$fixture" "$probe/migrated.db" "$probe/restaged.db"
node "$probe/ui.mjs" offline click=38,240 click=150,39 click=835,39 click=198,100 tree "capture=$probe/timeline-retry.png"
node "$probe/ui.mjs" key=Tab,Tab,9 key=Tab,Tab,9 key=Tab,Tab,9 key=Tab,Tab,9 key=Tab,Tab,9 key=Tab,Tab,9 key=Enter,Enter,13 "capture=$probe/inbox-retry.png"
node "$probe/ui.mjs" tree
```

## Published releases

| Release | GitHub publication in Asia/Jakarta | Tag commit | Distribution evidence |
| --- | --- | --- | --- |
| [v2.0.0](https://github.com/NaufalHSyahputra/budget-buddy/releases/tag/v2.0.0) | 13 December 2026, 13:49:36 WIB | `a4c47e9` | Five published assets matched local SHA-256 hashes. Android debug and unsigned release APKs, Linux AppImage, portable Windows ZIP and Windows installer. |
| [v2.1.0](https://github.com/NaufalHSyahputra/budget-buddy/releases/tag/v2.1.0) | 13 December 2026, 15:36:22 WIB | `a41243e` | Four published assets matched local SHA-256 hashes. Android debug and unsigned release APKs, Linux AppImage and portable Windows ZIP. The live Pages manifest reports 2.1.0. |

The asset checks used GitHub’s reported SHA-256 digests via `gh api repos/NaufalHSyahputra/budget-buddy/releases/tags/<tag>` and `sha256sum --check -` on the corresponding cached files. All nine matched. Checking the live manifest with `curl -fsS https://budget-buddy-46t.pages.dev/manifest.json | jq -r .version` returned 2.1.0.

| Gate | Classification | Evidence |
| --- | --- | --- |
| Owner functional acceptance | `OWNER_REPORTED_PASS` | The project owner has personally tested all existing v2.0.0 and v2.1.0 features and confirmed that they are functioning correctly in the tested environments. Device models and individual test runs are unspecified. |
| Build and distribution metadata | `AUTOMATED_VERIFIED` | Published asset hashes, tag targets, live manifest, and APK metadata. |
| v2.1.0 platform smoke | `MANUAL_VERIFIED` | Prior Android API 35 emulator, Linux launch, Windows portable app under Wine, and Chromium offline verification, with the platform limits below. |
| Android production signing and update | `BLOCKED` | Published release APKs are unsigned and the repository does not configure a production signer. |
| Hosted Turso and mixed-version clients | `BLOCKED` | Local SQLite-backed Hrana tests cover encrypted convergence with current code. An isolated hosted database and both app versions are required for the mixed-version end-to-end run. |
| Physical Android, native Windows/macOS, and iOS runtime | `NOT_RUN` | The emulator, Wine, JVM tests, and shared iOS Kotlin compilation provide narrower checks. Windows optional JNI model libraries are outside the published portable ZIP. |
| Screen readers, frame timing, and device memory | `NOT_RUN` | Chromium tree inspection and keyboard smoke cover app-controlled semantics. Device-level measurements and assistive-technology runs remain separate. |
| Native iOS automation capture and briefing notifications | `NOT_APPLICABLE` | These platform integrations are outside the v2.1 scope. Shared storage still needs runtime restore verification. |

## Repeat the local gates

Set `JAVA_HOME` to JDK 17, `ANDROID_HOME` to a licensed Android SDK with platform 36 and build tools 36.0.0, and `CHROME_BIN` to Chromium or Google Chrome.

```bash
./gradlew :composeApp:jvmTest :composeApp:testDebugUnitTest :composeApp:testReleaseUnitTest \
  :composeApp:verifySqlDelightMigration :composeApp:lintDebug :composeApp:lintRelease \
  :composeApp:assembleDebug :composeApp:assembleRelease :composeApp:bundleRelease \
  :composeApp:createDistributable :composeApp:wasmJsBrowserTest :composeApp:wasmJsBrowserDistribution \
  --max-workers=1 --continue --console=plain
bash scripts/verify-build-artifacts.sh
```

The branch includes a read-only GitHub Actions workflow using these gates on Ubuntu 24.04. Native inference and the ledger benchmark are opt-in. [Runner image inventory](https://github.com/actions/runner-images/blob/main/images/ubuntu/Ubuntu2404-Readme.md)

## Historical local checks on build 19

The fresh baseline used JDK 17, Android SDK 36, and the installed Chromium, with tasks forced to rerun where shown. Exit **0**.

```bash
CHROME_BIN="$HOME/.cache/ms-playwright/chromium-1255/chrome-linux64/chrome" \
  ./gradlew :composeApp:jvmTest --rerun :composeApp:testDebugUnitTest --rerun \
  :composeApp:verifyCommonMainFinanceDatabaseMigration --rerun :composeApp:lintDebug \
  :composeApp:wasmJsBrowserTest --rerun --max-workers=1 --continue --console=plain
```

The candidate ran the following batch and exited **0**. Android debug and release unit suites passed **174 each**, API 35 instrumentation passed **18**, and Chromium passed **174**. Each count had zero failures and skips. Android lint reported zero errors and 73 warnings per variant. SQLDelight verified the migration chain. Linux desktop packaging, APK and AAB builds, production Web bundling, and iOS ARM64 Kotlin compilation passed.

```bash
ANDROID_SERIAL=emulator-5566 CHROME_BIN="$HOME/.cache/ms-playwright/chromium-1255/chrome-linux64/chrome" \
  ./gradlew :composeApp:jvmTest :composeApp:testDebugUnitTest :composeApp:testReleaseUnitTest \
  :composeApp:verifySqlDelightMigration :composeApp:lintDebug :composeApp:lintRelease \
  :composeApp:assembleDebug :composeApp:assembleRelease :composeApp:bundleRelease \
  :composeApp:connectedDebugAndroidTest :composeApp:createDistributable \
  :composeApp:wasmJsBrowserTest :composeApp:wasmJsBrowserDistribution :composeApp:compileKotlinIosArm64 \
  --max-workers=1 --continue --console=plain
```

```bash
model="$(cat /tmp/budgetbuddy-phase3-models-path)/qwen2.5-1.5b-q4_k_m.gguf"
native_dir="$PWD/composeApp/build/native-automation/desktop/common"
BUDGETBUDDY_NATIVE_TEST_MODEL="$model" BUDGETBUDDY_LEDGER_BENCHMARK=1 \
  JAVA_TOOL_OPTIONS="-Dbudgetbuddy.automation.native.dir=$native_dir" \
  ./gradlew :composeApp:jvmTest --rerun --max-workers=1 --console=plain
```

Exit **0**. **289 passed, 0 failed, 0 skipped**. The pinned model’s SHA-256 matched, its JNI grammar test ran, and all four benchmark sizes completed. A first JVM rerun with the model alone had 288 passes and skipped the opt-in benchmark. [Benchmark method](../benchmarks/financial-intelligence-performance.md)

The newly added tests reproduced stale subscription consent, duplicate aliased schedules, and an invalid archived-wallet suggestion. The pre-fix suites exited **1**. The archived-wallet run also surfaced a fixture with opening balances dated after its historical comparison period. The clock now posts openings before that period. The combined candidate fixture, subscription, performance, assistant and sync suite exited **0**.

```bash
BUDGETBUDDY_LEDGER_BENCHMARK=1 ./gradlew :composeApp:jvmTest \
  --tests '*IntelligenceStoreTest' --tests '*SubscriptionEvaluationTest' --tests '*IntelligencePerformanceTest' \
  --tests '*FinancialRegressionDatasetTest' --tests '*FinancialChatEngineTest' --tests '*SQLiteSyncTest' \
  --max-workers=1 --console=plain
```

The baseline reproduction ran the first three filters and exited 1 on the stale confirmation and duplicate alias tests. The benchmark finished and recorded the baseline. The candidate used all six filters and exited 0.

```bash
ANDROID_HOME="$HOME/Android/Sdk" bash scripts/verify-build-artifacts.sh
go run github.com/rhysd/actionlint/cmd/actionlint@v1.7.7 .github/workflows/verification.yml
git diff --check
```

All three commands exited **0**. APK metadata and 16 KiB ZIP alignment, the debug signature, AAB integrity, Linux Java runtime, and Web manifest/cache parity passed. `llvm-readelf -lW` checked the ELF `LOAD` segments in all 20 arm64-v8a and x86_64 library entries across the release APK and AAB. All aligned to at least 16 KiB. The AAB contains arm64-v8a, armeabi-v7a, x86, and x86_64 libraries and remains unsigned. The iOS project keeps its v2.0 marketing metadata because v2.1 did not publish an iOS package.

The Linux package upgraded a schema 16 test database to 17 and staged a new URI draft while preserving the exact balance. A disposable copy of the published v2.1 Windows launcher and bundled runtime ran the candidate JVM JAR under Wine. It passed the same migration and URI checks. Native Windows verification remains open.

The local production Web bundle upgraded a tagged v1.9 schema 13 fixture directly to schema 17. It restarted offline, kept 9,007,199,254,590,993 IDR exactly, and recovered a draft written offline. Chromium DevTools confirmed the current net worth label, date, masked evidence, and keyboard navigation to Draft Inbox. The masked Inbox exposed “Amount hidden” to the accessibility tree and omitted its amount, wallet and category.

The [Android masking check](../testing/financial-regression-dataset.md#android-draft-inbox-semantics) exited **0** on API 35 at 390 dp and 150% font scale. The emulator exposed the synthetic wallet, category, and amount after reveal and removed them from the masked tree. Actual screen reader output and other large-text combinations remain open.
