package app.financialgps.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.financialgps.domain.Category
import app.financialgps.ui.theme.AppColors
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.LocalAppExtendedColors
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.theme.PresetColorPair
import app.financialgps.ui.theme.contrastRatio
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

internal fun resolvePastelIconBubble(baseColor: Color, colors: AppColors): PresetColorPair {
    val background = baseColor.copy(alpha = if (colors.isDark) 0.22f else 0.16f)
    // Match both cards and tonal insets. The Catppuccin shade shifts only as far as readability needs.
    val surfaces = listOf(colors.surface, colors.surfaceContainer, colors.surfaceContainerLow,
        colors.surfaceContainerHigh, colors.primaryContainer).map(background::compositeOver)
    val target = if (colors.isDark) Color.White else Color(0xFF11111B)
    val foreground = (0..32).asSequence().map { lerp(baseColor.copy(alpha = 1f), target, it / 32f) }
        .firstOrNull { tint -> surfaces.all { contrastRatio(tint, it) >= 4.5f } } ?: target
    return PresetColorPair(foreground, background)
}

@Composable
fun PastelIconBubble(
    icon: Painter,
    presetColor: PresetColor,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
) = PastelIconBubble(icon, presetColor.resolve().foreground, modifier, contentDescription, size, iconSize)

@Composable
internal fun PastelIconBubble(icon: DrawableResource, baseColor: Color, modifier: Modifier = Modifier, size: Dp = 40.dp) =
    PastelIconBubble(painterResource(icon), baseColor, modifier, size = size)

@Composable
internal fun PastelIconBubble(icon: DrawableResource, presetColor: PresetColor, modifier: Modifier = Modifier, size: Dp = 40.dp) =
    PastelIconBubble(painterResource(icon), presetColor, modifier, size = size)

@Composable
private fun PastelIconBubble(
    icon: Painter, baseColor: Color, modifier: Modifier, contentDescription: String? = null,
    size: Dp = 40.dp, iconSize: Dp = 20.dp,
) {
    val colors = LocalAppExtendedColors.current
    val palette = remember(baseColor, colors) { resolvePastelIconBubble(baseColor, colors) }
    Box(modifier.size(size).background(palette.background, AppShapes.standard), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription, Modifier.size(iconSize), tint = palette.foreground)
    }
}

@Composable
internal fun CategoryBubble(category: Category?) = PastelIconBubble(
    CategoryIcon.fromKey(category?.iconKey).resource, PresetColor.fromKey(category?.colorKey),
)
