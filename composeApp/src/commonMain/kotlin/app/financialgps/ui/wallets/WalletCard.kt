package app.financialgps.ui.wallets

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.draw.shadow
import app.financialgps.ui.navigation.LocalAppWindowSizeClass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.financialgps.domain.AccountDetails
import app.financialgps.resources.Res
import app.financialgps.resources.ph_dots_six_vertical
import app.financialgps.domain.WalletCardStyle
import androidx.compose.material3.Icon
import app.financialgps.ui.components.BudgetBuddyIcons
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.SwatchCheckmark
import app.financialgps.ui.components.PrivacyAmountText
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.tactileCardPress
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.theme.contrastRatio
import app.financialgps.ui.theme.hexColor

internal data class WalletCardPalette(val start: Color, val end: Color, val onCard: Color, val hairline: Color) {
    val iconTint get() = onCard
    val iconBadgeBackground get() = onCard.copy(alpha = 0.14f)
    val ornament get() = iconBadgeBackground
    val balanceLabel get() = onCard.copy(alpha = 0.78f)
    val actionBorder get() = onCard.copy(alpha = 0.22f)

    fun brush() = Brush.linearGradient(listOf(start, end))
}

internal fun WalletCardStyle.palette(dark: Boolean): WalletCardPalette {
    val ink = onCardHex.hexColor()
    val tone = if (ink == Color.White) Color.Black else Color.White
    val fill = ink.copy(alpha = 0.14f)
    fun withstandsOverlays(background: Color): Boolean {
        val ornamentOverlap = fill.compositeOver(fill.compositeOver(background))
        val pill = fill.compositeOver(ornamentOverlap)
        val caption = ink.copy(alpha = 0.78f).compositeOver(ornamentOverlap)
        return contrastRatio(ink, pill) >= 4.52f && contrastRatio(caption, ornamentOverlap) >= 4.52f
    }

    // Keep the catalog colors where possible. Tone the rendered stops when translucent layers reduce contrast.
    fun tuneStop(color: Color): Color = (0..20).asSequence()
        .map { if (it == 0) color else lerp(color, tone, it / 20f) }
        .first(::withstandsOverlays)
    val start = tuneStop(startHex.hexColor())
    val end = tuneStop(endHex.hexColor())
    val hairline = if (dark) Color.White.copy(alpha = 0.14f) else Color(0xFF11111B).copy(alpha = 0.08f)

    // Cross-hue gradients can dip below an endpoint's contrast between the two stops.
    return (0..20).asSequence().map { step ->
        if (step == 0) WalletCardPalette(start, end, ink, hairline)
        else WalletCardPalette(lerp(start, tone, step / 20f), lerp(end, tone, step / 20f), ink, hairline)
    }.first { palette ->
        (0..16).all { withstandsOverlays(lerp(palette.start, palette.end, it / 16f)) }
    }
}

internal val AccountDetails.resolvedCardStyle get() = cardStyle ?: WalletCardStyle.suggest(name, group)

private val savedWalletHex = Regex("#[0-9a-fA-F]{6}")

internal fun AccountDetails.walletAccentColor(dark: Boolean): Color =
    if (savedWalletHex.matches(colorKey)) colorKey.hexColor() else PresetColor.fromKey(colorKey).resolve(dark).foreground

@Composable
internal fun rememberWalletCardPalette(style: WalletCardStyle): WalletCardPalette {
    val dark = LocalAppColors.current.isDark
    return remember(style, dark) { style.palette(dark) }
}

@Composable
internal fun Modifier.walletCardBackground(palette: WalletCardPalette): Modifier {
    val shape = AppShapes.card()
    return clip(shape).border(1.dp, palette.hairline, shape).background(palette.brush()).drawBehind {
        val ornamentScale = size.height.coerceAtMost(144.dp.toPx())
        drawCircle(palette.ornament, ornamentScale * .43f, Offset(size.width * .93f, ornamentScale * .13f))
        drawCircle(palette.ornament, ornamentScale * .31f, Offset(size.width * .79f, ornamentScale * .08f))
    }
}

@Composable
internal fun WalletCardIcon(iconKey: String, palette: WalletCardPalette, compact: Boolean = false) {
    Box(
        Modifier.size(if (compact) 28.dp else 40.dp)
            .background(palette.iconBadgeBackground, if (compact) AppShapes.sm else AppShapes.standard),
        contentAlignment = Alignment.Center,
    ) {
        val icon = BudgetBuddyIcons.resolve(iconKey)
        val size = if (compact) 16.dp else 20.dp
        if (icon != null) Icon(icon.vector, null, Modifier.size(size), tint = palette.iconTint)
        else FinanceIcon(WalletIcon.fromKey(iconKey).resource, size, palette.iconTint)
    }
}

@Composable
internal fun TactileWalletCard(
    name: String,
    iconKey: String,
    style: WalletCardStyle,
    balance: Long,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    gridItem: Boolean = false,
    selected: Boolean = false,
    dense: Boolean = false,
    masked: Boolean = false,
    dragHandle: Modifier? = null,
    lifted: Boolean = false,
    onClickLabel: String? = null,
    onClick: (() -> Unit)? = null,
    details: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val palette = rememberWalletCardPalette(style)
    val typography = LocalAppTypography.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val wide = LocalAppWindowSizeClass.current.isWide
    val hovered by interaction.collectIsHoveredAsState()
    val shape = AppShapes.card()
    val frame = modifier
        .then(when {
            gridItem -> Modifier.fillMaxWidth().heightIn(min = 96.dp)
            compact -> Modifier.size(156.dp, 96.dp)
            else -> Modifier.fillMaxWidth().heightIn(min = 96.dp)
        })
        .then(if (wide && onClick != null) Modifier.hoverable(interaction).shadow(if (hovered) 4.dp else 0.dp, shape) else Modifier)
        .then(if (onClick != null) Modifier.tactileCardPress(interaction) else Modifier)
        .walletCardBackground(palette)
        .then(if (focused || lifted || selected) Modifier.border(2.dp, palette.onCard, shape) else Modifier)
        .then(if (onClick == null) Modifier else Modifier.clickable(
            interactionSource = interaction, indication = null, role = Role.Button,
            onClickLabel = onClickLabel, onClick = onClick,
        ))
        .padding(start = AppSpacing.md, top = AppSpacing.md, bottom = AppSpacing.md,
            end = if (dragHandle == null) AppSpacing.md else AppSpacing.xs)
    if (compact) {
        Column(frame, verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                WalletCardIcon(iconKey, palette, compact = true)
                SingleLineText(name, Modifier.weight(1f), style = typography.labelMd, color = palette.onCard)
            }
            PrivacyAmountText(balance, masked, Modifier.fillMaxWidth(), style = typography.titleMd, color = palette.onCard)
        }
    } else {
        Row(frame, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            WalletCardIcon(iconKey, palette, compact = dense)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                SingleLineText(name, style = if (dense) typography.labelLg else typography.titleMd, color = palette.onCard)
                PrivacyAmountText(balance, masked, Modifier.fillMaxWidth(), style = typography.labelLg, color = palette.onCard)
                details?.invoke(this)
            }
            dragHandle?.let {
                Box(it, contentAlignment = Alignment.Center) {
                    FinanceIcon(Res.drawable.ph_dots_six_vertical, 18.dp, palette.onCard)
                }
            }
        }
    }
}

private val walletStyleColumns = WalletCardStyle.entries.groupBy(WalletCardStyle::family).values.flatMap { it.chunked(2) }

@Composable
internal fun WalletCardStylePicker(selected: WalletCardStyle, enabled: Boolean, onSelect: (WalletCardStyle) -> Unit) {
    val type = LocalAppTypography.current
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        SingleLineText("Card style", style = type.labelLg)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            walletStyleColumns.forEach { styles ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    styles.forEach { style -> WalletStyleSwatch(style, style == selected, enabled) { onSelect(style) } }
                }
            }
        }
        SingleLineText(selected.label, style = type.bodySm, color = LocalAppColors.current.onSurfaceVariant)
    }
}

@Composable
private fun WalletStyleSwatch(style: WalletCardStyle, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val palette = rememberWalletCardPalette(style)
    val accent = MaterialTheme.colorScheme.primary
    val outerShape = RoundedCornerShape(17.dp)
    Column(
        Modifier.width(86.dp).clip(outerShape)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = style.label },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.then(if (selected) Modifier.border(2.dp, accent, outerShape) else Modifier).padding(5.dp),
        ) {
            Box(Modifier.size(width = 76.dp, height = 44.dp).background(palette.brush(), AppShapes.standard),
                contentAlignment = Alignment.Center) {
                if (selected) SwatchCheckmark(palette.onCard)
            }
        }
        SingleLineText(
            style.label, Modifier.width(76.dp), style = LocalAppTypography.current.labelSm,
            color = LocalAppColors.current.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
}
