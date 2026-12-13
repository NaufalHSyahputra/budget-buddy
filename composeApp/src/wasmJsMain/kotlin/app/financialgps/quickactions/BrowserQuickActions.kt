package app.financialgps.quickactions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import app.financialgps.receipts.OcrTextLine
import app.financialgps.receipts.RECEIPT_MAX_BYTES
import app.financialgps.receipts.RECEIPT_MAX_DIMENSION
import app.financialgps.receipts.ReceiptOcrEngine
import app.financialgps.receipts.ReceiptPlatform
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.io.encoding.Base64
import kotlin.js.JsAny

@Composable
internal actual fun rememberReceiptPlatform(inbox: AppLaunchInbox): ReceiptPlatform {
    fun onImage(data: String) {
        runCatching { Base64.decode(data) }.onSuccess(inbox::receipt).onFailure { inbox.unavailable() }
    }
    DisposableEffect(inbox) {
        val listeners = listenForQuickActions(RECEIPT_MAX_BYTES, ::onImage, inbox::unavailable) { name, data ->
            runCatching { Base64.decode(data) }.onSuccess { inbox.document(name, it) }
                .onFailure { inbox.unavailable() }
        }
        onDispose { cancelBrowserReceiptOperation(listeners) }
    }
    return remember(inbox) {
        object : ReceiptPlatform {
            override val engine: ReceiptOcrEngine = WebReceiptOcrEngine()
            override fun pickReceipt() {
                openReceiptFile(RECEIPT_MAX_BYTES, ::onImage, inbox::unavailable)
            }

            override suspend fun prepareImage(bytes: ByteArray): ByteArray = suspendCancellableCoroutine { continuation ->
                val task = resizeBrowserReceipt(Base64.encode(bytes), RECEIPT_MAX_DIMENSION, { base64 ->
                    if (continuation.isActive) continuation.resumeWith(runCatching { Base64.decode(base64) })
                }, { error ->
                    if (continuation.isActive) continuation.resumeWithException(IllegalArgumentException(error))
                })
                continuation.invokeOnCancellation { cancelBrowserReceiptOperation(task) }
            }
        }
    }
}

@Composable
internal actual fun rememberShortcutSyncService(): ShortcutSyncService = remember {
    object : ShortcutSyncService {
        override suspend fun pushSnapshot(snapshot: WidgetSnapshot) {
            val metadata = startShortcutMetadata(snapshot.themeMode.key, snapshot.privacyMaskEnabled)
            for (item in snapshot.pinnedTemplates) {
                appendShortcutMetadata(metadata, item.id, item.name, item.type.name, item.iconKey, item.colorHex,
                    item.amountLabel(snapshot.privacyMaskEnabled))
            }
            commitShortcutMetadata(metadata)
        }
    }
}

private class WebReceiptOcrEngine : ReceiptOcrEngine {
    override suspend fun recognizeText(imageBytes: ByteArray): Result<List<OcrTextLine>> = suspendCancellableCoroutine { continuation ->
        val lines = mutableListOf<OcrTextLine>()
        val task = recognizeBrowserReceipt(Base64.encode(imageBytes), RECEIPT_MAX_DIMENSION,
            { text, left, top, right, bottom, confidence ->
                if (continuation.isActive) lines.add(OcrTextLine(
                    text, left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(),
                    confidence.takeIf { it >= 0 }?.toFloat(),
                ))
            },
            { if (continuation.isActive) continuation.resume(Result.success(lines)) },
            { error -> if (continuation.isActive) continuation.resume(Result.failure(IllegalStateException(error))) },
        )
        continuation.invokeOnCancellation { cancelBrowserReceiptOperation(task) }
    }
}

@JsFun("() => window.location.search")
internal external fun launchQuery(): String

@JsFun("() => globalThis.fgpsReceipts.clearRoute()")
internal external fun clearLaunchQuery()

@JsFun("(limit, image, failed, document) => globalThis.fgpsReceipts.listen(limit, image, failed, document)")
private external fun listenForQuickActions(
    limit: Int, image: (String) -> Unit, failed: () -> Unit, document: (String, String) -> Unit,
): JsAny

@JsFun("(limit, image, failed) => globalThis.fgpsReceipts.pick(limit, image, failed)")
private external fun openReceiptFile(limit: Int, image: (String) -> Unit, failed: () -> Unit)

@JsFun("(base64, max, result, failed) => globalThis.fgpsReceipts.resize(base64, max, result, failed)")
private external fun resizeBrowserReceipt(base64: String, max: Int, result: (String) -> Unit, failed: (String) -> Unit): JsAny

@JsFun("(base64, max, line, complete, failed) => globalThis.fgpsReceipts.recognize(base64, max, line, complete, failed)")
private external fun recognizeBrowserReceipt(
    base64: String, max: Int, line: (String, Double, Double, Double, Double, Double) -> Unit,
    complete: () -> Unit, failed: (String) -> Unit,
): JsAny

@JsFun("(cancel) => cancel()")
private external fun cancelBrowserReceiptOperation(cancel: JsAny)

@JsFun("(theme, masked) => ({ themeMode: theme, privacyMaskEnabled: masked, pinnedTemplates: [] })")
private external fun startShortcutMetadata(theme: String, masked: Boolean): JsAny

@JsFun("(meta, id, name, type, icon, color, amount) => { meta.pinnedTemplates.push({ id, name, type, icon, color, amount }); }")
private external fun appendShortcutMetadata(meta: JsAny, id: String, name: String, type: String, icon: String, color: String, amount: String)

@JsFun("(meta) => globalThis.fgpsReceipts.syncShortcuts(meta)")
private external fun commitShortcutMetadata(meta: JsAny)
