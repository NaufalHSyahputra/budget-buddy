package app.financialgps.ui.files

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import app.financialgps.data.SQLitePortabilityService
import java.io.File

@Composable
internal actual fun rememberBackupPicker(onSelection: (BackupSelection) -> Unit): () -> Unit {
    val context = LocalContext.current.applicationContext
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        onSelection(if (uri == null) BackupSelection.Cancelled else AndroidBackupFile(context, uri))
    }
    return {
        try {
            // A number of document providers report SQLite files as generic binary data.
            launcher.launch(arrayOf("application/vnd.sqlite3", "application/x-sqlite3", "application/x-sqlite", "application/octet-stream"))
        } catch (_: ActivityNotFoundException) {
            onSelection(BackupSelection.Unavailable)
        }
    }
}

private class AndroidBackupFile(private val context: Context, private val uri: Uri) : BackupSelection.File {
    override val name: String?
        get() = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment

    override fun restoreInto(service: SQLitePortabilityService, markOnboardingCompleted: Boolean) {
        val resolver = context.contentResolver
        checkBackupExtension(name)
        val copy = File.createTempFile("sqlite-restore-", ".db", context.cacheDir)
        try {
            checkNotNull(resolver.openInputStream(uri)).use { input ->
                copy.outputStream().use { output -> input.copyTo(output) }
            }
            service.validateAndRestoreDatabaseFile(copy.absolutePath, markOnboardingCompleted = markOnboardingCompleted)
        } finally {
            copy.delete()
        }
    }
}
