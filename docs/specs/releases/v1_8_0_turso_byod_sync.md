# Offline-First Turso BYOD Sync, HLC Conflict Resolution, Client-Side E2EE & QR/Key Pairing (`v1.8.0`)

[Docs index](../../INDEX.md) · [Release specs](../../INDEX.md#release-specs)

- **Module:** Turso (libSQL) Hrana HTTP Pipeline Client, Hybrid Logical Clock (HLC) & Tombstone Engine, Additive-Only Schema Evolution Guard, Optional Client-Side AES-256-GCM E2EE, & One-Step QR/Connection Key Device Pairing
- **Version:** `1.8.0`
- **Depends On:** [v1.7.1 Grouped More Hub & Unified Settings](v1_7_1_grouped_more_hub.md), [v1.7.2 Reactive Mascot](v1_7_2_reactive_mascot.md), [v1.7.3 Account Details & Smart Receipts](v1_7_3_account_details_smart_receipt.md), [v1.7.0 Desktop & Web Workspace](v1_7_0_desktop_web_keyboard.md), [design system](../../design_system.md)

For the shipped local schema, sync table mappings, and platform limits, see [Database schema and sync](../../architecture/database_schema_and_sync.md) and the [platform matrix](../../architecture/platform_matrix.md).

- **Target Platforms:** Android (`androidMain`), Desktop (`jvmMain`), Web (`wasmJsMain` / `jsMain`) — *Do not modify or add `iosMain`*
- **Architecture:** 100% Offline-First Local SQLite (`commonMain`), Pure Ktor Hrana HTTP API (`/v2/pipeline`) — Zero Native JNI Sync Drivers, Single Write Gate & Ledger Balance Reconciliation

---

## 1. Release Overview & Architectural Principles (`v1.8.0`)

**BudgetBuddy v1.8.0** introduces optional, Bring-Your-Own-Database (**BYOD**) multi-device cloud synchronization powered by **Turso (libSQL)** while preserving BudgetBuddy's zero-tracking, offline-first guarantee:

1. **Local SQLite Remains the Single Source of Truth:** All UI reads and writes execute immediately against local SQLite (`0 ms` network latency). Cloud sync runs asynchronously in the background and never blocks offline usage.
2. **Pure Ktor Hrana HTTP Transport (`commonMain`):** Communicates with Turso via the `/v2/pipeline` HTTP JSON API using Ktor Client, ensuring 100% identical sync behavior across **Android**, **Desktop (JVM)**, and **Web (`wasmJs`)** without native JNI SQLite driver incompatibilities.
3. **Deterministic HLC Conflict Resolution & Tombstones:** Uses a **Hybrid Logical Clock (HLC)** (`<16-digit-ms>:<6-digit-counter>:<deviceId>`) and soft-delete tombstones (`deleted_at_epoch`) for causal Last-Write-Wins (LWW) merging without resurrecting deleted records.
4. **Additive-Only Schema Evolution:** Remote DDL bootstrap and pull deserialization tolerate additive columns (`ALTER TABLE ... ADD COLUMN`) and ignore unknown extra columns so older and newer app clients never crash when syncing against the same Turso database.
5. **Optional Client-Side E2EE (`AES-256-GCM`):** Users can optionally encrypt sensitive descriptive and PII fields (`title`, `note`, `account_number`, `account_holder_name`, `person_name`, `description`) on-device before pushing to Turso, while keeping structural ledger/foreign-key columns unencrypted for deterministic sync and balance reconciliation.
6. **One-Step Device Pairing (QR Code & Connection Key):** Easily link a second phone, laptop, or browser tab using a pure Compose `Canvas` QR code or a 1-tap copyable `budgetbuddy://pair?data=...` connection key.

---

## 2. Application Version Bump (`1.8.0`) — Standing Release Rule

Synchronize the version string and build numbers across every module and manifest:
1. **`commonMain`:** Update `AppInfo.VERSION_NAME = "1.8.0"` and increment `AppInfo.VERSION_CODE` (`+1`). Ensure `About` displays `"Version ${AppInfo.VERSION_NAME}"` (`Version 1.8.0`).
2. **Gradle (`gradle/libs.versions.toml` / `composeApp/build.gradle.kts`):** Update Android `versionName = "1.8.0"`, increment `versionCode` (`+1`), and update Desktop `nativeDistributions { packageVersion = "1.8.0" }`.
3. **Web PWA (`wasmJsMain` / `jsMain`):** Update `"version": "1.8.0"` in `manifest.json` (and `package.json` if present).

---

## 3. Additive Sync Metadata Schema & Hybrid Logical Clock (`commonMain`)

### 3.1 Additive-Only Sync Columns Across Synced Tables

Using idempotent `PRAGMA table_info(<table>)` migrations, ensure every synced entity table includes 3 additive metadata columns:

* **Synced Tables (10):** `categories`, `wallets`, `budgets`, `savings_pockets`, `recurring_transactions`, `investments`, `borrow_lend_entries`, `auto_categorize_rules`, `pinned_templates`, and `transactions`.
* **Columns Added:**
  ```sql
  ALTER TABLE <table> ADD COLUMN updated_hlc TEXT NOT NULL DEFAULT '';
  ALTER TABLE <table> ADD COLUMN deleted_at_epoch INTEGER NULL;
  ALTER TABLE <table> ADD COLUMN origin_device_id TEXT NOT NULL DEFAULT '';
  ```
* **Local Mutation Contract:**
  * Every local `INSERT` or `UPDATE` stamps `updated_hlc = hlc.tick(nowMs)` and `origin_device_id = localDeviceId`.
  * Every local deletion executes a soft-delete (`SET deleted_at_epoch = nowEpoch, updated_hlc = hlc.tick(nowMs), origin_device_id = localDeviceId`), and all active UI queries filter `WHERE deleted_at_epoch IS NULL`.
  * On first upgrade to `v1.8.0`, backfill any existing rows where `updated_hlc = ''` with an initial HLC timestamp so pre-existing local data is eligible for initial upload when Turso sync is connected.

### 3.2 Hybrid Logical Clock (`HybridLogicalClock`)

* **Canonical String Format:**
  `"%016d:%06d:%s".format(physicalMs, logicalCounter, deviceId)`
  *(Example: `"0001765204500123:000001:a8f3c2d1"`)*
  * Fixed-width zero padding guarantees that standard lexicographical string comparison (`>`, `<`, `ORDER BY updated_hlc ASC`) in both SQLite and Turso matches exact causal ordering.
* **Clock Operations:**
  * `tick(nowMs: Long): String`: Advances `physicalMs = max(lastPhysicalMs, nowMs)`, increments `logicalCounter` if `physicalMs == lastPhysicalMs` else resets to `0`, and returns the formatted HLC string.
  * `update(remoteHlc: String, nowMs: Long): String`: Parses `remotePhysicalMs` and `remoteCounter`, sets `physicalMs = maxOf(lastPhysicalMs, remotePhysicalMs, nowMs)`, adjusts `logicalCounter` cleanly to recover from wall-clock drift across devices, and returns the updated HLC string.

### 3.3 Platform Secure Credential & Watermark Storage (`SyncConfigStore`)

Persist sync state locally (never synced to Turso):
* `remoteUrl: String?`
* `authToken: String?`
* `deviceId: String` (UUIDv4 generated once per installation)
* `lastPushedHlc: String` (default `""`)
* `lastPulledHlc: String` (default `""`)
* `lastSyncEpoch: Long?`
* `e2eeEnabled: Boolean` (default `false`)
* `e2eeSaltBase64: String?`
* **Platform Storage Backends:** `EncryptedSharedPreferences` / Android Keystore (`androidMain`), encrypted local preferences file (`jvmMain`), and WebCrypto-backed storage (`wasmJsMain` / `jsMain`).

---

## 4. Turso Hrana HTTP Client, Schema Guard & Client-Side E2EE

### 4.1 `TursoHranaClient` (`commonMain`)

* **Endpoint Normalization:** Convert `libsql://<db-host>` automatically to `https://<db-host>/v2/pipeline`.
* **Authentication & Protocol:** Send `POST /v2/pipeline` with header `Authorization: Bearer <authToken>` and JSON batch requests (`execute` parameterized SQL statements followed by `close`), mapping Hrana typed values (`null`, `integer`, `text`, `real`, `blob`).
* **Batched Execution:** Chunk large initial sync pushes into batches of up to `100` statements per Hrana pipeline request to stay well within HTTP payload and statement limits.

### 4.2 `AdditiveSchemaGuard`

1. **Idempotent Remote Bootstrap:** On initial connection ("Test & Connect") or app version upgrade, execute `CREATE TABLE IF NOT EXISTS ...` for all 10 synced tables followed by idempotent `ALTER TABLE ... ADD COLUMN ...` statements (ignoring SQLite `"duplicate column name"` responses).
2. **Forward-Compatible Pull Deserialization:** Map pulled rows by column name and **silently ignore unknown extra columns** added by newer app versions.

### 4.3 Optional Client-Side E2EE (`SyncCryptoProvider`)

* **Key Derivation:** Derive a 256-bit AES key from the user's **Sync Passphrase** and random 128-bit salt using **PBKDF2-HMAC-SHA256 (`100,000` iterations)**. Store a verification hash (`SHA-256(derivedKey + "budgetbuddy-verify")`) locally (and in a remote `_sync_meta` row) to validate passphrases immediately upon pairing.
* **Ciphertext Format:** Encrypt non-null string fields with **AES-256-GCM** using a fresh random 96-bit IV per field write, encoded as:
  `enc:v1:<base64url(iv || ciphertext || 128bit_tag)>`
* **Field Classification:**
  * **Encrypted Fields (PII & Descriptive):** `title`, `note`, `account_number`, `account_holder_name`, `person_name`, `description`, `keyword_pattern`.
  * **Cleartext Structural Fields:** `id`, `updated_hlc`, `deleted_at_epoch`, `origin_device_id`, `wallet_id`, `to_wallet_id`, `category_id`, `type`, `amount_idr`, `credit_limit_idr`, `statement_day`, `due_day`, `timestamp_epoch`, `is_archived`, `include_in_total`, `icon_key`, `color_hex`.
* **Passphrase Off:** When E2EE is disabled, fields are transmitted as standard UTF-8 text with zero encryption overhead.

---

## 5. Bidirectional Delta Sync Engine (`SyncEngine`)

Execute sync cycles inside a `Mutex` single-flight lock so overlapping triggers coalesce cleanly:

### 5.1 Push Phase (`Local -> Turso`)

1. Query local rows where `updated_hlc > lastPushedHlc` ordered by `updated_hlc ASC` in foreign-key topological order:
   * **Wave 1:** `categories`, `wallets`
   * **Wave 2:** `budgets`, `savings_pockets`, `recurring_transactions`, `investments`, `borrow_lend_entries`, `auto_categorize_rules`, `pinned_templates`
   * **Wave 3:** `transactions`
2. Encrypt sensitive fields if `e2eeEnabled == true`.
3. Execute conditional LWW upserts on Turso:
   ```sql
   INSERT INTO <table> (<columns>) VALUES (<placeholders>)
   ON CONFLICT(id) DO UPDATE SET <col = excluded.col, ...>
   WHERE excluded.updated_hlc > <table>.updated_hlc;
   ```
4. Advance `lastPushedHlc` to the maximum `updated_hlc` pushed in the batch only after Turso confirms commit.

### 5.2 Pull Phase (`Turso -> Local`)

1. Query remote rows where `updated_hlc > lastPulledHlc` ordered by `updated_hlc ASC` across Waves 1 → 2 → 3.
2. Decrypt `enc:v1:...` fields if `e2eeEnabled == true`.
3. Inside **one atomic local SQLite transaction**:
   * For each remote row, inspect local `updated_hlc`. Apply `INSERT OR REPLACE` only if the row does not exist locally or `remote.updated_hlc > local.updated_hlc`.
   * Advance local clock via `hlc.update(remote.updated_hlc, nowMs)`.
   * Apply soft-delete tombstones (`deleted_at_epoch != NULL`) without resurrecting deleted entities.
   * Execute **`reconcileWalletBalances()`** at the end of the transaction so cached `wallets.balance_idr` reflects all newly pulled `INCOME`, `EXPENSE`, and `TRANSFER` records accurately.
4. Advance `lastPulledHlc` and update `lastSyncEpoch`.

### 5.3 Background Sync Triggers & Error Handling

* **Automatic Triggers:**
  1. App launch / foreground resume (non-blocking coroutine).
  2. Debounced (`3 seconds`) after any local repository mutation.
  3. Explicit user tap on **`Sync Now`**.
* **Resilience:** When offline or receiving transient `429` / `5xx` responses, transition status silently to `Offline` or `Retrying` with exponential backoff (`5s -> 15s -> 45s`) without modal interruptions.

---

## 6. Unified `Cloud Sync (Turso)` Settings UI & QR / Key Device Pairing

### 6.1 Navigation & Status Pill (`More` & `Settings`)

* Add **`Cloud Sync`** under **Group 4 (`Data & App Info`)** on `MoreScreen` (`Compact` `< 600.dp`) and in the unified `Settings` pane (`Medium`/`Expanded` `>= 600.dp`).
* Display live trailing status summary:
  * `"Not configured"` (when unlinked)
  * `"Synced · Just now"` / `"Synced · 5m ago"`
  * `"Syncing..."`
  * `"Offline · Local mode"`
  * `"Attention needed"` (e.g., invalid token or E2EE passphrase mismatch)

### 6.2 Manual Connection & Initial Sync Flow

* Form inputs:
  * **Turso Database URL** (`libsql://...` or `https://...`)
  * **Auth Token** (masked password field with visibility toggle)
  * **End-to-End Encryption (Optional)** switch + **Sync Passphrase** input
* **`Test & Connect` Button:**
  1. Validates URL/token via a lightweight `SELECT 1` Hrana pipeline ping.
  2. Runs `AdditiveSchemaGuard` remote table bootstrap.
  3. Verifies or initializes the E2EE passphrase verifier if E2EE is enabled.
  4. Saves credentials to `SyncConfigStore` and runs an immediate bidirectional sync.

### 6.3 One-Step Multi-Device Pairing (`PairingBundle`)

* **Payload Format:** Serialize compact JSON `{"v":1,"url":"...","token":"...","e2ee":true,"salt":"..."}` as Base64URL inside:
  `budgetbuddy://pair?data=<base64url>`
  *(Note: For security, the E2EE passphrase itself is never embedded in the QR/connection key; the receiving device prompts the user to enter their passphrase and verifies it against the key verifier.)*
* **Sender Device (`Pair Another Device` Dialog):**
  * Renders a crisp, high-contrast **QR Code** drawn with pure Compose `Canvas` (`commonMain`, built-in Reed-Solomon QR encoder—zero external QR image libraries).
  * Provides a **`Copy Connection Key`** button copying the `budgetbuddy://pair?data=...` string to the clipboard.
* **Receiver Device (`Link Existing Sync` Sheet):**
  * **`Paste Connection Key` (All Platforms):** Parses clipboard or pasted `budgetbuddy://pair?data=...` text and connects in one tap.
  * **`Scan QR Code` (Android):** Opens camera QR scanner / gallery QR image decoder to parse `budgetbuddy://pair?data=...` automatically.
* **`Disconnect Sync` Action:** Clears stored `remoteUrl`, `authToken`, and sync watermarks on the current device after confirmation while preserving 100% of local SQLite records.

---

## 7. Verification (`commonTest` & Multi-Platform Build)

1. **Unit Tests (`commonTest`):**
   * Assert `AppInfo.VERSION_NAME == "1.8.0"`.
   * **`HybridLogicalClock`:** Verify strict monotonicity, lexicographical ordering, and clock-skew recovery (`update(remoteHlc, nowMs)`).
   * **Bidirectional Sync & Conflict Resolution:** Simulate two independent SQLite repositories syncing through a mock Hrana transport; verify concurrent edits resolve via HLC LWW, tombstones delete records cleanly without resurrection, and post-pull `reconcileWalletBalances()` produces identical `balance_idr` on both devices.
   * **E2EE Round-Trip:** Verify `SyncCryptoProvider` AES-256-GCM encrypt/decrypt round-trip, unique IVs per encryption, and rejection of an incorrect passphrase.
   * **Forward-Compatible Pull:** Verify `AdditiveSchemaGuard` deserializes remote rows containing unknown extra columns without throwing exceptions.
   * **`PairingBundle`:** Verify encode/decode round-trip and malformed URI validation.
2. **Multi-Platform Build & Regression Check:**
   * Compile `commonMain`, `androidMain`, `jvmMain`, and `wasmJsMain`/`jsMain` and run `./gradlew testDebugUnitTest` / `jvmTest` to confirm zero build or test regressions.
