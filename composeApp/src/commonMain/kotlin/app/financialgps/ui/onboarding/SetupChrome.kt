package app.financialgps.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import app.financialgps.resources.Res
import app.financialgps.resources.ph_arrow_left
import app.financialgps.ui.components.HeaderButton
import app.financialgps.ui.components.PrimaryButton
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals

@Composable
internal fun SetupPage(
    step: Int,
    button: String,
    onAction: () -> Unit,
    onBack: (() -> Unit)? = null,
    enabled: Boolean = true,
    busy: Boolean = false,
    error: String? = null,
    secondary: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxSize().imePadding().padding(horizontal = AppSpacing.pageMargin),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = AppSpacing.minimumTouchTarget).padding(top = AppSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) HeaderButton(Res.drawable.ph_arrow_left, "Back") { if (!busy) onBack() }
            Spacer(Modifier.weight(1f))
            SingleLineText("Step $step of 3", style = LocalAppTypography.current.labelMd.tabularNumerals(),
                color = LocalAppColors.current.onSurfaceVariant)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = AppSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
            content = content,
        )
        Column(Modifier.fillMaxWidth().padding(bottom = AppSpacing.md),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            error?.let { SetupError(it) }
            PrimaryButton(button, onAction, Modifier.fillMaxWidth(), enabled = enabled && !busy)
            secondary?.invoke()
        }
    }
}

@Composable
internal fun SetupHeading(title: String, subtitle: String) {
    val typography = LocalAppTypography.current
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        Text(title, style = typography.headlineMd, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = typography.bodyMd, color = LocalAppColors.current.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
