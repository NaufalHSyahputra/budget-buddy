package app.financialgps.receipts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged

internal class ReceiptTextInputFocus {
    private val focused = mutableSetOf<Any>()
    val hasFocus: Boolean get() = focused.isNotEmpty()

    fun update(field: Any, hasFocus: Boolean) {
        if (hasFocus) focused.add(field) else focused.remove(field)
    }
}

internal val LocalReceiptTextInputFocus = staticCompositionLocalOf<ReceiptTextInputFocus?> { null }

@Composable
internal fun Modifier.trackReceiptTextInput(): Modifier {
    val tracker = LocalReceiptTextInputFocus.current ?: return this
    val field = remember { Any() }
    DisposableEffect(tracker, field) {
        onDispose { tracker.update(field, false) }
    }
    return onFocusChanged { tracker.update(field, it.hasFocus) }
}
