package app.financialgps.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import app.financialgps.domain.MaskedIdr
import app.financialgps.domain.formatIdr
import app.financialgps.resources.Res
import app.financialgps.resources.ph_eye
import app.financialgps.resources.ph_eye_slash
import app.financialgps.ui.theme.AppMotion
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import org.jetbrains.compose.resources.painterResource

/**
 * Pass the same [masked] state to all amounts controlled by one eye toggle.
 * Render only the masked text while hidden so semantics never expose the amount.
 */
@Composable
fun PrivacyAmountText(
    amount: Long,
    masked: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalAppTypography.current.labelLg,
    color: Color = LocalAppColors.current.onSurface,
    showPlus: Boolean = false,
    textAlign: TextAlign = TextAlign.Start,
    hero: Boolean = false,
) {
    val value = if (masked) MaskedIdr else amount.formatIdr(showPlus)
    val accessibleModifier = if (masked) modifier.clearAndSetSemantics { contentDescription = "Amount hidden" } else modifier
    FittedNumberText(value, accessibleModifier, style, color, textAlign, hero)
}

@Composable
internal fun PrivacyToggle(masked: Boolean, onMaskedChange: (Boolean) -> Unit) {
    val colors = LocalAppColors.current
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val focused by interactions.collectIsFocusedAsState()
    val background by animateColorAsState(
        targetValue = when {
            pressed -> colors.surfaceContainerHigh
            hovered -> colors.surfaceContainerLow
            else -> colors.surfaceContainer
        },
        animationSpec = tween(AppMotion.stateChangeMillis, easing = AppMotion.stateChangeEasing),
    )

    Box(
        Modifier.size(AppSpacing.minimumTouchTarget)
            .clip(AppShapes.pill)
            .background(background)
            .border(if (focused) 2.dp else 1.dp, if (focused) colors.brandAccent else colors.outline, AppShapes.pill)
            .toggleable(
                value = masked,
                role = Role.Button,
                interactionSource = interactions,
                onValueChange = onMaskedChange,
            )
            .semantics { contentDescription = if (masked) "Show amounts" else "Hide amounts" },
        contentAlignment = Alignment.Center,
    ) {
        val icon = if (masked) Res.drawable.ph_eye_slash else Res.drawable.ph_eye
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = colors.onPrimaryContainer,
        )
    }
}
