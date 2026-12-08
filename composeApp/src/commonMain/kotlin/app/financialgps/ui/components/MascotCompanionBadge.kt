package app.financialgps.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.financialgps.domain.MascotMood
import app.financialgps.domain.MascotMood.*
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

@Composable
internal fun MascotCompanionBadge(mood: MascotMood, modifier: Modifier = Modifier, describe: Boolean = true) {
    val dark = LocalAppColors.current.isDark
    val outline = if (dark) Color(0xFFF9DECA) else Color(0xFF784637)
    val ink = Color(0xFF53302B)
    val fur = if (dark) Color(0xFFE3A185) else Color(0xFFE9AF8D)
    val snout = Color(0xFFFBE6CB)
    val label = when (mood) {
        HAPPY_RELAXED -> "Buddy is relaxed"
        CAREFUL_SAVING -> "Buddy is watching the spending pace"
        CELEBRATING -> "Buddy celebrates a money milestone"
        COZY_RESTING -> "Buddy is resting"
    }
    Canvas(modifier.size(52.dp).then(if (describe) Modifier.semantics { contentDescription = label } else Modifier)) {
        scale(size.width / 52f, size.height / 52f, Offset.Zero) {
            for (x in listOf(11f, 41f)) {
                drawCircle(outline, 7f, Offset(x, 13f))
                drawCircle(fur, 5.6f, Offset(x, 13f))
                drawCircle(Color(0xFFF2C5B8), 3f, Offset(x, 13f))
            }
            drawOval(outline, Offset(5f, 8.5f), Size(42f, 35f))
            drawOval(fur, Offset(6.5f, 10f), Size(39f, 32f))
            drawOval(snout, Offset(17f, 25f), Size(18f, 12f))
            drawOval(ink, Offset(23.4f, 26f), Size(5.2f, 3.6f))
            for (x in listOf(18f, 34f)) {
                when (mood) {
                    COZY_RESTING -> drawArc(ink, 12f, 156f, false, Offset(x - 2.7f, 19f), Size(5.4f, 4f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(1.4f, cap = StrokeCap.Round))
                    CELEBRATING -> drawArc(ink, 192f, 156f, false, Offset(x - 2.6f, 21f), Size(5.2f, 4f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f, cap = StrokeCap.Round))
                    else -> drawCircle(ink, 1.5f, Offset(x, 22.6f))
                }
                drawOval(Color(0xFFC16F67), Offset(x - 3.1f, 28f), Size(6.2f, 2.4f), alpha = .52f)
            }
            when (mood) {
                CAREFUL_SAVING -> {
                    drawLine(ink, Offset(15f, 19f), Offset(20f, 17.4f), 1.1f, StrokeCap.Round)
                    drawLine(ink, Offset(32f, 17.4f), Offset(37f, 19f), 1.1f, StrokeCap.Round)
                    drawLine(ink, Offset(24f, 32.5f), Offset(28f, 32.5f), 1.2f, StrokeCap.Round)
                }
                CELEBRATING -> drawOval(ink, Offset(23.2f, 30.5f), Size(5.6f, 4.3f))
                COZY_RESTING -> drawOval(ink, Offset(24.8f, 31f), Size(2.4f, 2f))
                HAPPY_RELAXED -> drawPath(Path().apply {
                    moveTo(22.5f, 31.5f)
                    quadraticTo(26f, 35f, 29.5f, 31.5f)
                }, ink, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2f, cap = StrokeCap.Round))
            }
            drawCircle(ink, 6.4f, Offset(38f, 40.5f))
            drawCircle(Color(0xFFF5D587), 5.25f, Offset(38f, 40.5f))
            drawLine(Color(0xFF8B5C25), Offset(38f, 38.3f), Offset(38f, 42.7f), 1.1f, StrokeCap.Round)
        }
    }
}

@Composable
internal fun CozyEmptyState(message: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        verticalAlignment = Alignment.CenterVertically) {
        MascotCompanionBadge(COZY_RESTING, describe = false)
        SingleLineText(message, Modifier.weight(1f), style = LocalAppTypography.current.bodySm,
            color = LocalAppColors.current.onSurfaceVariant)
    }
}
