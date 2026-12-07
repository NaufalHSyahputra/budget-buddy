package app.financialgps.quickactions

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import app.financialgps.receipts.RECEIPT_MAX_BYTES
import app.financialgps.receipts.RECEIPT_MAX_DIMENSION
import app.financialgps.receipts.OcrTextLine
import app.financialgps.receipts.ReceiptOcrEngine
import app.financialgps.receipts.ReceiptPlatform
import app.financialgps.receipts.normalizedOcrLine
import app.financialgps.receipts.receiptDimensions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okio.buffer
import okio.source

internal suspend fun readReceiptUri(resolver: ContentResolver, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    checkNotNull(resolver.openInputStream(uri)).source().buffer().use { stream ->
        require(!stream.request(RECEIPT_MAX_BYTES.toLong() + 1)) { "Receipt image is too large" }
        stream.readByteArray()
    }
}

@Composable
internal actual fun rememberReceiptPlatform(inbox: AppLaunchInbox): ReceiptPlatform {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            try {
                inbox.receipt(readReceiptUri(context.contentResolver, uri))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                inbox.unavailable()
            }
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = cameraPath?.let(::File)
        cameraPath = null
        if (file != null) {
            if (!ok) file.delete()
            else scope.launch {
                try {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.receipts", file)
                    inbox.receipt(readReceiptUri(context.contentResolver, uri))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    inbox.unavailable()
                } finally {
                    file.delete()
                }
            }
        }
    }
    return remember {
        object : ReceiptPlatform {
            override val engine = AndroidReceiptOcrEngine()
            override val hasCamera = true

            override fun pickReceipt() {
                runCatching { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    .onFailure { inbox.unavailable() }
            }

            override fun captureReceipt() {
                try {
                    val folder = File(context.cacheDir, "receipt-camera").apply { mkdirs() }
                    val expiration = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
                    folder.listFiles()?.filter { it.lastModified() < expiration }?.forEach(File::delete)
                    val file = File.createTempFile("capture-", ".jpg", folder)
                    cameraPath = file.absolutePath
                    camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.receipts", file))
                } catch (_: Exception) {
                    cameraPath?.let { File(it).delete() }
                    cameraPath = null
                    inbox.unavailable()
                }
            }

            override suspend fun prepareImage(bytes: ByteArray): ByteArray = withContext(Dispatchers.Default) {
                val bitmap = decodeReceiptBitmap(bytes)
                try {
                    ByteArrayOutputStream().use { output ->
                        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
                        output.toByteArray()
                    }
                } finally {
                    bitmap.recycle()
                }
            }
        }
    }
}

internal class AndroidReceiptOcrEngine : ReceiptOcrEngine {
    override suspend fun recognizeText(imageBytes: ByteArray): Result<List<OcrTextLine>> = try {
        val bitmap = withContext(Dispatchers.Default) { decodeReceiptBitmap(imageBytes) }
        val width = bitmap.width
        val height = bitmap.height
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val result = try {
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
        } catch (failure: Exception) {
            bitmap.recycle()
            recognizer.close()
            throw failure
        }
        result.addOnCompleteListener {
            bitmap.recycle()
            recognizer.close()
        }
        Result.success(result.await().textBlocks.flatMap { block ->
            block.lines.mapNotNull { line ->
                line.boundingBox?.let { bounds ->
                    normalizedOcrLine(line.text, bounds.left, bounds.top, bounds.right, bounds.bottom, width, height, line.confidence)
                }
            }
        })
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }
}

private fun decodeReceiptBitmap(bytes: ByteArray): Bitmap {
    require(bytes.size in 1..RECEIPT_MAX_BYTES)
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    require(options.outWidth > 0 && options.outHeight > 0) { "Unrecognized receipt image" }
    val longest = maxOf(options.outWidth, options.outHeight)
    options.inJustDecodeBounds = false
    while (longest.toLong() / (options.inSampleSize.coerceAtLeast(1) * 2L) >= RECEIPT_MAX_DIMENSION) {
        options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
    }
    options.inPreferredConfig = Bitmap.Config.ARGB_8888
    var bitmap = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options))
    val (width, height) = receiptDimensions(bitmap.width, bitmap.height)
    if (bitmap.width != width || bitmap.height != height) {
        val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
        if (scaled !== bitmap) bitmap.recycle()
        bitmap = scaled
    }
    val orientation = bytes.inputStream().use { input ->
        runCatching { ExifInterface(input) }.getOrNull()
    } ?: return bitmap
    if (orientation.rotationDegrees == 0 && !orientation.isFlipped) return bitmap
    val matrix = Matrix().apply {
        if (orientation.isFlipped) postScale(-1f, 1f)
        postRotate(orientation.rotationDegrees.toFloat())
    }
    val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    if (rotated !== bitmap) bitmap.recycle()
    return rotated
}
