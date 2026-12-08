package app.financialgps.ui.onboarding

import app.financialgps.data.OpeningWallet
import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.ui.components.normalizeRupiahInput
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.wallets.WalletIcon
import kotlin.random.Random

internal data class SetupWallet(val details: AccountDetails, val balance: String = "", val shortcut: Boolean = false) {
    val startingBalance: Long get() = if (balance == "-") 0L else balance.ifEmpty { "0" }.toLong()

    fun openingWallet() = OpeningWallet(details, startingBalance)
}

internal fun startingBalanceInput(raw: String): String? {
    val input = normalizeRupiahInput(raw, signed = true) ?: return null
    return input.takeIf {
        it.isEmpty() || it == "-" || it.toLongOrNull()?.let { value -> value != Long.MIN_VALUE } == true
    }
}

internal val walletShortcuts = listOf(
    walletShortcut("Cash", AccountGroup.CASH, PresetColor.EMERALD),
    walletShortcut("BCA", AccountGroup.BANK, PresetColor.SAPPHIRE),
    walletShortcut("Mandiri", AccountGroup.BANK, PresetColor.AMBER),
    walletShortcut("BNI", AccountGroup.BANK, PresetColor.PEACH),
    walletShortcut("BRI", AccountGroup.BANK, PresetColor.BRI_TEAL),
    walletShortcut("SeaBank", AccountGroup.BANK, PresetColor.SEABANK_CORAL),
    walletShortcut("Jago", AccountGroup.BANK, PresetColor.MAUVE),
    walletShortcut("blu", AccountGroup.BANK, PresetColor.SKY),
    walletShortcut("GoPay", AccountGroup.E_WALLET, PresetColor.TEAL),
    walletShortcut("OVO", AccountGroup.E_WALLET, PresetColor.MAUVE),
    walletShortcut("DANA", AccountGroup.E_WALLET, PresetColor.SAPPHIRE),
    walletShortcut("ShopeePay", AccountGroup.E_WALLET, PresetColor.PEACH),
)

internal fun initialSetupWallets(existing: List<AccountDetails>): List<SetupWallet> =
    walletShortcuts.take(1).filterNot { cash -> existing.any { it.name.equals(cash.details.name, true) } }

internal fun customSetupWallet(name: String, used: List<AccountDetails>, random: Random = Random.Default): SetupWallet? {
    val cleaned = name.trim()
    if (cleaned.isBlank() || used.any { it.name.equals(cleaned, true) }) return null
    val unused = PresetColor.standard.filterNot { color -> used.any { it.colorKey == color.key } }
    val color = unused.ifEmpty { PresetColor.standard }.random(random)
    return SetupWallet(AccountDetails(cleaned, AccountGroup.CASH, color.key, WalletIcon.WALLET.key))
}

private fun walletShortcut(name: String, group: AccountGroup, color: PresetColor): SetupWallet {
    val icon = when (group) {
        AccountGroup.CASH -> WalletIcon.MONEY
        AccountGroup.BANK -> WalletIcon.BANK
        else -> WalletIcon.WALLET
    }
    return SetupWallet(AccountDetails(name, group, color.key, icon.key), shortcut = true)
}
