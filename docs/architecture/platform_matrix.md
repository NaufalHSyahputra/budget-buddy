# Platform matrix

[Docs index](../INDEX.md)

BudgetBuddy shares its Compose UI, finance rules, and SQLDelight schema across Android, Desktop (JVM), Web (WasmJS), and iOS. The platform entry points supply the SQLite connection and any integrations available on that target.

BudgetBuddy v2.1.1 requires Android 14 (API 34). Android 16 (API 36) is the primary target, with Android 14 and 15 (API 35) in the compatibility matrix. The Android build uses compile and target SDK 36. Android 13 and older cannot install or upgrade to this release. See the [release verification report](../releases/post-v2.1-hardening-verification.md) for runtime results.

| Capability | Android | Desktop (JVM) | Web (WasmJS) | iOS |
| --- | --- | --- | --- | --- |
| SQLite | `BundledSqlDelightDriver` wraps AndroidX `BundledSQLiteDriver`. The app stores its database in its private database directory. | Same bundled driver. The database is in the user's application data directory. | `BundledSqlDelightDriver` adapts a sql.js connection. The browser persists a SQLite snapshot in origin-specific local storage. HTTPS or localhost and Web Locks are required. Storage quotas apply. | Same bundled native driver. The database lives in Application Support. |
| Receipt OCR | ML Kit Latin text recognition processes photos, gallery images, and images shared into the app. | Tess4J uses the bundled English and Indonesian models. Import an image, paste it, or drop it onto the app. Linux and macOS need native Tesseract and Leptonica libraries. Windows needs the Visual C++ runtime. | Tesseract.js runs in a worker with bundled English and Indonesian models. Open, paste, or drop an image. The service worker caches the OCR assets for offline use. | No receipt capture or OCR integration. |
| Automation Inbox and key | Device-local review and optional trusted posting. Android Keystore protects the automation key. | Same Inbox and posting workflow. An encrypted file in the app data directory protects the key. | Same Inbox and posting workflow. Web Crypto protects the key with an IndexedDB-backed key. | Shared review UI. |
| Automation links | `budgetbuddy://` routes via app intents and NFC. | Linux registers a MIME handler, Windows registers a user-level protocol handler, and macOS uses the application bundle URL handler. A second process forwards links to the running app over loopback. | Hash and query routes. Installed PWAs on supported browsers can accept shared text. | No native automation link adapter. |
| Notification capture | Optional Android notification access with a searchable installed-app picker and default wallet mapping. | — | — | — |
| Statement import | Shared PDFs can use on-device text recognition. | CSV and text-based PDF via file picker or drag and drop. | CSV and text-based PDF via file picker or drag and drop. | — |
| Voice and local models | System speech or optional Whisper Base Q5_1. Optional Qwen classifier via JNI. | Optional Whisper Base Q5_1 and Qwen classifier via JNI. Build the libraries for the target OS and CPU. | Browser-managed speech where supported. | — |
| Quick actions, widgets, and shortcuts | Glance small and medium home-screen widgets, launcher shortcuts, and incoming receipt shares. The medium widget shows up to three pinned templates. | System tray actions where supported. The app also has a command palette and workspace shortcuts, including new expense and receipt paste. | Installed PWA shortcuts open an action through the launch URL. The app also has a command palette and workspace shortcuts. | No platform widgets, app shortcuts, or receipt share entry point. |
| Reminders | AlarmManager schedules daily and credit reminders. Android notification permission applies where required. The app uses an inexact alarm when exact alarm access is unavailable. | The running app evaluates reminders and uses tray notifications where the system tray is available. | The open app evaluates reminders. Delivery requires permission and a visible tab. Browsers that require service worker notifications use that path. | No platform notification delivery. |
| SQLite backup, restore, and CSV export | Android document pickers open backups and choose where to save SQLite or CSV files. | Swing file choosers handle restore and export. | A browser file picker imports backups. SQLite and CSV export as browser downloads. | The iOS document picker imports backups and exports temporary SQLite or CSV files to a user-selected location. |
| Financial intelligence | Local insights, evidence, timeline, and opt-in scheduled briefings. | Local insights and evidence. Briefing notifications require a running app and a system tray. | Local, offline reports and timeline. The briefing remains available in the app. | Shared storage builds with the new schema. Platform-specific briefing delivery is outside v2.1 scope. |
| Turso BYOD sync and pairing | Ktor OkHttp transport and Android Keystore-backed credential storage. Enter, paste, or share a connection key. Scan a QR code with the camera or select an existing QR image. | Ktor CIO transport and encrypted local credential files. Display a QR code or copy and paste a connection key. | Ktor JS transport and Web Crypto. IndexedDB holds the encryption key for credentials stored in local storage. Display a QR code or copy and paste a connection key. | No Turso sync or QR pairing integration. |

Android can also display a pairing QR code. On Desktop and Web, use a connection key to join from that device. If optional field encryption is enabled, enter the passphrase separately on the receiving device. See [database schema and sync](database_schema_and_sync.md#how-turso-sync-works).

## Data portability

SQLite backups can contain account details and captured notification text. Restoring a backup issues a new device automation key.

The Android system backup and device-transfer rules exclude the ledger and widget caches. BudgetBuddy rebuilds its widget snapshots from local data. Use the app’s `.db` export and restore for explicit backups.

The browser database belongs to its origin. To move records to a different host or browser profile, export a `.db` backup and restore it in the new location.

## Release verification

The v2.0.0 validation covered Linux JNI inference and URI forwarding, plus Chromium file import, shared text, and offline reload. Android notification and microphone behavior and Windows/macOS URL registration still need device testing.

## Source entry points

- [Android activity](../../composeApp/src/androidMain/kotlin/app/financialgps/MainActivity.kt), [receipt and widget integrations](../../composeApp/src/androidMain/kotlin/app/financialgps/quickactions), [alarm scheduling](../../composeApp/src/androidMain/kotlin/app/financialgps/reminders/AndroidReminders.kt), and [Android sync](../../composeApp/src/androidMain/kotlin/app/financialgps/sync/AndroidSyncPlatform.kt).
- [Desktop app](../../composeApp/src/jvmMain/kotlin/app/financialgps/DesktopApp.kt), [tray and OCR integrations](../../composeApp/src/jvmMain/kotlin/app/financialgps/quickactions), and [Desktop sync](../../composeApp/src/jvmMain/kotlin/app/financialgps/sync/DesktopSyncPlatform.kt).
- [Web app](../../composeApp/src/wasmJsMain/kotlin/app/financialgps/WebApp.kt), [browser SQLite](../../composeApp/src/wasmJsMain/kotlin/app/financialgps/data/DatabasePlatform.wasm.kt), [offline service worker](../../composeApp/src/wasmJsMain/resources/offline.js), and [browser sync](../../composeApp/src/wasmJsMain/kotlin/app/financialgps/sync/BrowserSyncPlatform.kt).
- [iOS view controller](../../composeApp/src/iosMain/kotlin/app/financialgps/MainViewController.kt) and [document pickers](../../composeApp/src/iosMain/kotlin/app/financialgps/ui/files).
- [Bundled SQLite connection](../../composeApp/src/sqliteNativeMain/kotlin/app/financialgps/data/NativeSQLite.kt) and [SQLDelight driver adapter](../../composeApp/src/commonMain/kotlin/app/financialgps/data/BundledSqlDelightDriver.kt).
