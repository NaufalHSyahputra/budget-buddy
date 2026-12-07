package app.financialgps.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import app.financialgps.ui.theme.pastelConfettiPalette
import kotlin.math.sin
import kotlin.random.Random

private data class ConfettiPiece(val x: Float, val speed: Float, val angle: Float, val delay: Float)

@Composable
internal fun PastelConfettiOverlay(event: Int, modifier: Modifier, onFinished: () -> Unit) {
    val animation = remember(event) { Animatable(0f) }
    val pieces = remember(event) {
        val random = Random(event)
        List(32) { ConfettiPiece(random.nextFloat(), .48f + random.nextFloat() * .63f,
            random.nextFloat() * 360f, random.nextFloat() * .18f) }
    }
    LaunchedEffect(event) {
        animation.animateTo(1f, tween(1200, easing = LinearEasing))
        onFinished()
    }
    Canvas(modifier) {
        val time = animation.value
        pieces.forEachIndexed { index, piece ->
            val t = (time - piece.delay).coerceAtLeast(0f)
            val alpha = ((1f - time) * 2.4f).coerceIn(0f, .92f)
            val color = pastelConfettiPalette[index % pastelConfettiPalette.size].copy(alpha = alpha)
            val x = size.width * piece.x + sin(t * 8 + piece.angle) * 20.dp.toPx()
            val y = size.height * piece.speed * t * (0.6f + t) - 12.dp.toPx()
            val radius = (if (index % 2 == 0) 4.dp else 3.dp).toPx()
            val center = Offset(x, y)
            rotate(piece.angle + t * 240, center) {
                when (index % 3) {
                    0 -> drawCircle(color, radius, center)
                    1 -> drawRoundRect(color, Offset(x - radius, y - radius / 2), Size(radius * 2, radius), CornerRadius(radius / 3))
                    else -> drawPath(Path().apply {
                        moveTo(x, y - radius * 1.6f)
                        lineTo(x + radius * .45f, y - radius * .45f)
                        lineTo(x + radius * 1.6f, y)
                        lineTo(x + radius * .45f, y + radius * .45f)
                        lineTo(x, y + radius * 1.6f)
                        lineTo(x - radius * .45f, y + radius * .45f)
                        lineTo(x - radius * 1.6f, y)
                        lineTo(x - radius * .45f, y - radius * .45f)
                        close()
                    }, color)
                }
            }
        }
    }
}
