package app.financialgps.ui.files

import android.content.ActivityNotFoundException
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal actual fun rememberFileExporter(onResult: (ExportResult) -> Unit): (FileExport) -> Unit {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val result by rememberUpdatedState(onResult)
    var pending by remember { mutableStateOf<FileExport?>(null) }

    fun save(uri: Uri?) {
        val export = pending ?: return
        pending = null
        if (uri == null) {
            result(ExportResult.CANCELLED)
            return
        }
        scope.launch {
            val status = try {
                withContext(Dispatchers.IO) {
                    val staged = File.createTempFile("budgetbuddy-export-", ".tmp", context.cacheDir)
                    try {
                        export.writeTo(staged.absolutePath)
                        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { output ->
                            staged.inputStream().use { it.copyTo(output) }
                        }
                    } finally {
                        staged.delete()
                    }
                }
                ExportResult.SAVED
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ExportResult.FAILED
            }
            result(status)
        }
    }

    // DocumentsUI appends its preferred extension when the requested MIME type
    // disagrees with the name. Resolve .db using the platform's own mapping.
    val databaseMime = MimeTypeMap.getSingleton().getMimeTypeFromExtension("db") ?: "application/octet-stream"
    val database = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(databaseMime), ::save)
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.CSV.mimeType), ::save)
    return { request ->
        pending = request
        try {
            when (request.format) {
                ExportFormat.SQLITE -> database.launch(request.name)
                ExportFormat.CSV -> csv.launch(request.name)
            }
        } catch (_: ActivityNotFoundException) {
            pending = null
            result(ExportResult.FAILED)
        }
    }
}
