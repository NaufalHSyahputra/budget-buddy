package app.financialgps.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import app.financialgps.receipts.trackReceiptTextInput
import app.financialgps.resources.Res
import app.financialgps.resources.ph_x_circle_fill
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals

@Composable
internal fun FieldLabel(label: String) {
    SingleLineText(label, style = LocalAppTypography.current.labelMd, color = LocalAppColors.current.onSurfaceVariant)
}

@Composable
internal fun RupiahField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    enabled: Boolean,
    signed: Boolean = false,
    placeholder: String = "0",
    modifier: Modifier = Modifier,
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        FieldLabel(label)
        WalletTextField(
            value,
            onChange = { raw ->
                normalizeRupiahInput(raw, signed)?.let(onChange)
            },
            label = label,
            modifier = modifier.fillMaxWidth(),
            enabled = enabled,
            keyboardType = KeyboardType.Number,
            placeholder = placeholder,
            rupiah = true,
            trailing = if (signed) ({
                val negative = value.startsWith('-')
                IconButton(
                    onClick = { onChange(if (negative) value.removePrefix("-") else "-$value") },
                    enabled = enabled,
                    modifier = Modifier.semantics {
                        contentDescription = if (negative) "Make amount positive" else "Make amount negative"
                    },
                ) {
                    SingleLineText("±", style = LocalAppTypography.current.labelLg, color = LocalAppColors.current.onSurfaceVariant)
                }
            }) else null,
        )
    }
}

@Composable
internal fun WalletTextField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier,
    placeholder: String,
    enabled: Boolean,
    keyboardType: KeyboardType = KeyboardType.Text,
    rupiah: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    clearable: Boolean = false,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.trackReceiptTextInput().semantics { contentDescription = label },
        enabled = enabled,
        singleLine = true,
        textStyle = if (rupiah) typography.titleMd.tabularNumerals() else typography.bodyMd.tabularNumerals(),
        shape = AppShapes.md,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (rupiah) RupiahGrouping else VisualTransformation.None,
        prefix = if (rupiah) ({ SingleLineText("Rp ", style = typography.labelLg, color = colors.onSurfaceVariant) }) else null,
        trailingIcon = if (trailing != null || clearable) ({
            Box(Modifier.widthIn(min = 36.dp), contentAlignment = Alignment.Center) {
                if (trailing != null) trailing()
                else if (value.isNotEmpty()) InlineClearButton("Clear $label", enabled) { onChange("") }
            }
        }) else null,
        placeholder = { SingleLineText(placeholder, style = typography.bodyMd, color = colors.onSurfaceVariant) },
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.surfaceContainerLow,
            unfocusedContainerColor = colors.surfaceContainerLow,
            disabledContainerColor = colors.surfaceContainerLow,
            focusedBorderColor = colors.brandAccent,
            cursorColor = colors.primary,
            unfocusedBorderColor = if (LocalInsideFinanceCard.current) Color.Transparent else colors.outlineVariant,
            disabledBorderColor = if (LocalInsideFinanceCard.current) Color.Transparent else colors.outlineVariant,
        ),
    )
}

@Composable
internal fun InlineClearButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 32.dp) {
        IconButton(onClick = onClick, modifier = Modifier.size(32.dp), enabled = enabled) {
            FinanceIcon(
                Res.drawable.ph_x_circle_fill, 18.dp,
                LocalAppColors.current.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f),
                label,
            )
        }
    }
}

private val groupedRupiah = Regex("-?[0-9]{1,3}(\\.[0-9]{3})+")

internal fun normalizeRupiahInput(raw: String, signed: Boolean): String? {
    val input = raw.trim().removePrefix("Rp").trim()
    if ('.' in input && !groupedRupiah.matches(input)) return null
    val ungrouped = input.replace(".", "")
    val digits = if (signed) ungrouped.removePrefix("-") else ungrouped
    return ungrouped.takeIf { digits.length <= 19 && digits.all { it in '0'..'9' } }
}

internal object RupiahGrouping : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val value = text.text
        val offsets = IntArray(value.length + 1)
        val digitsStart = if (value.startsWith('-')) 1 else 0
        val grouped = buildString {
            value.forEachIndexed { index, char ->
                if (index > digitsStart && (value.length - index) % 3 == 0) append('.')
                append(char)
                offsets[index + 1] = length
            }
        }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = offsets[offset]
            override fun transformedToOriginal(offset: Int) = grouped.take(offset).count { it != '.' }
        }
        return TransformedText(AnnotatedString(grouped), mapping)
    }
}
