package app.financialgps.sync

import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.io.encoding.Base64
import kotlin.js.JsAny

internal fun browserSyncPlatform() = SyncPlatform(
    BrowserSyncSecrets, BrowserSyncCrypto,
    http = { HttpClient(Js) {
        followRedirects = false
        install(HttpTimeout) { requestTimeoutMillis = 20_000 }
    } },
    copy = { browserOperation("copy", it) },
    paste = { browserOperation("paste") },
    foreground = callbackFlow {
        val listener = listenForSync { trySend(Unit) }
        awaitClose { stopSyncListener(listener) }
    },
)

internal object BrowserSyncCrypto : SyncCryptoProvider {
    override suspend fun randomBytes(count: Int): ByteArray =
        Base64.decode(checkNotNull(browserOperation("random", count.toString())))

    override suspend fun derive(passphrase: String, salt: ByteArray): ByteArray =
        Base64.decode(checkNotNull(browserOperation("derive", passphrase, Base64.encode(salt))))

    override suspend fun sha256(bytes: ByteArray): ByteArray =
        Base64.decode(checkNotNull(browserOperation("hash", Base64.encode(bytes))))

    override suspend fun encrypt(key: ByteArray, iv: ByteArray, plaintext: ByteArray) = crypt("seal", key, iv, plaintext)
    override suspend fun decrypt(key: ByteArray, iv: ByteArray, ciphertext: ByteArray) = crypt("open", key, iv, ciphertext)

    private suspend fun crypt(operation: String, key: ByteArray, iv: ByteArray, content: ByteArray) = Base64.decode(
        checkNotNull(browserOperation(operation, Base64.encode(key), Base64.encode(iv), Base64.encode(content))),
    )
}

internal object BrowserSyncSecrets : SyncSecretStorage {
    override suspend fun load(): String? = browserOperation("load")
    override suspend fun save(value: String?) { browserOperation("save", value) }
}

internal object BrowserAutomationSecrets : SyncSecretStorage {
    override suspend fun load(): String? = browserOperation("loadAutomation")
    override suspend fun save(value: String?) { browserOperation("saveAutomation", value) }
}

private suspend fun browserOperation(operation: String, a: String? = null, b: String? = null, c: String? = null): String? =
    suspendCancellableCoroutine { continuation ->
        secureOperation(operation, a, b, c, {
            if (continuation.isActive) continuation.resume(it)
        }, {
            if (continuation.isActive) continuation.resumeWithException(IllegalStateException("Browser secure storage operation failed"))
        })
    }

@JsFun("(operation, a, b, c, done, failed) => globalThis.budgetBuddySecureSync(operation, a, b, c, done, failed)")
private external fun secureOperation(operation: String, a: String?, b: String?, c: String?, done: (String?) -> Unit, failed: () -> Unit)

@JsFun("""
    (notify) => {
        const control = new AbortController();
        const options = { signal: control.signal };
        document.addEventListener("visibilitychange", () => { if (!document.hidden) notify(); }, options);
        window.addEventListener("online", notify, options);
        return control;
    }
""")
private external fun listenForSync(notify: () -> Unit): JsAny

@JsFun("(controller) => controller.abort()")
private external fun stopSyncListener(controller: JsAny)
