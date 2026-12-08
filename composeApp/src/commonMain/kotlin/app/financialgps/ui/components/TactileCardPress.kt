package app.financialgps.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import app.financialgps.ui.theme.AppMotion

@Composable
internal fun Modifier.tactileCardPress(interaction: MutableInteractionSource): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .98f else 1f,
        tween(AppMotion.stateChangeMillis, easing = AppMotion.stateChangeEasing), label = "Card press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}
