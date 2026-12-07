package app.financialgps.ui.transactions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.domain.CategorizationResult
import app.financialgps.domain.Category
import app.financialgps.domain.MissingCategorySuggestion
import app.financialgps.domain.categoryDisplayName
import app.financialgps.ui.components.ChoiceChip
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

@Composable
internal fun SmartCategoryOptions(
    result: CategorizationResult,
    categories: Map<Long, Category>,
    selectedId: Long?,
    showReason: Boolean,
    ruleAction: String?,
    enabled: Boolean,
    choose: (Long) -> Unit,
    add: (MissingCategorySuggestion) -> Unit,
    saveRule: () -> Unit,
) {
    if (showReason) result.primarySuggestion?.let {
        SingleLineText(it.sourceBadge, style = LocalAppTypography.current.bodySm, color = LocalAppColors.current.onSurfaceVariant)
    }
    val candidates = listOfNotNull(result.primarySuggestion) + result.alternativeSuggestions
    if (candidates.isNotEmpty() || result.missingCategorySuggestion != null) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
        ) {
            candidates.forEach { candidate ->
                categories[candidate.categoryId]?.let { category ->
                    ChoiceChip(category.name.categoryDisplayName(), selectedId == category.id, enabled) { choose(category.id) }
                }
            }
            result.missingCategorySuggestion?.let { missing ->
                SmartCategoryAction("+ Add ${missing.name}", enabled, Modifier.widthIn(max = 164.dp)) { add(missing) }
            }
        }
    }
    if (ruleAction != null) {
        SmartCategoryAction(ruleAction, enabled, Modifier.fillMaxWidth(), saveRule)
    }
}

@Composable
private fun SmartCategoryAction(label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = AppSpacing.minimumTouchTarget),
        enabled = enabled,
        shape = AppShapes.md,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer,
        ),
    ) { SingleLineText(label, style = LocalAppTypography.current.labelMd) }
}
