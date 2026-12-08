package app.financialgps.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf

internal class WorkspaceModals {
    private val dismissals = mutableListOf<() -> Unit>()
    val isOpen: Boolean get() = dismissals.isNotEmpty()

    fun register(dismiss: () -> Unit): () -> Unit {
        dismissals.add(dismiss)
        return { dismissals.remove(dismiss) }
    }

    fun dismissTop(): Boolean {
        val dismiss = dismissals.lastOrNull() ?: return false
        dismiss()
        return true
    }
}

internal val LocalWorkspaceModals = staticCompositionLocalOf<WorkspaceModals?> { null }

@Composable
internal fun RegisterWorkspaceModal(onDismiss: () -> Unit) {
    val modals = LocalWorkspaceModals.current ?: return
    val currentDismiss by rememberUpdatedState(onDismiss)
    DisposableEffect(modals) {
        val remove = modals.register { currentDismiss() }
        onDispose { remove() }
    }
}
