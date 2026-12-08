package app.financialgps.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class AppColors(
    val isDark: Boolean,
    val surface: Color,
    val surfaceContainer: Color,
    val surfaceContainerLow: Color,
    val surfaceContainerHigh: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val brandAccent: Color,
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val transfer: Color,
    val onTransfer: Color,
    val transferContainer: Color,
    val onTransferContainer: Color,
    val scrim: Color,
    val heroGradientStart: Color = primaryContainer,
    val heroGradientEnd: Color = surfaceContainer,
    val onHero: Color = onSurface,
    val softShadowTint: Color = onSurface.copy(alpha = 0.05f),
)

val LatteColors = AppColors(
    isDark = false,
    surface = Color(0xFFFAF8F6),
    surfaceContainer = Color.White,
    surfaceContainerLow = Color(0xFFF3EFEA),
    surfaceContainerHigh = Color(0xFFEAE4DC),
    onSurface = Color(0xFF383A4E),
    onSurfaceVariant = Color(0xFF595D73),
    outline = Color(0xFFE6E1DA),
    outlineVariant = Color(0xFFEFECE6),
    primary = Color(0xFF4F63D8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDEE0FF),
    onPrimaryContainer = Color(0xFF2038AE),
    brandAccent = Color(0xFF7287FD),
    success = Color(0xFF40A02B),
    onSuccess = Color(0xFF262626),
    successContainer = Color(0xFFE4F5E0),
    onSuccessContainer = Color(0xFF1B570E),
    warning = Color(0xFFDF8E1D),
    onWarning = Color(0xFF373737),
    warningContainer = Color(0xFFFFF0D9),
    onWarningContainer = Color(0xFF683F00),
    error = Color(0xFFD20F39),
    onError = Color.White,
    errorContainer = Color(0xFFFFE8EC),
    onErrorContainer = Color(0xFF8F001E),
    transfer = Color(0xFF1E66F5),
    onTransfer = Color.White,
    transferContainer = Color(0xFFE6EFFF),
    onTransferContainer = Color(0xFF124299),
    scrim = Color(0xFF383A4E).copy(alpha = 0.40f),
)

private val MochaCrust = Color(0xFF11111B)
private val MochaLavender = Color(0xFFB4BEFE)
private val MochaGreen = Color(0xFFA6E3A1)
private val MochaYellow = Color(0xFFF9E2AF)
private val MochaRed = Color(0xFFF38BA8)
private val MochaSapphire = Color(0xFF89B4FA)

val MochaColors = AppColors(
    isDark = true,
    surface = MochaCrust,
    surfaceContainer = Color(0xFF1E1E2E),
    surfaceContainerLow = Color(0xFF181825),
    surfaceContainerHigh = Color(0xFF313244),
    onSurface = Color(0xFFCDD6F4),
    onSurfaceVariant = Color(0xFFA6ADC8),
    outline = Color(0xFF313244),
    outlineVariant = Color(0xFF262637),
    primary = MochaLavender,
    onPrimary = MochaCrust,
    primaryContainer = Color(0xFF2B304C),
    onPrimaryContainer = MochaLavender,
    brandAccent = MochaLavender,
    success = MochaGreen,
    onSuccess = MochaCrust,
    successContainer = Color(0xFF1E3326),
    onSuccessContainer = MochaGreen,
    warning = MochaYellow,
    onWarning = MochaCrust,
    warningContainer = Color(0xFF362E1E),
    onWarningContainer = MochaYellow,
    error = MochaRed,
    onError = MochaCrust,
    errorContainer = Color(0xFF381E28),
    onErrorContainer = MochaRed,
    transfer = MochaSapphire,
    onTransfer = MochaCrust,
    transferContainer = Color(0xFF1E2942),
    onTransferContainer = MochaSapphire,
    scrim = MochaCrust.copy(alpha = 0.65f),
)

val LocalAppColors = staticCompositionLocalOf { resolveAccentColors(app.financialgps.domain.AccentTheme.CLASSIC_PERIWINKLE, false) }

// Hero, accent, and semantic colors share one CompositionLocal so every surface resolves together.
val LocalAppExtendedColors = LocalAppColors
