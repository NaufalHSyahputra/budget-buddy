package app.financialgps.ui.wallets

import app.financialgps.ui.components.ChoiceChip
import app.financialgps.ui.components.SingleLineText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.billReminderLeadTimes
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.CatalogIconField
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals

import app.financialgps.ui.components.FieldLabel
import app.financialgps.ui.components.RupiahField
import app.financialgps.ui.components.WalletTextField

@Composable
internal fun WalletEditorPreview(draft: WalletDraft, currentBalance: Long?) {
    val opening = draft.openingAmount.toLongOrNull() ?: 0L
    val previewAmount = currentBalance ?: if (draft.isCreditCard && opening > 0L) -opening else opening
    TactileWalletCard(
        draft.name.ifBlank { "Wallet preview" }, draft.iconKey, draft.resolvedCardStyle, previewAmount,
    )
}

@Composable
internal fun WalletEditor(
    draft: WalletDraft, update: (WalletDraft) -> Unit, enabled: Boolean, showOpening: Boolean, onChooseIcon: () -> Unit,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val currentType = draft.type
    FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.lg) {
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            FieldLabel("Wallet Name")
            WalletTextField(
                value = draft.name, onChange = { update(draft.copy(name = it)) }, label = "Wallet Name",
                modifier = Modifier.fillMaxWidth(), clearable = true, placeholder = "BCA Main", enabled = enabled,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            FieldLabel("Account Type")
            FlowRow(
                Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
            ) {
                WalletType.entries.forEach { type ->
                    val selected = currentType == type
                    Box(
                        Modifier.heightIn(min = AppSpacing.minimumTouchTarget)
                            .clip(AppShapes.pill)
                            .background(if (selected) colors.primaryContainer else colors.surfaceContainerLow)
                            .border(1.dp, if (selected) colors.primary else colors.outlineVariant, AppShapes.pill)
                            .selectable(selected, enabled = enabled, role = Role.RadioButton) {
                                update(draft.copy(group = type.group, creditType = type.creditType))
                            }
                            .padding(horizontal = AppSpacing.md, vertical = AppSpacing.xs),
                        contentAlignment = Alignment.Center,
                    ) {
                        SingleLineText(
                            type.label,
                            style = typography.labelMd,
                            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (draft.group != AccountGroup.CASH) {
        val numberLabel = when {
            draft.isCreditCard -> "Card / Account Number"
            draft.group == AccountGroup.E_WALLET -> "Phone / Account Number"
            else -> "Account Number"
        }
        val holderLabel = if (draft.isCreditCard) "Cardholder Name" else "Account Holder Name"
        FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.sm) {
            FieldLabel(numberLabel)
            WalletTextField(draft.accountNumber, { update(draft.copy(accountNumber = it.take(48))) },
                numberLabel, Modifier.fillMaxWidth(), placeholder = "Optional", enabled = enabled,
                keyboardType = KeyboardType.Phone, clearable = true)
            FieldLabel(holderLabel)
            WalletTextField(draft.accountHolderName, { update(draft.copy(accountHolderName = it.take(100))) },
                holderLabel, Modifier.fillMaxWidth(), placeholder = "Optional", enabled = enabled, clearable = true)
        }
    }

    if (showOpening || draft.isCreditCard) FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.sm) {
        if (showOpening) RupiahField(
            "Initial Balance", draft.openingAmount,
            onChange = { update(draft.copy(openingAmount = it)) }, enabled = enabled,
            signed = !draft.isCreditCard,
        )
        if (draft.isCreditCard) {
            if (showOpening) Text("Enter what you already owe as a positive amount.", style = typography.bodySm, color = colors.onSurfaceVariant)
            RupiahField("Credit Limit", draft.creditLimit, { update(draft.copy(creditLimit = it)) }, enabled, placeholder = "Optional")

            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                BillingDayField("Statement Day", draft.statementDay, { update(draft.copy(statementDay = it)) }, Modifier.weight(1f), enabled)
                BillingDayField("Due Day", draft.dueDay, { update(draft.copy(dueDay = it)) }, Modifier.weight(1f), enabled)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = AppSpacing.md)) {
                    SingleLineText("Bill reminder", style = typography.labelLg)
                    Text("Alert at 09:00 before due date if unpaid", style = typography.bodySm.tabularNumerals(), color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Switch(draft.reminderEnabled, { update(draft.copy(reminderEnabled = it)) }, enabled = enabled)
            }
            FlowRow(
                Modifier.selectableGroup().semantics { contentDescription = "Days before bill is due" },
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
            ) {
                billReminderLeadTimes.forEach { days ->
                    ChoiceChip(if (days == 1) "1 day" else "$days days", days == draft.reminderDaysBefore,
                        enabled && draft.reminderEnabled) { update(draft.copy(reminderDaysBefore = days)) }
                }
            }
        }
    }

    FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.lg) {
        CatalogIconField(draft.iconKey, enabled, onChooseIcon)
        WalletCardStylePicker(draft.resolvedCardStyle, enabled) { update(draft.copy(cardStyle = it)) }
    }

    FinanceCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = AppSpacing.md)) {
                SingleLineText("Include in Total Balance", style = typography.labelLg)
                if (draft.isCreditCard) Text("Credit and PayLater balances are excluded", style = typography.bodySm, color = colors.onSurfaceVariant)
            }
            Switch(
                checked = !draft.excluded && !draft.isCreditCard,
                onCheckedChange = { update(draft.copy(excluded = !it)) },
                modifier = Modifier.semantics { contentDescription = "Include in Total Balance" },
                enabled = enabled && !draft.isCreditCard,
            )
        }
    }
}

@Composable
private fun BillingDayField(label: String, day: String, update: (String) -> Unit, modifier: Modifier, enabled: Boolean) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        FieldLabel(label)
        WalletTextField(
            value = day,
            onChange = { if (it.length <= 2 && it.all { ch -> ch in '0'..'9' }) update(it) },
            label = label,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            keyboardType = KeyboardType.Number,
            placeholder = "1–31",
        )
    }
}
