package app.financialgps.ui.files

import androidx.compose.runtime.Composable

internal enum class ExportFormat(val mimeType: String) {
    SQLITE("application/vnd.sqlite3"), CSV("text/csv"),
}

internal data class FileExport(
    val name: String,
    val format: ExportFormat,
    val writeTo: (String) -> Unit,
)

internal enum class ExportResult { SAVED, CANCELLED, FAILED }

@Composable
internal expect fun rememberFileExporter(onResult: (ExportResult) -> Unit): (FileExport) -> Unit
