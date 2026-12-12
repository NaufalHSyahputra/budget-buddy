package app.financialgps.sync

import app.financialgps.data.FinanceStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import java.awt.Window
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

internal fun desktopSyncPlatform(store: FinanceStore, window: Window, incoming: kotlinx.coroutines.flow.Flow<String>) = SyncPlatform(
    DesktopSyncSecrets(Path.of(store.path.parent.toString()).resolve("sync")),
    JvmSyncCrypto,
    incomingPairing = incoming,
    http = { HttpClient(CIO) {
        followRedirects = false
        install(HttpTimeout) { requestTimeoutMillis = 20_000 }
    } },
    foreground = callbackFlow {
        val listener = object : WindowFocusListener {
            override fun windowGainedFocus(event: WindowEvent) { trySend(Unit) }
            override fun windowLostFocus(event: WindowEvent) = Unit
        }
        window.addWindowFocusListener(listener)
        awaitClose { window.removeWindowFocusListener(listener) }
    },
)

internal class DesktopSyncSecrets(private val directory: Path) : SyncSecretStorage {
    private val keyFile = directory.resolve("key")
    private val config = directory.resolve("credentials")

    override suspend fun load(): String? = withContext(Dispatchers.IO) {
        if (!Files.exists(config)) return@withContext null
        val key = Files.readAllBytes(keyFile)
        try {
            val data = Files.readAllBytes(config)
            require(data.size >= 28)
            JvmSyncCrypto.decrypt(key, data.copyOfRange(0, 12), data.copyOfRange(12, data.size)).decodeToString()
        } finally {
            key.fill(0)
        }
    }

    override suspend fun save(value: String?) {
        withContext(Dispatchers.IO) {
            if (value == null) {
                Files.deleteIfExists(config)
                Files.deleteIfExists(keyFile)
                return@withContext
            }
            if (Files.notExists(directory)) {
                if (directory.fileSystem.supportedFileAttributeViews().contains("posix")) {
                    Files.createDirectories(directory, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
                } else Files.createDirectories(directory)
            }
            val key = if (Files.exists(keyFile)) Files.readAllBytes(keyFile) else JvmSyncCrypto.randomBytes(32).also {
                atomicWrite(keyFile, it)
            }
            try {
                val iv = JvmSyncCrypto.randomBytes(12)
                atomicWrite(config, iv + JvmSyncCrypto.encrypt(key, iv, value.encodeToByteArray()))
            } finally {
                key.fill(0)
            }
        }
    }

    private fun atomicWrite(path: Path, bytes: ByteArray) {
        val attrs = if (directory.fileSystem.supportedFileAttributeViews().contains("posix"))
            arrayOf(PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))) else emptyArray()
        val temporary = Files.createTempFile(directory, ".secret-", null, *attrs)
        try {
            Files.write(temporary, bytes)
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}
