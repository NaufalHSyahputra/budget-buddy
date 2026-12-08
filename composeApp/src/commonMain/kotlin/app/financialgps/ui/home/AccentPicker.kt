package app.financialgps.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import app.financialgps.domain.AccentTheme
import app.financialgps.ui.components.PastelSwatch
import app.financialgps.ui.components.PrivacyAmountText
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.heroWash
import app.financialgps.ui.theme.resolveAccentColors

@Composable
internal fun AccentPicker(selected: AccentTheme, enabled: Boolean, onSelect: (AccentTheme) -> Unit) {
    val typography = LocalAppTypography.current
    val dark = LocalAppColors.current.isDark
    val preview = resolveAccentColors(selected, dark)
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        SingleLineText("Accent Color", style = typography.labelLg)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween) {
            AccentTheme.entries.forEach { theme ->
                val palette = resolveAccentColors(theme, dark)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    PastelSwatch(theme.displayName, palette.heroWash(), palette.onHero, selected == theme, enabled) { onSelect(theme) }
                    SingleLineText(theme.displayName.substringBefore(' '), Modifier.fillMaxWidth(),
                        style = typography.labelSm, color = preview.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        }
        SingleLineText(selected.displayName, style = typography.bodySm, color = preview.onSurfaceVariant)
        Row(
            Modifier.fillMaxWidth().background(preview.heroWash(), AppShapes.md).padding(AppSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            SingleLineText("Wallet balance preview", Modifier.weight(1f), style = typography.labelMd, color = preview.onHero)
            PrivacyAmountText(1_250_000L, masked = false, color = preview.onHero)
        }
    }
}
