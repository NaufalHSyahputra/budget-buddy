package app.financialgps.ui.files

import androidx.compose.runtime.Composable
import app.financialgps.data.SQLitePortabilityService

internal sealed interface BackupSelection {
    data object Cancelled : BackupSelection
    data object Unavailable : BackupSelection
    interface File : BackupSelection {
        val name: String?
        fun restoreInto(service: SQLitePortabilityService, markOnboardingCompleted: Boolean)
    }
}

internal class UnsupportedBackupFile : IllegalArgumentException()

internal fun checkBackupExtension(filename: String?) {
    val extension = filename?.substringAfterLast('.', "")?.lowercase()
    if (extension != "db" && extension != "sqlite") throw UnsupportedBackupFile()
}

@Composable
internal expect fun rememberBackupPicker(onSelection: (BackupSelection) -> Unit): () -> Unit
