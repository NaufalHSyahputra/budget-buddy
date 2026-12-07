package app.financialgps.ui.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.uikit.LocalUIViewController
import app.financialgps.data.SQLitePortabilityService
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTType
import platform.darwin.NSObject

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun rememberBackupPicker(onSelection: (BackupSelection) -> Unit): () -> Unit {
    val presenter = LocalUIViewController.current
    val selection = rememberUpdatedState(onSelection)
    val delegate = remember {
        object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                val file = didPickDocumentsAtURLs.singleOrNull() as? NSURL
                selection.value(if (file == null) BackupSelection.Unavailable else AppleBackupFile(file))
            }

            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                selection.value(BackupSelection.Cancelled)
            }
        }
    }
    return {
        val types = listOfNotNull(UTType.typeWithFilenameExtension("db"), UTType.typeWithFilenameExtension("sqlite"))
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
        picker.delegate = delegate
        picker.allowsMultipleSelection = false
        presenter.presentViewController(picker, animated = true, completion = null)
    }
}

@OptIn(ExperimentalForeignApi::class)
private class AppleBackupFile(private val url: NSURL) : BackupSelection.File {
    override val name: String? get() = url.lastPathComponent

    override fun restoreInto(service: SQLitePortabilityService, markOnboardingCompleted: Boolean) {
        checkBackupExtension(name)
        val scoped = url.startAccessingSecurityScopedResource()
        try {
            service.validateAndRestoreDatabaseFile(checkNotNull(url.path), markOnboardingCompleted = markOnboardingCompleted)
        } finally {
            if (scoped) url.stopAccessingSecurityScopedResource()
        }
    }
}
