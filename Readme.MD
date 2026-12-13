# BudgetBuddy

BudgetBuddy is a local-first personal finance app for Android, Desktop, and Web. The repository also includes the existing iOS project. It tracks wallets, transactions, and budgets in Indonesian rupiah (IDR). Every device keeps its ledger in a local SQLite database. The app works without an account or an internet connection.

The v2.1.1 release candidate uses `VERSION_CODE = 20`. Migration [`16.sqm`](composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/16.sqm) upgrades a v2.0.0 database to SQLite schema 17. See the [verification report](docs/releases/post-v2.1-hardening-verification.md) for the release status.

New to Kotlin Multiplatform? [Start with a walkthrough of saving an expense, the source sets, and the tests](docs/contributing/first-kmp-change.md).

## Features

- **Payday dashboard** shows spendable balances, Daily Safe-to-Spend, and cycle cash flow. Use **Customize Home** from Home or Settings to reorder eight widgets, choose which ones appear, and show or hide the cycle savings rate. The eye toggle masks amounts.
- **Appearance** offers five accent palettes in Light and Dark mode and 16 wallet card styles.
- **Wallets and accounts** cover cash, bank accounts, e-wallets, savings, and Credit & PayLater. Tap a wallet on Home to see its balance, payday cycle, and transactions. Balances update when you record a transaction, and you can reconcile a wallet with a balance adjustment.
- **Transactions** include expenses, income, and transfers with optional admin fees. Use the IDR keypad and calculator for quick entry, pin templates for recurring transactions, or search and filter the ledger by date, type, wallet, and category.
- **Smart rules** use text, wallet, amount, transaction type, or schedule conditions. Preview and apply changes to past transactions, or scan history for learned rules.
- **Automation Inbox** gathers drafts from receipts, statement files, voice, automation links, and opted-in Android notifications. Review drafts individually or approve the complete, high-confidence drafts together. Configure capture and posting limits under **More → Automation & AI**.
- **Financial assistant** answers ledger questions in Indonesian and prepares draft transactions, budgets, and rules for review. Open it from Home, More, or Automation & AI. Basic commands work offline without a model. The optional on-device pack handles more phrasing. Save each proposal explicitly.
- **Added-only budgets** track expenses you choose to link, such as a trip or renovation. Link expenses individually, in batches, or with a smart rule. Choose whether they also count toward category budgets.
- **Daily Safe-to-Spend** on Home and Budgets subtracts upcoming bills and installments from remaining category budgets before dividing by days to payday.
- **Installment plans** live in Recurring. Record a credit purchase once, then post payments or pay it off early to restore available credit.
- **Recurring transactions** can wait for confirmation or post automatically. BudgetBuddy finds patterns in local history and shows upcoming bills on Home and in the ledger.
- **Reports** show cashflow, net balance history, spending pace, and category changes for a payday cycle or custom date range. Tap a category, wallet, or debt to open its matching transactions. Open Budgets from More or the optional Category Budgets widget.
- **Savings** tracks pockets with or without a goal. Fund them from a wallet or enter an existing balance.
- **Investments** adds deposits, gold, mutual fund units, and foreign currency holdings. Enable it from **More → Settings → Optional Features**. Gold prices can be entered manually or fetched from an opted-in provider. Cached prices work offline.
- **Receipt scanning** reads receipts and payment screenshots on-device. Review the suggested amounts, wallet route, fee, and date before saving. The receipt image is discarded when the review ends.
- **Quick actions** open transaction entry from Android widgets and launcher shortcuts, the Desktop tray and keyboard, or an installed Web app. Pinned amounts respect the default privacy mask.
- **Borrow & Lend** tracks loans, split bills, repayments, and write-offs. Only your share of a split bill counts as spending until you write off any uncollected amount.
- **Categories and budgets** let you customize expense and income categories and track spending with repeated or one-time budgets. Repeated budgets can carry forward unused amounts.
- **Reminders** cover Credit & PayLater bills and a configurable evening prompt to log expenses.
- **Settings and data** let you configure payday and weekend rules, choose System, Light, or Dark appearance, back up or restore a SQLite file, and export all or filtered transactions to CSV.

## Run locally

### Android

BudgetBuddy v2.1.1 requires Android 14 or later. Android 16 is the primary target, with Android 14 and 15 in the compatibility matrix. Android 13 and older cannot install or upgrade to v2.1.1.

Build with JDK 17 and Android SDK Platform 36. Open the project in Android Studio, sync Gradle, and run the `composeApp` configuration on a supported device or emulator. If Gradle cannot find the SDK, set `sdk.dir` in `local.properties`.

From the project root, you can also build or install the debug app with the Gradle wrapper. Connect a device or start an emulator before installing.

```sh
./gradlew :composeApp:assembleDebug
./gradlew :composeApp:installDebug
```

Use `gradlew.bat` on Windows.

To scan a receipt, open **Scan Receipt** from transaction entry or choose **Log to BudgetBuddy** from another app. Android has small and medium home screen widgets. The medium widget shows up to three pinned templates.

### Desktop

Use JDK 17 and start the desktop app from the project root.

```sh
./gradlew :composeApp:run
```

Desktop receipt OCR bundles the English and Indonesian models. On Linux and macOS, install the Tesseract and Leptonica native libraries for your platform. The Windows DLLs are included through Tess4J and require the Visual C++ redistributable. [Tess4J platform setup](https://tess4j.sourceforge.net/tutorial/)

Use **Ctrl/Cmd + K** to open the command palette, **N** to start an expense in the wide workspace, or **Ctrl/Cmd + V** to paste a receipt image. **Ctrl/Cmd + 1–4** also picks a transaction type on Desktop. You can also drop an image onto the window or choose **Scan Receipt**.

### Web

Use a current browser with WebAssembly and Web Locks. Start the development server on localhost with Gradle.

```sh
./gradlew :composeApp:wasmJsBrowserDevelopmentRun
```

The browser keeps a SQLite snapshot in local storage for its current origin and caches the app for offline reopening after the first load. Browser storage quotas apply. Use **Backup Database (.db)** before clearing site data. Browser notifications require permission and an active tab. The offline cache includes the OCR worker and both language models. Install the Web app to use its launcher shortcuts. Use **Ctrl/Cmd + K** to find a screen, wallet, category, or quick action. Press **N** to start an expense in the wide workspace. You can also paste or drop a receipt image into the app.

### iOS

Use macOS with Xcode and JDK 17. Open [iosApp.xcodeproj](iosApp/iosApp.xcodeproj), select the [BudgetBuddy scheme](iosApp/iosApp.xcodeproj/xcshareddata/xcschemes/BudgetBuddy.xcscheme), and run it on a simulator or device. The Xcode build phase builds and embeds the shared Kotlin framework. The app targets iOS 14.0 or later. Configure signing in Xcode if you run on a physical device.

## Build and deploy releases

Run the commands from the repository root with a full JDK 17. Android and Desktop take the release version from [AppInfo.kt](composeApp/src/commonMain/kotlin/app/financialgps/AppInfo.kt).

### Web on Cloudflare Pages

Build the optimized WebAssembly distribution. It includes the PWA, SQLite, and offline OCR assets.

```sh
./gradlew :composeApp:wasmJsBrowserDistribution
```

With Node.js and npm installed, use Wrangler's device login and approve the request in your browser. Then upload the production distribution to the existing `budget-buddy` Pages project on its production branch, `main`. [Cloudflare OAuth device login](https://developers.cloudflare.com/changelog/post/2026-08-04-wrangler-login-device-flow/) · [Pages Direct Upload](https://developers.cloudflare.com/pages/get-started/direct-upload/)

```sh
npx wrangler@4.172.1 login --device --scopes account:read user:read pages:write
npx wrangler@4.172.1 pages deploy composeApp/build/dist/wasmJs/productionExecutable \
  --project-name budget-buddy --branch main
curl -fsS https://budget-buddy-46t.pages.dev/manifest.json
```

Check the manifest's `version` field after deployment. Keep the [production URL](https://budget-buddy-46t.pages.dev/) for updates so returning users retain access to their browser-local ledger.

If you're deploying to a different Cloudflare account for the first time, create a Direct Upload project with `npx wrangler@4.172.1 pages project create <project-name> --production-branch main`. Use that project name in the deploy command.

### Optional offline AI and speech

For a desktop build with local AI and transcription, run the native build on the target OS and CPU before packaging. The script uses CMake and a C/C++ toolchain. For Android, also set `ANDROID_NDK_HOME` and run the script for each ABI you package. On Windows, run the script from a shell with access to the Windows toolchain.

```sh
scripts/build-automation-native.sh desktop
scripts/build-automation-native.sh android arm64-v8a
```

In BudgetBuddy, open **More → Automation & AI** to download the verified Qwen classifier and Whisper Base Q5_1 speech pack. Android and supported browsers also offer system speech. The system provider may process audio online. The offline speech pack runs locally.

### Windows desktop

Run the build on Windows using the JDK for the desired CPU architecture. Install WiX Toolset 3.x and put its `bin` directory on `PATH` to build the installer. The portable app only needs the JDK at build time. Both outputs include a Java runtime. [Compose native distributions](https://kotlinlang.org/docs/multiplatform/compose-native-distribution.html)

```powershell
.\gradlew.bat :composeApp:createDistributable
.\gradlew.bat :composeApp:packageExe
```

- To run the portable app, open `composeApp/build/compose/binaries/main/app/BudgetBuddy/BudgetBuddy.exe`. Distribute the entire `BudgetBuddy` folder so the launcher can find its runtime and libraries.
- To distribute an installer, use the `.exe` in `composeApp/build/compose/binaries/main/exe/`. Use `:composeApp:packageMsi` for an MSI installer.

### Linux desktop

Build on Linux using the JDK for the desired CPU architecture.

```sh
./gradlew :composeApp:createDistributable
./composeApp/build/compose/binaries/main/app/BudgetBuddy/bin/BudgetBuddy
tar -czf BudgetBuddy-linux.tar.gz -C composeApp/build/compose/binaries/main/app BudgetBuddy
```

Extract the archive and run `BudgetBuddy/bin/BudgetBuddy`. The archive includes Java. Receipt OCR needs your distribution's Tesseract and Leptonica native libraries. For an installer, use `:composeApp:packageDeb` with the Debian packaging tools or `:composeApp:packageRpm` with `rpmbuild`. The installers go under `composeApp/build/compose/binaries/main/deb/` and `rpm/`, respectively. [Compose native distributions](https://kotlinlang.org/docs/multiplatform/compose-native-distribution.html)

### Android release APK

Install Android SDK Platform 36 and Build Tools 36.0.0. Build the unsigned release APK with Gradle.

```sh
./gradlew :composeApp:assembleRelease
```

The APK is at `composeApp/build/outputs/apk/release/composeApp-release-unsigned.apk`. To make an installable release, sign it with your release keystore. Use the same signing key as a previously distributed APK if users should be able to upgrade in place. For a first release, create a keystore with Android Studio's **Generate Signed App Bundle or APK** wizard and back it up outside the repository. [Android app signing](https://developer.android.com/studio/publish/app-signing)

On Linux or macOS, set `ANDROID_HOME` to your SDK directory and run the following. Replace the keystore path and alias with yours. `apksigner` prompts for the passwords.

```sh
build_tools="$ANDROID_HOME/build-tools/36.0.0"
apk_dir="composeApp/build/outputs/apk/release"
"$build_tools/zipalign" -P 16 -f 4 \
  "$apk_dir/composeApp-release-unsigned.apk" "$apk_dir/BudgetBuddy-aligned.apk"
"$build_tools/apksigner" sign --ks "$HOME/budgetbuddy-release.jks" --ks-key-alias budgetbuddy \
  --out "$apk_dir/BudgetBuddy-release.apk" "$apk_dir/BudgetBuddy-aligned.apk"
"$build_tools/apksigner" verify --verbose "$apk_dir/BudgetBuddy-release.apk"
"$ANDROID_HOME/platform-tools/adb" install -r "$apk_dir/BudgetBuddy-release.apk"
```

## Financial intelligence

Open **Financial intelligence** from **Reports**, **More** on compact screens, or the desktop and web command palette. Choose **Day**, **Week**, or **Month** for the period snapshot. Open ledger evidence from an insight or the timeline. The timeline separates upcoming and overdue commitments from posted entries, and lists undated savings targets separately.

Enable unusual spending insights in **Preferences** to compare the same weekdays across earlier weeks. You can choose the history length and minimum absolute and percentage increases, dismiss an insight, or turn detection off. Merchant aliases require confirmation, and subscription suggestions need approval before they become manual-confirm schedules.

Use **Hide amounts** for on-screen privacy. The persistent amount-privacy setting applies to supported widgets and reminders. Daily briefing notifications are opt-in on Android and supported desktop systems. Web provides the in-app briefing. Quick action personalization is optional and its usage history is cleared when turned off.

## Back up and restore

Open **More → Backup and data → Back up data (.db)** to save a complete snapshot. On a new installation, you can restore it during onboarding. To restore into an existing installation, use **Restore from backup** in More and confirm the replacement. The app validates the backup before replacing local records.

**Export Transactions (CSV)** saves a spreadsheet-readable ledger. Use a SQLite backup to restore wallets, categories, budgets, templates, and settings along with transactions and debt records.

## Connect another device

Cloud Sync is off by default. Open **More → Cloud Sync** on a compact screen or **Settings → Cloud Sync** on a wider screen. Enter the URL and write token for your Turso database. If you enable encryption, use the same sync passphrase on every device. Encryption covers sensitive text and account details. Amounts, dates, and ledger references remain readable by the database.

Use **Pair Another Device** to get a connection key. On the second device, choose **Link Existing Sync** and paste the key. On Android, you can also scan its QR code. The key contains the database token, so share it only with a device you trust. You can disconnect at any time and keep your local ledger.

## Project layout

| Path | Contents |
| --- | --- |
| [`composeApp/src/commonMain`](composeApp/src/commonMain) | Shared Compose UI, finance rules, SQLite schema and queries, and bundled assets |
| [`composeApp/src/androidMain`](composeApp/src/androidMain), [`composeApp/src/jvmMain`](composeApp/src/jvmMain), and [`composeApp/src/wasmJsMain`](composeApp/src/wasmJsMain) | Entry points, receipt capture and OCR, quick launchers, and reminder delivery |
| [`composeApp/src/iosMain`](composeApp/src/iosMain) | Existing iOS platform integration |
| [`composeApp/src/commonTest`](composeApp/src/commonTest) and [`composeApp/src/androidInstrumentedTest`](composeApp/src/androidInstrumentedTest) | Shared unit tests and Android SQLite integration tests |
| [`iosApp`](iosApp) | Xcode project and Swift app entry point |
| [docs](docs) | [Documentation index](docs/INDEX.md), [design system](docs/design_system.md), [architecture guides](docs/architecture), and [feature specifications](docs/specs) |

The app uses Kotlin Multiplatform, Compose Multiplatform, SQLDelight with bundled SQLite, and `kotlinx-datetime`. Currency amounts are stored as whole-rupiah `Long` values. Transaction timestamps are stored in UTC and displayed in the device's local time zone.

## Tests

```sh
./gradlew :composeApp:jvmTest :composeApp:testDebugUnitTest :composeApp:lintDebug
./gradlew :composeApp:connectedDebugAndroidTest
./gradlew :composeApp:wasmJsBrowserTest
```

The instrumentation tests require a connected Android device or running emulator. The Wasm tests run in headless Chromium.

The Web app bundles [sql.js 1.14.1](composeApp/src/wasmJsMain/resources/sqlite/LICENSE) for SQLite, plus Tesseract.js 6.0.1 and the Tesseract.js Core 6.0.0 LSTM builds for OCR. The English and Indonesian models come from tessdata_fast 4.1.0. [Web OCR licenses](composeApp/src/wasmJsMain/resources/ocr) [Model license](composeApp/src/jvmMain/resources/ocr/MODEL-LICENSE)

Bundled font, icon, and QR encoder licenses are in [`composeResources/files/licenses`](composeApp/src/commonMain/composeResources/files/licenses).
