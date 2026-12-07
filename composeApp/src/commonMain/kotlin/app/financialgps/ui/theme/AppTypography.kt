package app.financialgps.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.financialgps.resources.Res
import app.financialgps.resources.inter_medium
import app.financialgps.resources.inter_regular
import app.financialgps.resources.plus_jakarta_sans_semibold
import app.financialgps.resources.source_code_pro_medium
import org.jetbrains.compose.resources.Font

@Immutable
data class AppTypography(
    val displayLg: TextStyle,
    val displayLgMobile: TextStyle,
    val headlineLg: TextStyle,
    val headlineMd: TextStyle,
    val titleMd: TextStyle,
    val bodyLg: TextStyle,
    val bodyMd: TextStyle,
    val bodySm: TextStyle,
    val labelLg: TextStyle,
    val labelMd: TextStyle,
    val labelSm: TextStyle,
    val monoSm: TextStyle,
)

val LocalAppTypography = staticCompositionLocalOf<AppTypography> {
    error("Install BudgetBuddyTheme to use the BudgetBuddy typography.")
}

@Composable
internal fun appTypography(): AppTypography {
    val jakarta = FontFamily(Font(Res.font.plus_jakarta_sans_semibold, FontWeight.SemiBold))
    val inter = FontFamily(
        Font(Res.font.inter_regular, FontWeight.Normal),
        Font(Res.font.inter_medium, FontWeight.Medium),
    )
    val sourceCode = FontFamily(Font(Res.font.source_code_pro_medium, FontWeight.Medium))

    return AppTypography(
        displayLg = typographyToken(jakarta, FontWeight.SemiBold, 36, 44, -0.5),
        displayLgMobile = typographyToken(jakarta, FontWeight.SemiBold, 30, 38, -0.5),
        headlineLg = typographyToken(jakarta, FontWeight.SemiBold, 24, 32, -0.25),
        headlineMd = typographyToken(jakarta, FontWeight.SemiBold, 20, 28, -0.15),
        titleMd = typographyToken(jakarta, FontWeight.SemiBold, 16, 24),
        bodyLg = typographyToken(inter, FontWeight.Normal, 15, 22),
        bodyMd = typographyToken(inter, FontWeight.Normal, 14, 20),
        bodySm = typographyToken(inter, FontWeight.Normal, 12, 16, 0.1),
        labelLg = typographyToken(inter, FontWeight.Medium, 14, 20),
        labelMd = typographyToken(inter, FontWeight.Medium, 12, 16, 0.1),
        labelSm = typographyToken(inter, FontWeight.Medium, 11, 14, 0.2),
        monoSm = typographyToken(sourceCode, FontWeight.Medium, 12, 16),
    )
}

private fun typographyToken(
    family: FontFamily,
    weight: FontWeight,
    size: Int,
    height: Int,
    tracking: Double = 0.0,
): TextStyle = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = height.sp,
    letterSpacing = tracking.sp,
)

fun TextStyle.tabularNumerals(): TextStyle = copy(fontFeatureSettings = "tnum")

fun SpanStyle.tabularNumerals(): SpanStyle = copy(fontFeatureSettings = "tnum")
