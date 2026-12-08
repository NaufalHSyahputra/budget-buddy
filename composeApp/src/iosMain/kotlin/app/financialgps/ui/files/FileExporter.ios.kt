package app.financialgps.ui.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.uikit.LocalUIViewController
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.darwin.NSObject
import kotlin.coroutines.resume

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun rememberFileExporter(onResult: (ExportResult) -> Unit): (FileExport) -> Unit {
    val presenter = LocalUIViewController.current
    val scope = rememberCoroutineScope()
    val result by rememberUpdatedState(onResult)
    val delegate = remember { ExportPickerDelegate() }
    return { request ->
        scope.launch {
            val directory = NSTemporaryDirectory().toPath() / "financial-gps-${NSUUID().UUIDString}"
            val file = directory / request.name
            val status = try {
                withContext(Dispatchers.IO) {
                    FileSystem.SYSTEM.createDirectory(directory)
                    request.writeTo(file.toString())
                }
                suspendCancellableCoroutine { continuation ->
                    delegate.continuation = continuation
                    val picker = UIDocumentPickerViewController(
                        forExportingURLs = listOf(NSURL.fileURLWithPath(file.toString())), asCopy = true,
                    )
                    picker.delegate = delegate
                    presenter.presentViewController(picker, animated = true, completion = null)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ExportResult.FAILED
            } finally {
                delegate.continuation = null
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { FileSystem.SYSTEM.deleteRecursively(directory, mustExist = false) }
                }
            }
            result(status)
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private class ExportPickerDelegate : NSObject(), UIDocumentPickerDelegateProtocol {
    var continuation: CancellableContinuation<ExportResult>? = null

    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        finish(if (didPickDocumentsAtURLs.isEmpty()) ExportResult.FAILED else ExportResult.SAVED)
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = finish(ExportResult.CANCELLED)

    private fun finish(result: ExportResult) {
        val pending = continuation
        continuation = null
        if (pending?.isActive == true) pending.resume(result)
    }
}
