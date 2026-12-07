package app.financialgps.ui.home

import app.financialgps.ui.components.PastelIconBubble
import androidx.compose.foundation.layout.padding
import app.financialgps.ui.components.SingleLineText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import app.financialgps.domain.AppSettings
import app.financialgps.domain.AccentTheme
import app.financialgps.domain.ThemePreference
import app.financialgps.resources.Res
import app.financialgps.resources.ph_eye_slash
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.ThemePicker
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

@Composable
internal fun AppearanceSettings(
    settings: AppSettings,
    onTheme: (ThemePreference) -> Unit,
    onPrivacy: (Boolean) -> Unit,
    onAccent: (AccentTheme) -> Unit,
    enabled: Boolean = true,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    SingleLineText("Appearance & Privacy", style = typography.titleMd)
    FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.sm) {
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            Text("Theme Mode", style = typography.labelLg)
            ThemePicker(settings.themeMode, onTheme, enabled = enabled)
        }
        HorizontalDivider(color = colors.outlineVariant)
        AccentPicker(settings.accentTheme, enabled, onAccent)
        HorizontalDivider(color = colors.outlineVariant)
        Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            PastelIconBubble(Res.drawable.ph_eye_slash, colors.primary)
            Column(Modifier.weight(1f).padding(end = AppSpacing.md)) {
                SingleLineText("Hide amounts by default", style = typography.labelLg)
            }
            Switch(
                settings.defaultPrivacyMask, onPrivacy, enabled = enabled,
                modifier = Modifier.semantics { contentDescription = "Hide amounts by default" },
            )
        }
    }
}
