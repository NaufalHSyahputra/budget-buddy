package app.financialgps.sync

import androidx.compose.runtime.staticCompositionLocalOf
import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

internal class SyncPlatform(
    val secrets: SyncSecretStorage,
    val crypto: SyncCryptoProvider,
    val http: () -> HttpClient,
    val foreground: Flow<Unit> = emptyFlow(),
    val incomingPairing: Flow<String> = emptyFlow(),
    val copy: (suspend (String) -> Unit)? = null,
    val paste: (suspend () -> String?)? = null,
    val scanQr: ((Boolean, (String?) -> Unit) -> Unit)? = null,
)

internal val LocalSyncPlatform = staticCompositionLocalOf<SyncPlatform?> { null }
internal val LocalSyncEngine = staticCompositionLocalOf<SyncEngine?> { null }
