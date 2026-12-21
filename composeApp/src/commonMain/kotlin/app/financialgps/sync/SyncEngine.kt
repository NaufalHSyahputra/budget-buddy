package app.financialgps.sync

import app.financialgps.data.FinanceStore
import app.financialgps.data.storageDispatcher
import app.financialgps.domain.FeatureFlag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Clock

internal enum class SyncStatus { UNCONFIGURED, READY, SYNCING, SYNCED, PAUSED, OFFLINE, ATTENTION }

internal data class SyncUiState(
    val status: SyncStatus = SyncStatus.UNCONFIGURED,
    val host: String? = null,
    val encrypted: Boolean = false,
    val lastSync: Long? = null,
    val problem: String? = null,
) {
    fun label(now: Long): String = when (status) {
        SyncStatus.UNCONFIGURED -> "Not configured"
        SyncStatus.READY -> "Connected"
        SyncStatus.SYNCING -> "Syncing…"
        SyncStatus.PAUSED -> "Paused"
        SyncStatus.OFFLINE -> "Offline · Local mode"
        SyncStatus.ATTENTION -> "Attention needed"
        SyncStatus.SYNCED -> {
            val minutes = ((now - (lastSync ?: now)).coerceAtLeast(0)) / 60_000
            when {
                minutes == 0L -> "Synced · Just now"
                minutes < 60L -> "Synced · ${minutes}m ago"
                minutes < 1440L -> "Synced · ${minutes / 60}h ago"
                else -> "Synced · ${minutes / 1440}d ago"
            }
        }
    }
}

internal data class SyncSettingsInput(val url: String, val token: String, val encrypted: Boolean, val passphrase: String,
    val pairingSalt: String? = null, val paired: Boolean = false) {
    override fun toString() = "SyncSettingsInput(encrypted=$encrypted, paired=$paired)"
}

internal class SyncEngine(
    private val store: FinanceStore,
    private val configStore: SyncConfigStore,
    private val crypto: SyncCryptoProvider,
    private val transport: (String, String) -> HranaTransport,
    private val clock: Clock = Clock.System,
) {
    private val gate = Mutex()
    private val requests = MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 1)
    private val mutableState = MutableStateFlow(SyncUiState())
    val state = mutableState.asStateFlow()
    private var config: SyncConfig? = null
    private var initialized = false
    private var bootstrapped = false

    fun requestSync() { requests.tryEmit(Unit) }

    @OptIn(FlowPreview::class)
    suspend fun run(foreground: Flow<Unit>): Unit = coroutineScope {
        gate.withLock {
            if (!initialized) {
                try {
                    config = configStore.load()
                    if (config != null) store.featureFlags.preserveConfiguredSync()
                    publish(if (config?.lastSyncEpoch != null) SyncStatus.SYNCED else SyncStatus.READY)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    mutableState.value = SyncUiState(SyncStatus.ATTENTION, problem = "Could not read saved sync settings")
                }
                initialized = true
            }
        }
        val configured = state.map { it.host != null }.distinctUntilChanged()
        combine(configured, store.featureFlags.observe(FeatureFlag.SYNC)) { connected, enabled -> connected to enabled }
            .distinctUntilChanged().collectLatest { (connected, enabled) ->
                if (!connected) return@collectLatest
                if (!enabled) {
                    gate.withLock { if (config != null) publish(SyncStatus.PAUSED) }
                    return@collectLatest
                }
                coroutineScope {
                    launch { foreground.collect { requestSync() } }
                    launch { store.syncRevision.drop(1).debounce(3000L).collect { requestSync() } }
                    requestSync()
                    requests.collect {
                        for (wait in listOf(0L, 5000L, 15000L, 45000L)) {
                            if (wait > 0) delay(wait)
                            if (!syncOnce()) break
                        }
                    }
                }
            }
    }

    suspend fun connect(input: SyncSettingsInput): Boolean = gate.withLock {
        mutableState.value = mutableState.value.copy(status = SyncStatus.SYNCING, problem = null)
        var key: ByteArray? = null
        try {
            val endpoint = tursoEndpoint(input.url)
            val token = input.token.trim()
            require(token.length in 1..8192 && token.all { it in '!'..'~' }) { "Enter a valid auth token" }
            val remote = transport(endpoint, token)
            remote.transaction(write = false) { execute(listOf(SyncStatement("SELECT 1", wantRows = true))) }
            val metadata = remote.transaction(write = true) {
                AdditiveSchemaGuard.initialize(this)
                readMetadata()
            }
            require(metadata == null || metadata.encrypted == input.encrypted) { "This database uses a different encryption setting" }
            require(!input.paired || metadata != null) { "Set up sync on the first device before pairing" }
            val salt = when {
                !input.encrypted -> null
                metadata != null -> requireNotNull(metadata.salt)
                else -> syncBase64.encode(crypto.randomBytes(16))
            }
            require(input.pairingSalt == null || input.pairingSalt == salt) { "This connection key is no longer current" }
            key = salt?.let {
                require(input.passphrase.isNotBlank()) { "Enter your sync passphrase" }
                val bytes = syncBase64.decode(it)
                require(bytes.size == 16)
                crypto.derive(input.passphrase, bytes)
            }
            val verifier = key?.let { SyncFieldCipher(crypto, it).verifier() }
            val verified = remote.transaction(write = true) {
                execute(listOf(SyncStatement("INSERT OR IGNORE INTO _sync_meta VALUES (1, ?, ?, ?)",
                    listOf(SqlValue.Integer(if (input.encrypted) 1 else 0), salt.sqlText(), verifier.sqlText()))))
                readMetadata()
            }
            require(verified?.encrypted == input.encrypted && verified.salt == salt &&
                (verifier == null || constantTimeEqual(verifier, verified.verifier.orEmpty()))) { "Incorrect passphrase or encryption setting" }
            val identity = withContext(storageDispatcher) { store.syncIdentity() }
            val previous = config?.takeIf { it.remoteUrl == endpoint && it.deviceId == identity.device && it.databaseId == identity.database }
            val next = (previous ?: SyncConfig(endpoint, token, identity.device, databaseId = identity.database)).copy(authToken = token,
                e2eeSaltBase64 = salt, keyVerifier = verifier, derivedKeyBase64 = key?.let(syncBase64::encode))
            configStore.save(next)
            config = next
            bootstrapped = true
            initialized = true
            store.featureFlags.setEnabled(FeatureFlag.SYNC, true)
            publish(SyncStatus.READY)
            requestSync()
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            showFailure(failure, configuring = true)
            false
        } finally {
            key?.fill(0)
        }
    }

    suspend fun disconnect(): Boolean = gate.withLock {
        try {
            configStore.save(null)
            config = null
            bootstrapped = false
            initialized = true
            publish(SyncStatus.UNCONFIGURED)
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            publish(SyncStatus.ATTENTION, "Could not remove saved sync settings")
            false
        }
    }

    suspend fun pairingKey(): String? = gate.withLock {
        config?.let { PairingBundle(it.remoteUrl, it.authToken, it.e2eeEnabled, it.e2eeSaltBase64).encode() }
    }

    internal suspend fun syncOnce(): Boolean = gate.withLock {
        val current = config ?: return@withLock false
        if (!store.featureFlags.isEnabled(FeatureFlag.SYNC)) {
            publish(SyncStatus.PAUSED)
            return@withLock false
        }
        publish(SyncStatus.SYNCING)
        try {
            val identity = withContext(storageDispatcher) { store.syncIdentity() }
            var settings = if (identity.device == current.deviceId && identity.database == current.databaseId) current else current.copy(
                deviceId = identity.device, databaseId = identity.database,
                lastPushedHlc = "", lastPulledHlc = "", lastRemoteSequence = 0, lastSyncEpoch = null,
            )
            val remote = transport(settings.remoteUrl, settings.authToken)
            if (!bootstrapped) {
                remote.transaction(write = true) { AdditiveSchemaGuard.initialize(this) }
                bootstrapped = true
            }
            val cipher = settings.derivedKeyBase64?.let { SyncFieldCipher(crypto, syncBase64.decode(it)) }
            try {
                require(!settings.e2eeEnabled || cipher != null &&
                    constantTimeEqual(cipher.verifier(), settings.keyVerifier.orEmpty())) { "The saved encryption key is unavailable" }
                // A previous client may have advanced the shared cursor without reading this table.
                // Preferences are few and keyed, so read their current versions before sending edits.
                suspend fun HranaSession.readPreferences(): List<SyncRecord> = execute(listOf(
                    SyncStatement("SELECT t.* FROM financial_preferences t WHERE t.updated_hlc != ''", wantRows = true),
                )).single().rows.map { AdditiveSchemaGuard.decode(financialPreferenceTable, it) }

                var preferences = remote.transaction(write = false) {
                    validateMetadata(settings)
                    readPreferences()
                }
                if (preferences.none { it.id == app.financialgps.data.CYCLE_PREFERENCE }) {
                    val legacy = withContext(storageDispatcher) { store.legacyCycleBootstrap(identity) }
                    if (legacy != null) preferences = remote.transaction(write = true) {
                        validateMetadata(settings)
                        val outgoing = cipher?.transform(legacy, encrypt = true) ?: legacy
                        execute(listOf(AdditiveSchemaGuard.upsert(outgoing, initializeOnly = true)))
                        readPreferences()
                    }
                }
                withContext(storageDispatcher) {
                    store.mergePreferenceChanges(preferences.map { cipher?.transform(it, encrypt = false) ?: it }, identity)
                }

                val push = withContext(storageDispatcher) { store.syncChanges(settings.lastPushedHlc, identity) }
                val outgoing = push.map { cipher?.transform(it, encrypt = true) ?: it }
                if (outgoing.isNotEmpty()) {
                    remote.transaction(write = true) {
                        validateMetadata(settings)
                        execute(outgoing.map(AdditiveSchemaGuard::upsert))
                    }
                    settings = settings.copy(lastPushedHlc = push.maxOf(SyncRecord::hlc))
                    configStore.save(settings)
                    config = settings
                }
                val (sequence, received) = remote.transaction(write = false) {
                    validateMetadata(settings)
                    val maximum = execute(listOf(SyncStatement("SELECT coalesce(max(seq), 0) AS seq FROM _sync_changes",
                        wantRows = true))).single().rows.single().long("seq") ?: 0L
                    val cursor = settings.lastRemoteSequence.takeIf { it <= maximum } ?: 0L
                    // A device can commit a lower HLC after a newer one. The server sequence catches those late arrivals.
                    val rows = execute(syncTables.map { table ->
                        val name = table.remote
                        SyncStatement("""SELECT t.* FROM $name t JOIN _sync_changes c ON c.record_id = t.id
                            WHERE c.table_name = '$name' AND c.seq > ? AND t.updated_hlc != '' ORDER BY t.updated_hlc""",
                            listOf(SqlValue.Integer(cursor)), wantRows = true)
                    })
                    maximum to syncTables.zip(rows).flatMap { (table, result) ->
                        result.rows.map { AdditiveSchemaGuard.decode(table, it) }
                    }
                }
                val incoming = received.map { cipher?.transform(it, encrypt = false) ?: it }
                withContext(storageDispatcher) {
                    store.mergeSyncChanges(incoming, identity)
                }
                settings = settings.copy(lastRemoteSequence = sequence,
                    lastPulledHlc = maxOf(settings.lastPulledHlc, incoming.maxOfOrNull(SyncRecord::hlc).orEmpty()),
                    lastSyncEpoch = clock.now().toEpochMilliseconds())
                configStore.save(settings)
                config = settings
                publish(SyncStatus.SYNCED)
            } finally {
                cipher?.clear()
            }
            false
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            showFailure(failure)
        }
    }

    private fun publish(status: SyncStatus, problem: String? = null) {
        val saved = config
        mutableState.value = SyncUiState(
            if (saved == null && status == SyncStatus.READY) SyncStatus.UNCONFIGURED else status,
            saved?.remoteUrl?.removePrefix("https://")?.substringBefore('/'),
            saved?.e2eeEnabled == true, saved?.lastSyncEpoch, problem,
        )
    }

    private fun showFailure(error: Exception, configuring: Boolean = false): Boolean {
        val isOffline = when (error) {
            is HranaHttpError -> error.status == 429 || error.status >= 500
            is HranaSqlError -> error.code == "SQLITE_BUSY" || error.code == "SQLITE_LOCKED"
            is HranaProtocolError, is IllegalArgumentException, is IllegalStateException -> false
            else -> true
        }
        val message = when {
            error is HranaHttpError && error.status in listOf(401, 403) -> "Check your Turso URL and auth token"
            isOffline -> if (configuring) "Could not reach Turso. Try again when online" else null
            configuring && error is IllegalArgumentException -> error.message?.takeIf { it in knownSetupMessages } ?: "Check your connection details"
            else -> "Check your sync connection"
        }
        publish(if (isOffline) SyncStatus.OFFLINE else SyncStatus.ATTENTION, message)
        return isOffline
    }

    private data class RemoteMetadata(val encrypted: Boolean, val salt: String?, val verifier: String?)

    private suspend fun HranaSession.readMetadata(): RemoteMetadata? =
        execute(listOf(SyncStatement("SELECT e2ee, salt, verifier FROM _sync_meta WHERE id = 1", wantRows = true)))
            .single().rows.singleOrNull()?.let { RemoteMetadata(it.long("e2ee") == 1L, it.text("salt"), it.text("verifier")) }

    private suspend fun HranaSession.validateMetadata(settings: SyncConfig) {
        val actual = readMetadata()
        require(actual?.encrypted == settings.e2eeEnabled && actual.salt == settings.e2eeSaltBase64 &&
            actual.verifier == settings.keyVerifier) { "Sync encryption settings have changed" }
    }

    private fun String?.sqlText(): SqlValue = this?.let(SqlValue::Text) ?: SqlValue.Null

    private val knownSetupMessages = setOf(
        "Enter a Turso HTTPS or libsql URL", "Enter a Turso database URL", "Enter a valid auth token",
        "This database uses a different encryption setting", "Set up sync on the first device before pairing",
        "This connection key is no longer current", "Enter your sync passphrase", "Incorrect passphrase or encryption setting",
    )
}
