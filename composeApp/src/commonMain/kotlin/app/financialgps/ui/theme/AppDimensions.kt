package app.financialgps.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape
import app.financialgps.ui.navigation.LocalAppWindowSizeClass

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOut
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

object AppSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp

    val pageMargin = lg
    val sectionGap = lg
    val bottomNavigationClearance = 96.dp
    val minimumTouchTarget = 44.dp
}

object AppShapes {
    val sm = RoundedCornerShape(8.dp)
    val standard = RoundedCornerShape(12.dp)
    val md = RoundedCornerShape(14.dp)
    val lg = RoundedCornerShape(18.dp)
    val xl = RoundedCornerShape(24.dp)
    val pill = RoundedCornerShape(percent = 50)
    val sheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

    @Composable
    internal fun card(compact: Shape = lg): Shape =
        if (LocalAppWindowSizeClass.current.isWide) md else compact
}

object AppMotion {
    const val stateChangeMillis = 120
    const val surfaceEnterMillis = 240
    const val surfaceExitMillis = 160
    val stateChangeEasing = EaseOut
    val surfaceEnterEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val surfaceExitEasing = CubicBezierEasing(0.3f, 0f, 1f, 1f)
}
