package app.financialgps.sync

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Composable
internal fun rememberAndroidSyncPlatform(activity: ComponentActivity, pairing: Flow<String>): SyncPlatform {
    val scope = rememberCoroutineScope()
    var callback by remember { mutableStateOf<((String?) -> Unit)?>(null) }
    var capturePath by rememberSaveable { mutableStateOf<String?>(null) }
    fun decode(uri: Uri?, file: File? = null) {
        scope.launch {
            val result = try {
                if (uri == null) null else withContext(Dispatchers.IO) { readQr(activity, uri) }
            } finally {
                file?.delete()
            }
            callback?.invoke(result)
            callback = null
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { decode(it) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = capturePath?.let(::File)
        capturePath = null
        decode(file?.takeIf { success }?.let { Uri.fromFile(it) }, file)
    }
    return remember(activity, pairing) {
        val platform = SyncPlatform(
            AndroidSyncSecrets(activity.applicationContext),
            JvmSyncCrypto,
            http = { HttpClient(OkHttp) {
                followRedirects = false
                install(HttpTimeout) { requestTimeoutMillis = 20_000 }
                engine { config { followRedirects(false); followSslRedirects(false) } }
            } },
            foreground = callbackFlow {
                val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) trySend(Unit) }
                activity.lifecycle.addObserver(observer)
                awaitClose { activity.lifecycle.removeObserver(observer) }
            },
            incomingPairing = pairing,
            scanQr = { useCamera, result ->
                callback = result
                runCatching {
                    if (useCamera) {
                        val folder = File(activity.cacheDir, "receipt-camera").apply { mkdirs() }
                        val file = File.createTempFile("pairing-", ".jpg", folder)
                        capturePath = file.absolutePath
                        camera.launch(FileProvider.getUriForFile(activity, "${activity.packageName}.receipts", file))
                    } else gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }.onFailure {
                    capturePath?.let { File(it).delete() }
                    capturePath = null
                    callback = null
                    result(null)
                }
            },
        )
        platform
    }
}

private fun readQr(context: Context, uri: Uri): String? = runCatching {
    val resolver = context.contentResolver
    val dimensions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, dimensions) }
    val sample = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (maxOf(dimensions.outWidth, dimensions.outHeight) / inSampleSize > 2400) inSampleSize *= 2
    }
    val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, sample) }
        ?: return null
    try {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val reader = QRCodeReader()
        val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        runCatching { reader.decode(BinaryBitmap(HybridBinarizer(source))).text }.getOrElse {
            reader.decode(BinaryBitmap(HybridBinarizer(source.invert()))).text
        }
    } finally {
        bitmap.recycle()
    }
}.getOrNull()

internal class AndroidSyncSecrets(context: Context, namespace: String = "sync") : SyncSecretStorage {
    private val file = AtomicFile(File(context.noBackupFilesDir, "budgetbuddy-$namespace"))
    private val alias = "budgetbuddy.$namespace.credentials"

    override suspend fun load(): String? = withContext(Dispatchers.IO) {
        if (!file.baseFile.exists()) return@withContext null
        val data = file.readFully()
        require(data.size >= 28)
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, data, 0, 12))
            doFinal(data, 12, data.size - 12).decodeToString()
        }
    }

    override suspend fun save(value: String?) = withContext(Dispatchers.IO) {
        if (value == null) {
            file.delete()
            store().deleteEntry(alias)
        } else {
            val sealed = Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.ENCRYPT_MODE, key(create = true))
                iv + doFinal(value.encodeToByteArray())
            }
            val output = file.startWrite()
            try {
                output.write(sealed)
                file.finishWrite(output)
            } catch (failure: Throwable) {
                file.failWrite(output)
                throw failure
            }
        }
    }

    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(create: Boolean): SecretKey {
        (store().getKey(alias, null) as? SecretKey)?.let { return it }
        check(create) { "The sync key is unavailable" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
    }
}
