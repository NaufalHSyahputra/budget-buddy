package app.financialgps.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.dialog
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.financialgps.ui.navigation.AppWindowSizeClass
import app.financialgps.ui.navigation.LocalAppWindowSizeClass
import app.financialgps.ui.navigation.LocalModalShortcutHandler
import app.financialgps.ui.navigation.RegisterWorkspaceModal
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors

internal val LocalCenteredDialog = staticCompositionLocalOf { false }

@Composable
internal fun AdaptiveSheetOrDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    paneLabel: String,
    bottomPadding: Dp = AppSpacing.xxl,
    fullscreenOverlay: (@Composable () -> Unit)? = null,
    centeredWidth: Dp? = null,
    fillDialogHeight: Boolean = false,
    onPreviewKey: (KeyEvent) -> Boolean = { false },
    autofocusContent: Boolean = false,
    registerModal: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val size = LocalAppWindowSizeClass.current
    if (!size.isWide && centeredWidth == null) {
        AppBottomSheet(visible, onDismissRequest, paneLabel = paneLabel, bottomPadding = bottomPadding,
            fullscreenOverlay = fullscreenOverlay, content = content)
        return
    }
    if (!visible) return
    if (registerModal) RegisterWorkspaceModal(onDismissRequest)
    val colors = LocalAppColors.current
    val shortcuts = LocalModalShortcutHandler.current
    val fallbackFocus = remember { FocusRequester() }
    AppSheetDialog(onDismissRequest) {
        BoxWithConstraints(
            Modifier.fillMaxSize().safeDrawingPadding().imePadding()
                .onPreviewKeyEvent { onPreviewKey(it) || shortcuts(it) }
                .focusRequester(fallbackFocus).focusable(),
            contentAlignment = Alignment.Center,
        ) {
            val height = (maxHeight - 32.dp).coerceAtLeast(0.dp).coerceAtMost(800.dp)
            Box(
                Modifier.fillMaxSize().background(colors.scrim)
                    .clickable(indication = null, interactionSource = null, enabled = fullscreenOverlay == null,
                        onClickLabel = "Dismiss dialog", onClick = onDismissRequest),
            )
            Surface(
                modifier = Modifier.padding(horizontal = 16.dp)
                    .widthIn(max = centeredWidth ?: if (size == AppWindowSizeClass.Medium) 520.dp else 600.dp)
                    .fillMaxWidth().heightIn(min = if (fillDialogHeight) height else 0.dp, max = height)
                    .semantics {
                        if (fullscreenOverlay != null) hideFromAccessibility()
                        dialog()
                        paneTitle = paneLabel
                        dismiss {
                            onDismissRequest()
                            true
                        }
                    },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.outlineVariant),
                color = colors.surfaceContainer,
                contentColor = colors.onSurface,
                shadowElevation = 8.dp,
            ) {
                CompositionLocalProvider(LocalCenteredDialog provides true) {
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottomPadding),
                        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
                }
            }
            fullscreenOverlay?.invoke()
        }
        if (!autofocusContent) LaunchedEffect(Unit) { fallbackFocus.requestFocus() }
    }
}
