package app.financialgps.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.dialog
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.financialgps.ui.navigation.LocalModalShortcutHandler
import app.financialgps.ui.navigation.RegisterWorkspaceModal
import app.financialgps.ui.theme.AppMotion
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import kotlin.math.roundToInt

/**
 * Keep this call in composition and drive it with [visible] so the sheet can finish its exit.
 * The content slot controls scrolling and placement of any footer actions.
 */
@Composable
fun AppBottomSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    paneLabel: String = "Bottom sheet",
    bottomPadding: Dp = AppSpacing.xxl,
    fullscreenOverlay: (@Composable () -> Unit)? = null,
    inWindow: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = visible
    if (!visibility.currentState && !visibility.targetState && visibility.isIdle) return

    if (visible) RegisterWorkspaceModal(onDismissRequest)
    val colors = LocalAppColors.current
    val enter = tween<Float>(AppMotion.surfaceEnterMillis, easing = AppMotion.surfaceEnterEasing)
    val exit = tween<Float>(AppMotion.surfaceExitMillis, easing = AppMotion.surfaceExitEasing)
    val transition = rememberTransition(visibility, label = "Bottom sheet")
    val scrimAlpha by transition.animateFloat(
        transitionSpec = { if (targetState) enter else exit },
        label = "Scrim opacity",
    ) { if (it) 1f else 0f }
    val dragThreshold = with(LocalDensity.current) { 56.dp.toPx() }
    val flingThreshold = with(LocalDensity.current) { 600.dp.toPx() }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val restingOffset by animateFloatAsState(
        targetValue = dragOffset,
        animationSpec = if (dragging) snap() else tween(AppMotion.stateChangeMillis, easing = AppMotion.stateChangeEasing),
    )

    val shortcuts = LocalModalShortcutHandler.current
    val sheet: @Composable () -> Unit = {
        val windowKeys = Modifier.onPreviewKeyEvent { event ->
            if (inWindow && visible && event.key == Key.Escape && event.type == KeyEventType.KeyUp) {
                onDismissRequest()
                true
            } else shortcuts(event)
        }
        Box(Modifier.fillMaxSize().then(windowKeys), contentAlignment = Alignment.BottomCenter) {
            Box(
                Modifier.fillMaxSize()
                    .background(colors.scrim.copy(alpha = colors.scrim.alpha * scrimAlpha))
                    .clickable(
                        enabled = visible && fullscreenOverlay == null,
                        indication = null,
                        interactionSource = null,
                        onClickLabel = "Dismiss sheet",
                        onClick = onDismissRequest,
                    ),
            )

            transition.AnimatedVisibility(
                visible = { it },
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .imePadding(),
                enter = slideInVertically(tween(AppMotion.surfaceEnterMillis, easing = AppMotion.surfaceEnterEasing)) { it } + fadeIn(enter),
                exit = slideOutVertically(tween(AppMotion.surfaceExitMillis, easing = AppMotion.surfaceExitEasing)) { it } + fadeOut(exit),
            ) {
                Surface(
                    modifier = modifier.widthIn(max = 640.dp).fillMaxWidth()
                        .offset { IntOffset(0, (if (dragging || !visible) dragOffset else restingOffset).roundToInt()) }
                        .semantics {
                            if (fullscreenOverlay != null) hideFromAccessibility()
                            if (inWindow) dialog()
                            paneTitle = paneLabel
                            dismiss {
                                onDismissRequest()
                                true
                            }
                        },
                    shape = AppShapes.sheet,
                    color = if (elevated) colors.surfaceContainer else colors.surface,
                    contentColor = colors.onSurface,
                    border = BorderStroke(1.dp, colors.outline),
                ) {
                    Column(
                        Modifier.navigationBarsPadding()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                            .padding(start = AppSpacing.lg, end = AppSpacing.lg, bottom = bottomPadding),
                    ) {
                        Box(
                            Modifier.fillMaxWidth().height(AppSpacing.xxxl).draggable(
                                state = rememberDraggableState { delta ->
                                    dragOffset = (dragOffset + delta).coerceAtLeast(0f)
                                },
                                orientation = Orientation.Vertical,
                                enabled = visible,
                                onDragStarted = { dragging = true },
                                onDragStopped = { velocity ->
                                    dragging = false
                                    if (dragOffset >= dragThreshold || (dragOffset > 0 && velocity >= flingThreshold)) {
                                        onDismissRequest()
                                    }
                                    dragOffset = 0f
                                },
                            ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(40.dp, 4.dp).background(colors.outline, AppShapes.pill))
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.lg), content = content)
                    }
                }
            }
            fullscreenOverlay?.invoke()
        }
    }
    if (inWindow) sheet() else AppSheetDialog(onDismissRequest, sheet)
}

@Composable
internal expect fun AppSheetDialog(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
)
