package app.financialgps.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import app.financialgps.ui.theme.tabularNumerals

@Composable
internal fun SingleLineText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
) = Text(
    text = text, modifier = modifier, style = style, color = color, textAlign = textAlign,
    maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
)

@Composable
internal fun FittedNumberText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle,
    color: Color = LocalContentColor.current,
    textAlign: TextAlign = TextAlign.Start,
    hero: Boolean = false,
    minimumSize: androidx.compose.ui.unit.TextUnit = if (hero) 20.sp else 5.sp,
) {
    val preferredSize = when {
        !hero -> style.fontSize
        text.length > 20 -> 20.sp
        text.length > 15 -> 24.sp
        else -> style.fontSize
    }
    val numberStyle = style.tabularNumerals().copy(fontSize = preferredSize)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val availableWidth = constraints.maxWidth
        val fittedStyle = remember(text, numberStyle, availableWidth, measurer, minimumSize) {
            // Compare the natural width before ellipsis so every renderer measures the full amount.
            fun naturalWidth(candidate: TextStyle) =
                measurer.measure(text, style = candidate, maxLines = 1, softWrap = false).size.width

            if (naturalWidth(numberStyle) <= availableWidth) {
                numberStyle
            } else {
                // Search in half-sp steps, keeping the widest readable style that fits the column.
                var lower = (minOf(preferredSize.value, minimumSize.value) * 2).toInt()
                var upper = (preferredSize.value * 2).toInt()
                while (lower < upper) {
                    val middle = (lower + upper + 1) / 2
                    if (naturalWidth(numberStyle.copy(fontSize = (middle / 2f).sp)) <= availableWidth) lower = middle
                    else upper = middle - 1
                }
                numberStyle.copy(fontSize = (lower / 2f).sp)
            }
        }
        SingleLineText(text, style = fittedStyle, color = color, textAlign = textAlign,
            modifier = if (textAlign == TextAlign.Start) Modifier else Modifier.fillMaxWidth())
    }
}
