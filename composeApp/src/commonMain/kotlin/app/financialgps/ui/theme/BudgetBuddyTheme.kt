package app.financialgps.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import app.financialgps.domain.ThemePreference
import app.financialgps.domain.AccentTheme

@Composable
fun BudgetBuddyTheme(
    preference: ThemePreference = ThemePreference.SYSTEM,
    onResolvedThemeChanged: (AppColors) -> Unit = {},
    accentTheme: AccentTheme = AccentTheme.CLASSIC_PERIWINKLE,
    content: @Composable () -> Unit,
) {
    val dark = preference.isDark(isSystemInDarkTheme())
    val colors = remember(dark, accentTheme) { resolveAccentColors(accentTheme, dark) }
    val typography = appTypography()
    val materialColors = remember(colors) { colors.toMaterialColors(resolveAccentColors(accentTheme, !dark).primary) }

    SideEffect { onResolvedThemeChanged(colors) }

    CompositionLocalProvider(
        LocalAppColors provides colors,
        LocalAppTypography provides typography,
    ) {
        MaterialTheme(
            colorScheme = materialColors,
            typography = Typography(
                displayLarge = typography.displayLg,
                displayMedium = typography.displayLgMobile,
                headlineLarge = typography.headlineLg,
                headlineMedium = typography.headlineMd,
                titleMedium = typography.titleMd,
                bodyLarge = typography.bodyLg,
                bodyMedium = typography.bodyMd,
                bodySmall = typography.bodySm,
                labelLarge = typography.labelLg,
                labelMedium = typography.labelMd,
                labelSmall = typography.labelSm,
            ),
            shapes = Shapes(
                extraSmall = AppShapes.sm,
                small = AppShapes.standard,
                medium = AppShapes.md,
                large = AppShapes.lg,
                extraLarge = AppShapes.xl,
            ),
            content = content,
        )
    }
}

private fun AppColors.toMaterialColors(inverseAccent: Color) = (if (isDark) darkColorScheme() else lightColorScheme()).copy(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = primary,
    onSecondary = onPrimary,
    secondaryContainer = primaryContainer,
    onSecondaryContainer = onPrimaryContainer,
    tertiary = transfer,
    onTertiary = onTransfer,
    tertiaryContainer = transferContainer,
    onTertiaryContainer = onTransferContainer,
    background = surface,
    onBackground = onSurface,
    surface = surface,
    onSurface = onSurface,
    surfaceVariant = surfaceContainerHigh,
    onSurfaceVariant = onSurfaceVariant,
    surfaceContainerLowest = surfaceContainerLow,
    surfaceContainerLow = surfaceContainerLow,
    surfaceContainer = surfaceContainer,
    surfaceContainerHigh = surfaceContainerHigh,
    surfaceContainerHighest = surfaceContainerHigh,
    surfaceDim = surfaceContainerLow,
    surfaceBright = surfaceContainer,
    surfaceTint = Color.Transparent,
    inverseSurface = onSurface,
    inverseOnSurface = surface,
    inversePrimary = inverseAccent,
    error = error,
    onError = onError,
    errorContainer = errorContainer,
    onErrorContainer = onErrorContainer,
    outline = outline,
    outlineVariant = outlineVariant,
    scrim = scrim,
)
