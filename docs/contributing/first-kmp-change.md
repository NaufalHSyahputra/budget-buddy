# Start here for Kotlin Multiplatform

[Docs index](../INDEX.md) · [Platform matrix](../architecture/platform_matrix.md)

Run BudgetBuddy on Desktop first. It uses the shared Compose screens, finance rules, and SQLite queries, so you can follow an expense from the screen to the database with one debugger. Use JDK 17 and run these commands from the repository root.

```sh
./gradlew :composeApp:run
./gradlew :composeApp:jvmTest
```

Complete onboarding and create a test wallet. On a wide window, press **N**, enter an expense, and save it. Resize below 600 dp and try the bottom navigation’s **+** button to see the compact form. Both forms use the same save path. [Setup for each target](../../Readme.MD#run-locally)

## Follow Save expense

1. **Compose form.** The keyboard dialog and compact wizard collect the amount, wallet, category, and date. Each emits a typed `TransactionEntrySubmission` through `TransactionEntryDialogs.onSave`. Set a breakpoint there and check how the input becomes `TransactionDetails`. [Keyboard form](../../composeApp/src/commonMain/kotlin/app/financialgps/ui/transactions/KeyboardTransactionDialog.kt) · [Compact form](../../composeApp/src/commonMain/kotlin/app/financialgps/ui/transactions/TransactionWizard.kt) · [Transaction entry](../../composeApp/src/commonMain/kotlin/app/financialgps/ui/transactions/TransactionEntry.kt)
2. **Shared Kotlin.** `MainShell` coordinates navigation and saving feedback. It runs the save on the platform’s storage dispatcher. `saveTransactionEntry` chooses the store operation for the submission. An ordinary new expense calls `FinanceStore.recordTransaction`, which applies smart rules and passes the result to `recordLedgerTransaction`. All monetary values along this path are `Long` IDR. [Main shell](../../composeApp/src/commonMain/kotlin/app/financialgps/ui/navigation/MainShell.kt) · [Finance store](../../composeApp/src/commonMain/kotlin/app/financialgps/data/FinanceStore.kt)
3. **Atomic SQLite write.** `FinanceStore.write` opens one transaction. The ledger code validates the category, then `applyLedgerChanges` updates balances in the local `accounts` table and `insertLedger` calls the SQLDelight-generated `insertTransaction` query. A transfer’s fee, if present, goes through the same transaction. Sync metadata is stamped before commit. Keep related reads and writes in this gate so partial changes roll back together. [SQLDelight schema and queries](../../composeApp/src/commonMain/sqldelight/app/financialgps/data/sql/Finance.sq) · [Sync architecture](../architecture/database_schema_and_sync.md)
4. **Reactive refresh.** After commit, the store publishes a new `revision` on a `StateFlow`. The shell collects it and reloads the SQLite snapshot off the UI dispatcher. The ledger and wallet totals recompose from that snapshot. The Inbox uses the same revision signal through `AutomationIngestionEngine.observe()`. [Finance store](../../composeApp/src/commonMain/kotlin/app/financialgps/data/FinanceStore.kt) · [Inbox observation](../../composeApp/src/commonMain/kotlin/app/financialgps/ui/automation/AutomationInboxDialogs.kt)

For a first debugging exercise, start with a test wallet holding Rp 100.000. Save a Rp 15.000 expense and inspect the transaction and wallet balance at each breakpoint. The wallet should show Rp 85.000 after the revision changes. Use a disposable database for experiments with ledger writes.

## Find the right source set

Everything below lives in the `composeApp` Gradle module. Gradle connects the intermediate sets to their target sets with `dependsOn`. [Source-set configuration](../../composeApp/build.gradle.kts)

| Source set | Where it runs | What belongs there |
| --- | --- | --- |
| [commonMain](../../composeApp/src/commonMain) | Android, Desktop, Web, iOS | Compose UI, finance models and rules, SQLDelight queries, shared repositories |
| [androidMain](../../composeApp/src/androidMain) | Android | Activity startup, Keystore storage, notification listener, widgets |
| [jvmMain](../../composeApp/src/jvmMain) | Windows, Linux, macOS | Desktop window and tray, Desktop credential storage |
| [wasmJsMain](../../composeApp/src/wasmJsMain) | Browser | Web startup and storage, browser integrations |
| [iosMain](../../composeApp/src/iosMain) | iOS | Existing app entry point and platform adapters |
| [sqliteNativeMain](../../composeApp/src/sqliteNativeMain) | Android, Desktop, iOS | Bundled SQLite adapter |
| [syncJvmMain](../../composeApp/src/syncJvmMain) | Android, Desktop | Shared JVM crypto and native model bindings |
| [notificationTargetMain](../../composeApp/src/notificationTargetMain) | Android, Desktop, Web | Shared reminder and quick-action code |

Two common ways to connect shared code to a platform implementation:

- **`expect` / `actual`.** The shared database code declares `openSQLite`, `storageDispatcher`, and the file operations it needs. The target supplies the implementation, including the browser’s SQLite adapter. [Database contract](../../composeApp/src/commonMain/kotlin/app/financialgps/data/DatabasePlatform.kt) · [Wasm implementation](../../composeApp/src/wasmJsMain/kotlin/app/financialgps/data/DatabasePlatform.wasm.kt)
- **Constructor injection.** `FinanceStore` passes a `SyncSecretStorage` instance to the automation engine. Android, Desktop, and Web choose the implementation when constructing the store. Tests can supply in-memory storage and a fixed clock to reproduce a scenario. [Android wiring](../../composeApp/src/androidMain/kotlin/app/financialgps/automation/AndroidAutomation.kt) · [Desktop wiring](../../composeApp/src/jvmMain/kotlin/app/financialgps/DesktopApp.kt) · [Web wiring](../../composeApp/src/wasmJsMain/kotlin/app/financialgps/WebApp.kt)

## Choose a test

Use `commonTest` for calculations and decisions that can run without SQLite. For example, `AutomationTest` can check that a trusted capture is ready to post and the same capture needs review in a review-only flow. Use `jvmTest` for workflows that must verify persisted rows, balances, or HLC metadata. `AutomationStoreTest` and `LedgerWorkspaceStoreTest` use disposable SQLite stores. [Shared decision tests](../../composeApp/src/commonTest/kotlin/app/financialgps/automation/AutomationTest.kt) · [Inbox store tests](../../composeApp/src/jvmTest/kotlin/app/financialgps/data/AutomationStoreTest.kt) · [Ledger store tests](../../composeApp/src/jvmTest/kotlin/app/financialgps/data/LedgerWorkspaceStoreTest.kt)

```sh
./gradlew :composeApp:jvmTest --tests 'app.financialgps.automation.AutomationTest'
./gradlew :composeApp:jvmTest --tests 'app.financialgps.data.LedgerWorkspaceStoreTest'
```

JVM tests also run the shared tests. Before sending a change that touches shared or platform code, check the other target builds. Android unit tests need an Android SDK. The Wasm browser test task needs Chrome or Chromium.

```sh
./gradlew :composeApp:testDebugUnitTest :composeApp:jvmTest :composeApp:wasmJsBrowserTest
```
