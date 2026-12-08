package app.financialgps.ui.wallets

import app.financialgps.data.OpeningWallet
import app.financialgps.domain.AccountDetails
import app.financialgps.domain.WalletCardStyle
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.CreditAccountType
import app.financialgps.resources.Res
import app.financialgps.resources.ph_bank
import app.financialgps.resources.ph_briefcase
import app.financialgps.resources.ph_buildings
import app.financialgps.resources.ph_coins
import app.financialgps.resources.ph_credit_card
import app.financialgps.resources.ph_money
import app.financialgps.resources.ph_phone
import app.financialgps.resources.ph_piggy_bank
import app.financialgps.resources.ph_star
import app.financialgps.resources.ph_wallet
import org.jetbrains.compose.resources.DrawableResource

internal data class WalletDraft(
    val name: String = "",
    val group: AccountGroup = AccountGroup.BANK,
    val icon: WalletIcon = WalletIcon.BANK,
    val openingAmount: String = "",
    val excluded: Boolean = false,
    val creditLimit: String = "",
    val statementDay: String = "",
    val dueDay: String = "",
    val reminderEnabled: Boolean = true,
    val reminderDaysBefore: Int = 3,
    val cardStyle: WalletCardStyle? = null,
    val creditType: CreditAccountType? = null,
    val chosenIconKey: String? = null,
    val accountNumber: String = "",
    val accountHolderName: String = "",
) {
    val iconKey get() = chosenIconKey ?: icon.key
    val isCreditCard: Boolean get() = group == AccountGroup.CREDIT_CARD
    val resolvedCardStyle: WalletCardStyle get() = cardStyle ?: WalletCardStyle.suggest(name, group)
    val type: WalletType get() = WalletType.resolve(group, creditType, name)

    fun toWallet(occupiedNames: List<String>): OpeningWallet {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Enter a wallet name." }
        require(occupiedNames.none { it.equals(trimmed, ignoreCase = true) }) { "A wallet already uses this name." }

        val opening = openingAmount.optionalAmount("Initial Balance") ?: 0L
        require(opening != Long.MIN_VALUE && (!isCreditCard || opening >= 0)) {
            if (isCreditCard) "Enter card debt as a positive amount." else "Enter a valid initial balance in whole Rupiah."
        }
        val limit = if (isCreditCard) creditLimit.optionalAmount("Credit Limit") else null
        require(limit == null || limit > 0) { "Enter a credit limit greater than zero." }
        val style = resolvedCardStyle
        val details = AccountDetails(
            name = trimmed,
            group = group,
            colorKey = style.representativeHex,
            iconKey = iconKey,
            isExcluded = excluded || isCreditCard,
            creditLimit = limit,
            statementDay = if (isCreditCard) statementDay.optionalDay("Statement Day") else null,
            dueDay = if (isCreditCard) dueDay.optionalDay("Due Day") else null,
            reminderEnabled = reminderEnabled, reminderDaysBefore = reminderDaysBefore,
            cardStyle = style,
            creditType = type.creditType,
            accountNumber = accountNumber.trim().takeIf { group != AccountGroup.CASH && it.isNotEmpty() },
            accountHolderName = accountHolderName.trim().takeIf { group != AccountGroup.CASH && it.isNotEmpty() },
        )
        return OpeningWallet(details, if (isCreditCard) -opening else opening)
    }

    companion object {
        fun from(wallet: OpeningWallet): WalletDraft = with(wallet.details) {
            val creditCard = group == AccountGroup.CREDIT_CARD
            WalletDraft(
                name = name, group = group, icon = WalletIcon.fromKey(iconKey), chosenIconKey = iconKey,
                accountNumber = accountNumber.orEmpty(),
                accountHolderName = accountHolderName.orEmpty(),
                openingAmount = (if (creditCard) -wallet.openingBalance else wallet.openingBalance).toString(),
                excluded = isExcluded && !creditCard,
                creditLimit = creditLimit?.toString().orEmpty(),
                statementDay = statementDay?.toString().orEmpty(),
                dueDay = dueDay?.toString().orEmpty(),
                reminderEnabled = reminderEnabled, reminderDaysBefore = reminderDaysBefore,
                cardStyle = resolvedCardStyle,
                creditType = WalletType.resolve(group, creditType, name).creditType,
            )
        }
    }
}

internal enum class WalletType(val label: String, val group: AccountGroup, val creditType: CreditAccountType? = null) {
    CASH("Cash", AccountGroup.CASH),
    BANK("Bank", AccountGroup.BANK),
    E_WALLET("E-Wallet", AccountGroup.E_WALLET),
    SAVINGS("Savings", AccountGroup.SAVINGS),
    CREDIT_CARD("Credit Card", AccountGroup.CREDIT_CARD, CreditAccountType.CREDIT_CARD),
    PAY_LATER("PayLater", AccountGroup.CREDIT_CARD, CreditAccountType.PAY_LATER);

    companion object {
        fun resolve(group: AccountGroup, creditType: CreditAccountType?, name: String): WalletType {
            if (group != AccountGroup.CREDIT_CARD) return entries.first { it.group == group }
            if (creditType != null) return if (creditType == CreditAccountType.PAY_LATER) PAY_LATER else CREDIT_CARD
            val normalizedName = name.lowercase().filter(Char::isLetterOrDigit)
            return if ("paylater" in normalizedName || "kredivo" in normalizedName || "akulaku" in normalizedName) PAY_LATER else CREDIT_CARD
        }
    }
}

internal enum class WalletIcon(val key: String, val label: String, val resource: DrawableResource) {
    BANK("bank", "Bank", Res.drawable.ph_bank),
    WALLET("wallet", "Wallet", Res.drawable.ph_wallet),
    MONEY("money", "Money", Res.drawable.ph_money),
    CREDIT_CARD("credit-card", "Credit & PayLater", Res.drawable.ph_credit_card),
    SAVINGS("piggy-bank", "Piggy bank", Res.drawable.ph_piggy_bank),
    COINS("coins", "Coins", Res.drawable.ph_coins),
    BUILDINGS("buildings", "Building", Res.drawable.ph_buildings),
    PHONE("phone", "Phone", Res.drawable.ph_phone),
    BRIEFCASE("briefcase", "Briefcase", Res.drawable.ph_briefcase),
    STAR("star", "Star", Res.drawable.ph_star);

    companion object {
        fun fromKey(key: String) = entries.firstOrNull { it.key == key } ?: WALLET
    }
}

private fun String.optionalAmount(label: String): Long? =
    if (isEmpty()) null else requireNotNull(toLongOrNull()) { "Enter a valid $label in whole Rupiah." }

private fun String.optionalDay(label: String): Int? {
    if (isEmpty()) return null
    val day = toIntOrNull()
    require(day != null && day in 1..31) { "$label must be between 1 and 31." }
    return day
}
