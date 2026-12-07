package app.financialgps.ui.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import app.financialgps.data.SQLitePortabilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.KeyboardFocusManager
import java.io.File
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import javax.swing.filechooser.FileNameExtensionFilter

@Composable
internal actual fun rememberBackupPicker(onSelection: (BackupSelection) -> Unit): () -> Unit {
    val selection by rememberUpdatedState(onSelection)
    return {
        val chooser = JFileChooser().apply {
            dialogTitle = "Restore from backup"
            fileFilter = FileNameExtensionFilter("BudgetBuddy backups", "db", "sqlite")
            isAcceptAllFileFilterUsed = false
        }
        runCatching { chooser.showOpenDialog(KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow) }
            .onSuccess {
                selection(if (it == JFileChooser.APPROVE_OPTION) DesktopBackup(chooser.selectedFile) else BackupSelection.Cancelled)
            }
            .onFailure { selection(BackupSelection.Unavailable) }
    }
}

private class DesktopBackup(private val file: File) : BackupSelection.File {
    override val name: String get() = file.name

    override fun restoreInto(service: SQLitePortabilityService, markOnboardingCompleted: Boolean) {
        checkBackupExtension(name)
        service.validateAndRestoreDatabaseFile(file.absolutePath, markOnboardingCompleted)
    }
}

@Composable
internal actual fun rememberFileExporter(onResult: (ExportResult) -> Unit): (FileExport) -> Unit {
    val result by rememberUpdatedState(onResult)
    val scope = rememberCoroutineScope()
    return { request ->
        scope.launch {
            val window = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
            val extension = request.name.substringAfterLast('.')
            val chooser = JFileChooser().apply {
                dialogTitle = "Save BudgetBuddy Export"
                selectedFile = File(request.name)
                fileFilter = FileNameExtensionFilter(extension.uppercase(), extension)
                isAcceptAllFileFilterUsed = false
            }
            val status = runCatching { chooser.showSaveDialog(window) }.getOrNull()
            when (status) {
                null, JFileChooser.ERROR_OPTION -> result(ExportResult.FAILED)
                JFileChooser.APPROVE_OPTION -> {
                    val file = chooser.selectedFile.let {
                        if (it.extension.equals(extension, ignoreCase = true)) it else File(it.parentFile, "${it.name}.$extension")
                    }
                    val overwrite = !file.exists() || JOptionPane.showConfirmDialog(
                        window, "Replace ${file.name}?", "Confirm Export", JOptionPane.YES_NO_OPTION,
                    ) == JOptionPane.YES_OPTION
                    if (!overwrite) result(ExportResult.CANCELLED)
                    else {
                        val saved = withContext(Dispatchers.IO) {
                            runCatching { request.writeTo(file.absolutePath) }.isSuccess
                        }
                        result(if (saved) ExportResult.SAVED else ExportResult.FAILED)
                    }
                }
                else -> result(ExportResult.CANCELLED)
            }
        }
    }
}
