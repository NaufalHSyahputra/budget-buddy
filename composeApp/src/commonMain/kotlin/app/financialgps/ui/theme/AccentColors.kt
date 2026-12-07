package app.financialgps.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import app.financialgps.domain.AccentTheme

internal fun String.hexColor(): Color = Color(0xFF000000L or removePrefix("#").toLong(16))

internal fun contrastRatio(a: Color, b: Color): Float {
    val first = a.luminance()
    val second = b.luminance()
    return (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
}

internal fun readableTint(accent: Color, background: Color, towards: Color): Color {
    for (step in 0..20) {
        val candidate = lerp(accent, towards, step / 20f)
        if (contrastRatio(candidate, background) >= 4.5f) return candidate
    }
    return towards
}

private data class AccentPalette(val container: Color, val onContainer: Color, val start: Color, val end: Color, val ink: Color)

private fun palette(container: Long, onContainer: Long, start: Long, end: Long, ink: Long) =
    AccentPalette(Color(container), Color(onContainer), Color(start), Color(end), Color(ink))

internal fun resolveAccentColors(theme: AccentTheme, dark: Boolean): AppColors {
    val base = if (dark) MochaColors else LatteColors
    val accent = when (theme) {
        AccentTheme.ROSE_FLAMINGO -> if (dark) palette(0xFF3B2436, 0xFFF5C2E7, 0xFF342030, 0xFF261E2E, 0xFFF5E0DC)
            else palette(0xFFFFE3EC, 0xFF7A1038, 0xFFFFE5EE, 0xFFFFF2E6, 0xFF38222C)
        AccentTheme.LILAC_MAUVE -> if (dark) palette(0xFF2E2342, 0xFFCBA6F7, 0xFF2C213E, 0xFF211E30, 0xFFCDD6F4)
            else palette(0xFFEFE6FF, 0xFF43188F, 0xFFEFE6FF, 0xFFFCE7F3, 0xFF2B1E42)
        AccentTheme.WARM_PEACH -> if (dark) palette(0xFF3A2820, 0xFFFAB387, 0xFF36251E, 0xFF282028, 0xFFF5E0DC)
            else palette(0xFFFFEBDD, 0xFF7A2807, 0xFFFFEBDD, 0xFFFFF6DB, 0xFF3B2418)
        AccentTheme.MATCHA_TEAL -> if (dark) palette(0xFF1E3534, 0xFF94E2D5, 0xFF1D3232, 0xFF1E2630, 0xFFCDD6F4)
            else palette(0xFFDDF5F0, 0xFF094742, 0xFFDFF6F0, 0xFFEEF7DF, 0xFF18332E)
        AccentTheme.CLASSIC_PERIWINKLE -> if (dark) palette(0xFF232742, 0xFFB4BEFE, 0xFF22263E, 0xFF1E1E2E, 0xFFCDD6F4)
            else palette(0xFFDEE0FF, 0xFF2038AE, 0xFFE3E7FF, 0xFFEEF2FF, 0xFF1E264A)
    }
    val swatch = (if (dark) theme.swatchHexDark else theme.swatchHexLight).hexColor()
    val onPrimary = if (dark) Color(0xFF1E1E2E) else Color.White
    val primary = if (dark) swatch else readableTint(swatch, base.surfaceContainerLow, accent.onContainer)
    return base.copy(
        primary = primary, onPrimary = onPrimary,
        primaryContainer = accent.container, onPrimaryContainer = accent.onContainer,
        brandAccent = readableTint(primary, base.surfaceContainerLow, base.onSurface),
        heroGradientStart = accent.start, heroGradientEnd = accent.end, onHero = accent.ink,
    )
}

internal fun AppColors.heroWash() = androidx.compose.ui.graphics.Brush.linearGradient(listOf(heroGradientStart, heroGradientEnd))

internal val pastelConfettiPalette = listOf(0xFFF5C2E7, 0xFFFAB387, 0xFFF9E2AF, 0xFFA6E3A1, 0xFFCBA6F7, 0xFF94E2D5)
    .map(::Color)
