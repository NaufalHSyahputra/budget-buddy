package app.financialgps.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.LocalAppColors

@Composable
internal fun PastelSwatch(label: String, brush: Brush, ink: Color, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    val ring by animateColorAsState(if (selected) colors.primary else colors.outline)
    val check by animateColorAsState(if (selected) ink else Color.Transparent)
    Box(
        Modifier.size(48.dp).clip(AppShapes.pill)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(40.dp).clip(AppShapes.pill).background(brush).border(if (selected) 2.dp else 1.dp, ring, AppShapes.pill),
            contentAlignment = Alignment.Center) {
            SwatchCheckmark(check)
        }
    }
}

@Composable
internal fun SwatchCheckmark(ink: Color) {
    Canvas(Modifier.size(16.dp)) {
        val point = Offset(size.width * .43f, size.height * .70f)
        drawLine(ink, Offset(size.width * .16f, size.height * .49f), point, 2.dp.toPx(), StrokeCap.Round)
        drawLine(ink, point, Offset(size.width * .84f, size.height * .28f), 2.dp.toPx(), StrokeCap.Round)
    }
}
