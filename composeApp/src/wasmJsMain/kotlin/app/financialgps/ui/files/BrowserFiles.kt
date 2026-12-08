package app.financialgps.ui.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import app.financialgps.data.SQLitePortabilityService
import app.financialgps.data.databaseFileSystem
import kotlin.io.encoding.Base64
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import okio.Path.Companion.toPath

@Composable
internal actual fun rememberBackupPicker(onSelection: (BackupSelection) -> Unit): () -> Unit {
    val result by rememberUpdatedState(onSelection)
    return { pickFile({ name, data -> result(BrowserBackup(name, data)) },
        { result(BackupSelection.Cancelled) }, { result(BackupSelection.Unavailable) }) }
}

@OptIn(ExperimentalUuidApi::class)
private class BrowserBackup(override val name: String, private val data: String) : BackupSelection.File {
    override fun restoreInto(service: SQLitePortabilityService, markOnboardingCompleted: Boolean) {
        checkBackupExtension(name)
        val path = "/backup-${Uuid.random()}.db".toPath()
        try {
            databaseFileSystem.write(path) { write(Base64.decode(data)) }
            service.validateAndRestoreDatabaseFile(path.toString(), markOnboardingCompleted)
        } finally {
            databaseFileSystem.delete(path)
        }
    }
}

@OptIn(ExperimentalUuidApi::class)
@Composable
internal actual fun rememberFileExporter(onResult: (ExportResult) -> Unit): (FileExport) -> Unit {
    val result by rememberUpdatedState(onResult)
    return { request ->
        val path = "/export-${Uuid.random()}".toPath()
        val saved = runCatching {
            request.writeTo(path.toString())
            downloadFile(request.name, request.format.mimeType, databaseFileSystem.read(path) { Base64.encode(readByteArray()) })
        }.isSuccess
        databaseFileSystem.delete(path)
        result(if (saved) ExportResult.SAVED else ExportResult.FAILED)
    }
}

@JsFun("(selected, cancelled, failed) => globalThis.fgps.pickFile(selected, cancelled, failed)")
private external fun pickFile(selected: (String, String) -> Unit, cancelled: () -> Unit, failed: () -> Unit)

@JsFun("(name, mime, bytes) => globalThis.fgps.download(name, mime, bytes)")
private external fun downloadFile(name: String, mime: String, bytes: String)
