package app.financialgps.ui.onboarding

import app.financialgps.ui.components.PastelIconBubble
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.financialgps.domain.ThemePreference
import app.financialgps.domain.AccentTheme
import app.financialgps.ui.home.AccentPicker
import app.financialgps.resources.Res
import app.financialgps.resources.ph_compass
import app.financialgps.resources.ph_sparkle
import app.financialgps.resources.ph_wallet
import app.financialgps.ui.components.BudgetBuddyLogo
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.ThemePicker
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

@Composable
internal fun WelcomeScreen(
    theme: ThemePreference,
    onThemeChange: (ThemePreference) -> Unit,
    accent: AccentTheme,
    onAccentChange: (AccentTheme) -> Unit,
    busy: Boolean,
    restoring: Boolean,
    error: String?,
    onStartFresh: () -> Unit,
    onRestore: () -> Unit,
    onLinkSync: (() -> Unit)? = null,
    syncMessage: String? = null,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    SetupPage(1, "Get Started", onStartFresh, busy = busy, error = error, secondary = {
        TextButton(onClick = onRestore, modifier = Modifier.fillMaxWidth(), enabled = !busy) {
            SingleLineText(if (restoring) "Restoring backup…" else "Restore from backup", style = typography.labelLg)
        }
        if (onLinkSync != null) TextButton(onClick = onLinkSync, modifier = Modifier.fillMaxWidth(), enabled = !busy) {
            SingleLineText("Link Existing Sync", style = typography.labelLg)
        }
        syncMessage?.let { SingleLineText(it, color = colors.onSurfaceVariant, style = typography.bodySm) }
    }) {
        ThemePicker(theme, onThemeChange, enabled = !busy)
        AccentPicker(accent, !busy, onAccentChange)
        Column(Modifier.fillMaxWidth().padding(vertical = AppSpacing.md), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            BudgetBuddyLogo(Modifier.size(104.dp))
            SingleLineText("Welcome to BudgetBuddy", style = typography.headlineMd)
            SingleLineText("Your friendly offline money companion.", style = typography.bodyMd, color = colors.onSurfaceVariant)
        }
        FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md, spacing = AppSpacing.sm) {
            val highlights = listOf(
                Triple(Res.drawable.ph_compass, "Daily Safe-to-Spend", "See how much you can safely spend each day until payday."),
                Triple(Res.drawable.ph_wallet, "Wallets & Split Bills", "Track cash, banks, e-wallets, and money lent or borrowed."),
                Triple(Res.drawable.ph_sparkle, "Private & Smart", "Works offline with receipt scanning and automatic category suggestions."),
            )
            highlights.forEachIndexed { index, (icon, title, description) ->
                if (index != 0) HorizontalDivider(color = colors.outlineVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
                    PastelIconBubble(icon, colors.primary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                        SingleLineText(title, style = typography.labelLg)
                        Text(description, style = typography.bodySm, color = colors.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SetupError(message: String) {
    val colors = LocalAppColors.current
    Surface(Modifier.fillMaxWidth(), shape = AppShapes.md, color = colors.errorContainer, contentColor = colors.onErrorContainer) {
        Text(
            message,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(AppSpacing.md),
            style = LocalAppTypography.current.bodySm,
        )
    }
}
