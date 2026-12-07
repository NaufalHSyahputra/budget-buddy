package app.financialgps.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign

// Unsigned distance covers the full signed Long span without converting money to floating point.
internal fun interpolateIdr(from: Long, to: Long, thousandths: Int): Long {
    val fraction = thousandths.coerceIn(0, 1000).toULong()
    val distance = if (to >= from) to.toULong() - from.toULong() else from.toULong() - to.toULong()
    val part = distance / 1000u * fraction + (distance % 1000u) * fraction / 1000u
    return (if (to >= from) from.toULong() + part else from.toULong() - part).toLong()
}

@Composable
internal fun AnimatedRupiahText(
    amount: Long, masked: Boolean, modifier: Modifier, style: TextStyle, color: Color,
    hero: Boolean = false, textAlign: TextAlign = TextAlign.Start,
) {
    var shown by remember(masked) { mutableLongStateOf(amount) }
    LaunchedEffect(amount, masked) {
        if (masked || shown == amount) {
            shown = amount
        } else {
            val start = shown
            Animatable(0f).animateTo(1f, tween(320, easing = FastOutSlowInEasing)) {
                shown = interpolateIdr(start, amount, (value * 1000).toInt())
            }
            shown = amount
        }
    }
    PrivacyAmountText(shown, masked, modifier, style = style, color = color, hero = hero, textAlign = textAlign)
}
