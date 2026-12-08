package app.financialgps.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

@Immutable
data class PresetColorPair(val foreground: Color, val background: Color)

enum class PresetColor(
    val key: String,
    lightForeground: Color,
    lightBackground: Color,
    darkForeground: Color,
) {
    INDIGO("indigo", Color(0xFF7287FD), Color(0xFFEEF0FF), Color(0xFFB4BEFE)),
    SAPPHIRE("sapphire", Color(0xFF1E66F5), Color(0xFFE8F0FE), Color(0xFF74C7EC)),
    SKY("sky", Color(0xFF04A5E5), Color(0xFFE5F6FD), Color(0xFF89DCEB)),
    TEAL("teal", Color(0xFF179299), Color(0xFFE6F4F5), Color(0xFF94E2D5)),
    EMERALD("emerald", Color(0xFF40A02B), Color(0xFFE6F4E3), Color(0xFFA6E3A1)),
    OLIVE("olive", Color(0xFF7C9A2E), Color(0xFFEFF4E4), Color(0xFFB8D989)),
    AMBER("amber", Color(0xFFDF8E1D), Color(0xFFFFF3E0), Color(0xFFF9E2AF)),
    PEACH("peach", Color(0xFFFE640B), Color(0xFFFFEDE3), Color(0xFFFAB387)),
    CRIMSON("crimson", Color(0xFFD20F39), Color(0xFFFFEDEA), Color(0xFFF38BA8)),
    CORAL("coral", Color(0xFFDD7878), Color(0xFFFCEBEB), Color(0xFFEBA0AC)),
    ROSE("rose", Color(0xFFEA76CB), Color(0xFFFCEBF7), Color(0xFFF5C2E7)),
    MAUVE("mauve", Color(0xFF8839EF), Color(0xFFF3EAFF), Color(0xFFCBA6F7)),
    BRI_TEAL("bri-teal", Color(0xFF209FB5), Color(0xFFE6F4F5), Color(0xFF94E2D5)),
    SEABANK_CORAL("seabank-coral", Color(0xFFE64553), Color(0xFFFCEBEB), Color(0xFFEBA0AC));

    val light = PresetColorPair(lightForeground, lightBackground)
    val dark = PresetColorPair(darkForeground, darkForeground.copy(alpha = 0.16f))

    fun resolve(isDark: Boolean): PresetColorPair = if (isDark) dark else light

    @Composable
    @ReadOnlyComposable
    fun resolve(): PresetColorPair = resolve(LocalAppColors.current.isDark)

    companion object {
        val standard = entries.filterNot { it == BRI_TEAL || it == SEABANK_CORAL }
        fun fromKey(key: String?): PresetColor = entries.firstOrNull { it.key == key } ?: INDIGO
    }
}
